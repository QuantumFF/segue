package com.quantumff.segue.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import com.quantumff.segue.core.datastore.crypto.PasswordCipher
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.Server
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Server accounts and which one is active. Passwords and [AdvancedOptions] are encrypted with
 * [PasswordCipher].
 */
class AccountsDataSource @Inject constructor(
    private val dataStore: DataStore<StoredAccounts>,
    private val cipher: PasswordCipher,
) {
    val accounts: Flow<List<Server>> = dataStore.data.map { stored ->
        stored.accounts.map { it.asServer() }
    }.distinctUntilChanged()

    val activeServerId: Flow<String?> = dataStore.data.map { it.activeServerId }.distinctUntilChanged()

    val activeServer: Flow<Server?> = dataStore.data
        .map { stored -> stored.accounts.firstOrNull { it.id == stored.activeServerId }?.asServer() }
        .distinctUntilChanged()

    /** Adds or replaces the account with [Server.id]. */
    suspend fun upsert(server: Server, password: String, options: AdvancedOptions = AdvancedOptions()) {
        val account = StoredAccount(
            id = server.id,
            name = server.name,
            baseUrl = server.baseUrl,
            username = server.username,
            encryptedPassword = cipher.encrypt(password),
            encryptedOptions = encrypt(options),
        )
        dataStore.updateData { stored ->
            val exists = stored.accounts.any { it.id == server.id }
            val accounts = when {
                exists -> stored.accounts.map { if (it.id == server.id) account else it }
                else -> stored.accounts + account
            }
            stored.copy(accounts = accounts)
        }
    }

    /**
     * Replaces the options of an existing account, leaving everything else. False when there is no
     * such account: it is not created.
     */
    suspend fun setAdvancedOptions(serverId: String, options: AdvancedOptions): Boolean {
        val encrypted = encrypt(options)
        var found = false
        dataStore.updateData { stored ->
            found = stored.accounts.any { it.id == serverId }
            val accounts = stored.accounts.map {
                if (it.id == serverId) it.copy(encryptedOptions = encrypted) else it
            }
            stored.copy(accounts = accounts)
        }
        return found
    }

    /** Null for the defaults. */
    private fun encrypt(options: AdvancedOptions): String? =
        options.takeIf { it != AdvancedOptions() }?.let { cipher.encrypt(it.encode()) }

    /**
     * Null when the account is unknown or its password can no longer be decrypted. Decrypted
     * values are kept in memory by ciphertext, so the Keystore runs once per stored value rather
     * than on every server call.
     */
    suspend fun password(serverId: String): String? = account(serverId)?.let { decrypt(it.encryptedPassword) }

    /**
     * Null when the account is unknown, or has options that can no longer be read: never connect
     * without them, treat the account as signed out.
     */
    suspend fun advancedOptions(serverId: String): AdvancedOptions? {
        val account = account(serverId) ?: return null
        val encrypted = account.encryptedOptions ?: return AdvancedOptions()
        return decrypt(encrypted)?.let(::decodeAdvancedOptions)
    }

    private suspend fun account(serverId: String): StoredAccount? =
        dataStore.data.first().accounts.firstOrNull { it.id == serverId }

    private fun decrypt(encrypted: String): String? {
        synchronized(decrypted) { decrypted[encrypted] }?.let { return it }
        return cipher.decrypt(encrypted)?.also { synchronized(decrypted) { decrypted[encrypted] = it } }
    }

    /** Ciphertext to plaintext. A re-stored value has a new ciphertext. */
    private val decrypted = mutableMapOf<String, String>()

    suspend fun setActive(serverId: String) {
        dataStore.updateData { stored ->
            require(stored.accounts.any { it.id == serverId }) { "No account $serverId" }
            stored.copy(activeServerId = serverId)
        }
    }

    /** Removes the account. If it was active, the first remaining account becomes active. */
    suspend fun remove(serverId: String) {
        dataStore.updateData { stored ->
            val accounts = stored.accounts.filterNot { it.id == serverId }
            val active = stored.activeServerId.takeIf { it != serverId } ?: accounts.firstOrNull()?.id
            StoredAccounts(accounts = accounts, activeServerId = active)
        }
    }
}

@Serializable
data class StoredAccounts(val accounts: List<StoredAccount> = emptyList(), val activeServerId: String? = null)

@Serializable
data class StoredAccount(
    val id: String,
    val name: String,
    val baseUrl: String,
    val username: String,
    val encryptedPassword: String,
    /** Null for the defaults, as in accounts stored by older versions. */
    val encryptedOptions: String? = null,
)

private fun StoredAccount.asServer() = Server(id = id, name = name, baseUrl = baseUrl, username = username)

/** JSON on disk. Only ciphertext is stored for passwords. */
object StoredAccountsSerializer : Serializer<StoredAccounts> {
    private val json = Json { ignoreUnknownKeys = true }

    override val defaultValue = StoredAccounts()

    override suspend fun readFrom(input: InputStream): StoredAccounts = try {
        json.decodeFromString(StoredAccounts.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Cannot read accounts", e)
    }

    override suspend fun writeTo(t: StoredAccounts, output: OutputStream) {
        output.write(json.encodeToString(StoredAccounts.serializer(), t).encodeToByteArray())
    }
}

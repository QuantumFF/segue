package com.quantumff.segue.core.data.repository

import com.quantumff.segue.core.common.Dispatcher
import com.quantumff.segue.core.common.SegueDispatchers
import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.data.remote
import com.quantumff.segue.core.data.session.ServerUrl
import com.quantumff.segue.core.data.session.SubsonicClientCreator
import com.quantumff.segue.core.data.sync.SyncScheduler
import com.quantumff.segue.core.database.dao.ServerDataDao
import com.quantumff.segue.core.datastore.AccountsDataSource
import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.PinnedCertificate
import com.quantumff.segue.core.model.Server
import com.quantumff.segue.core.network.SubsonicServerConfig
import java.net.URI
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** The pinned certificate of a server account no longer matches: the server presents [certificate]. */
data class CertificateChange(
    val serverId: String,
    val serverName: String,
    val certificate: PinnedCertificate,
    val announced: Boolean = false,
)

/** Server accounts: sign in, switch, remove, and their advanced options. */
interface ServerRepository {
    val servers: Flow<ImmutableList<Server>>

    val activeServer: Flow<Server?>

    /**
     * Set when [refreshActiveServer] found that the server's certificate is no longer the pinned
     * one. Cleared once new options for that account pass a check, or the account is removed.
     */
    val certificateChange: StateFlow<CertificateChange?>

    /** The user has been told about [certificateChange]. */
    fun onCertificateChangeAnnounced()

    /** Null when the account is unknown or signed out. */
    suspend fun advancedOptions(serverId: String): AdvancedOptions?

    /**
     * Checks the connection with [options], then saves them for the account and re-detects its
     * capabilities. The password and the active server stay as they are. Nothing is saved when this
     * throws [RemoteException]: the check failed, or the account is gone, even if it was removed
     * while the check ran ([RemoteException.NotSignedIn]).
     */
    suspend fun updateAdvancedOptions(serverId: String, options: AdvancedOptions)

    /**
     * Checks the credentials with the [advanced] options, detects the server's capabilities,
     * stores the account with its password and options encrypted, makes it active, and schedules
     * a library sync. Signing in again to the same address and user updates that account,
     * replacing its options. Throws [RemoteException] (AuthFailed for a wrong password,
     * Unreachable when offline) or IllegalArgumentException for a malformed address.
     */
    suspend fun signIn(
        baseUrl: String,
        username: String,
        password: String,
        name: String? = null,
        advanced: AdvancedOptions = AdvancedOptions(),
    ): Server

    suspend fun switchTo(serverId: String)

    /** Forgets the account and deletes everything cached for it. */
    suspend fun remove(serverId: String)

    /**
     * Call on app start: re-detects the active server's capabilities and schedules an incremental
     * sync. Offline or server errors keep the cached capabilities; a rejected password throws
     * [RemoteException.AuthFailed]. A pinned certificate the server no longer presents sets
     * [certificateChange].
     */
    suspend fun refreshActiveServer()
}

@Singleton
internal class AccountServerRepository @Inject constructor(
    private val accounts: AccountsDataSource,
    private val clientCreator: SubsonicClientCreator,
    private val capabilities: ServerCapabilitiesRepository,
    private val syncScheduler: SyncScheduler,
    private val serverDataDao: ServerDataDao,
    @Dispatcher(SegueDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
) : ServerRepository {
    override val servers: Flow<ImmutableList<Server>> = accounts.accounts.map { it.toImmutableList() }

    override val activeServer: Flow<Server?> = accounts.activeServer

    private val changed = MutableStateFlow<CertificateChange?>(null)
    override val certificateChange: StateFlow<CertificateChange?> = changed.asStateFlow()

    override fun onCertificateChangeAnnounced() {
        changed.update { it?.copy(announced = true) }
    }

    override suspend fun advancedOptions(serverId: String): AdvancedOptions? =
        withContext(ioDispatcher) { accounts.advancedOptions(serverId) }

    override suspend fun updateAdvancedOptions(serverId: String, options: AdvancedOptions) = withContext(ioDispatcher) {
        val server = accounts.accounts.first().firstOrNull { it.id == serverId }
            ?: throw RemoteException.NotSignedIn()
        val password = accounts.password(serverId) ?: throw RemoteException.NotSignedIn()
        val config = SubsonicServerConfig(server.baseUrl, server.username, password, options)
        val detected = remote { clientCreator.create(config).detectCapabilities() }
        // False when it was removed during the check: saving must not bring it back.
        if (!accounts.setAdvancedOptions(serverId, options)) throw RemoteException.NotSignedIn()
        capabilities.store(serverId, detected)
        forgetCertificateChange(serverId)
        syncScheduler.requestSync(serverId, fullRefresh = false)
    }

    private fun forgetCertificateChange(serverId: String) {
        changed.update { it?.takeIf { change -> change.serverId != serverId } }
    }

    override suspend fun signIn(
        baseUrl: String,
        username: String,
        password: String,
        name: String?,
        advanced: AdvancedOptions,
    ): Server = withContext(ioDispatcher) {
        val url = ServerUrl.normalize(baseUrl)
        val user = username.trim()
        val config = SubsonicServerConfig(url, user, password, advanced)
        val detected = remote { clientCreator.create(config).detectCapabilities() }

        val existing = accounts.accounts.first().firstOrNull { it.baseUrl == url && it.username == user }
        val server = Server(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = name?.takeIf { it.isNotBlank() } ?: existing?.name ?: URI(url).host,
            baseUrl = url,
            username = user,
        )
        accounts.upsert(server, password, advanced)
        forgetCertificateChange(server.id)
        capabilities.store(server.id, detected)
        accounts.setActive(server.id)
        syncScheduler.requestSync(server.id, fullRefresh = false)
        server
    }

    override suspend fun switchTo(serverId: String) {
        accounts.setActive(serverId)
        syncScheduler.requestSync(serverId, fullRefresh = false)
    }

    override suspend fun remove(serverId: String) = withContext(ioDispatcher) {
        syncScheduler.cancel(serverId)
        accounts.remove(serverId)
        serverDataDao.deleteServer(serverId)
        forgetCertificateChange(serverId)
    }

    override suspend fun refreshActiveServer() {
        val serverId = accounts.activeServerId.first() ?: return
        try {
            capabilities.refresh(serverId)
        } catch (e: RemoteException.AuthFailed) {
            throw e
        } catch (e: RemoteException.UntrustedCertificate) {
            if (e.pinnedCertificateChanged) reportCertificateChange(serverId, e.certificate)
        } catch (_: RemoteException) {
            // Offline or a server hiccup: keep the cached capabilities.
        }
        syncScheduler.requestSync(serverId, fullRefresh = false)
    }

    private suspend fun reportCertificateChange(serverId: String, certificate: PinnedCertificate) {
        val server = accounts.accounts.first().firstOrNull { it.id == serverId } ?: return
        // New options may have pinned it, or dropped the pin, while the start check ran.
        val pinned = advancedOptions(serverId)?.pinnedCertificate ?: return
        if (pinned.publicKeySha256 == certificate.publicKeySha256) return
        changed.value = CertificateChange(serverId, server.name, certificate)
    }
}

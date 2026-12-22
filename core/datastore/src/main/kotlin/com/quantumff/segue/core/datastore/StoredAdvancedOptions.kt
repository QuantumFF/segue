package com.quantumff.segue.core.datastore

import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.model.PinnedCertificate
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The JSON of [AdvancedOptions] before encryption. */
@Serializable
private class StoredAdvancedOptions(
    val pinnedCertificate: StoredCertificate? = null,
    val legacyAuth: Boolean = false,
    val customHeaders: List<StoredHeader> = emptyList(),
)

@Serializable
private class StoredCertificate(
    val publicKeySha256: String,
    val subject: String,
    val issuer: String,
    val expiresAtEpochMillis: Long,
    val certificateSha256: String,
)

@Serializable
private class StoredHeader(val name: String, val value: String)

private val json = Json { ignoreUnknownKeys = true }

internal fun AdvancedOptions.encode(): String = json.encodeToString(
    StoredAdvancedOptions.serializer(),
    StoredAdvancedOptions(
        pinnedCertificate = pinnedCertificate?.run {
            StoredCertificate(publicKeySha256, subject, issuer, expiresAtEpochMillis, certificateSha256)
        },
        legacyAuth = legacyAuth,
        customHeaders = customHeaders.map { StoredHeader(it.name, it.value) },
    ),
)

/** Null when [text] cannot be read. The error is dropped: its message would quote the secrets. */
internal fun decodeAdvancedOptions(text: String): AdvancedOptions? {
    val stored = try {
        json.decodeFromString(StoredAdvancedOptions.serializer(), text)
    } catch (_: SerializationException) {
        return null
    }
    return AdvancedOptions(
        pinnedCertificate = stored.pinnedCertificate?.run {
            PinnedCertificate(publicKeySha256, subject, issuer, expiresAtEpochMillis, certificateSha256)
        },
        legacyAuth = stored.legacyAuth,
        customHeaders = stored.customHeaders.map { CustomHeader(it.name, it.value) }.toImmutableList(),
    )
}

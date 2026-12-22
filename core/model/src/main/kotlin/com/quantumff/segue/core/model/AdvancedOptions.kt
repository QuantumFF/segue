package com.quantumff.segue.core.model

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * How Segue connects to one server account, beyond its address and credentials. All off by
 * default. Header values are secrets, so this is stored encrypted and kept apart from [Server].
 */
data class AdvancedOptions(
    val pinnedCertificate: PinnedCertificate? = null,
    /** Send the password itself (`p=enc:`) instead of a salted token. */
    val legacyAuth: Boolean = false,
    /** Sent with every request to the server, in this order. */
    val customHeaders: ImmutableList<CustomHeader> = persistentListOf(),
)

/** A certificate the user chose to trust. Both hashes are SHA-256 as lowercase hex. */
data class PinnedCertificate(
    /** Of the leaf certificate's public key: what a connection is matched against. */
    val publicKeySha256: String,
    val subject: String,
    val issuer: String,
    val expiresAtEpochMillis: Long,
    /** Of the whole certificate: the fingerprint shown to the user. */
    val certificateSha256: String,
)

/** One header for every request. [toString] leaves the value out. */
data class CustomHeader(val name: String, val value: String) {
    override fun toString() = "CustomHeader(name=$name, value=***)"
}

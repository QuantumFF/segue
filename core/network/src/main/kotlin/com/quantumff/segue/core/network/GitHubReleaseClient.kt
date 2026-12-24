package com.quantumff.segue.core.network

import java.io.IOException
import java.io.OutputStream
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** Segue's own releases on GitHub, for the update check and the update itself. Not a Subsonic call. */
class GitHubReleaseClient(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val latestReleaseUrl: String = LATEST_RELEASE_URL,
) {
    /**
     * The newest published release; GitHub leaves out drafts and pre-releases. Blocking. Throws
     * IOException, also for an HTTP error or a body that is not a release.
     */
    fun latest(): NetworkRelease {
        val request = Request.Builder()
            .url(latestReleaseUrl)
            .header("Accept", "application/vnd.github+json")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answered HTTP ${response.code}")
            return try {
                json.decodeFromString<NetworkRelease>(response.body.string())
            } catch (e: IllegalArgumentException) {
                throw IOException("Not a GitHub release", e)
            }
        }
    }

    /**
     * Writes the file at [url] to [out], which stays open. [onProgress] gets the bytes written so far.
     * Blocking. Throws IOException, also for an HTTP error.
     */
    fun download(url: String, out: OutputStream, onProgress: (Long) -> Unit) {
        okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answered HTTP ${response.code}")
            val input = response.body.byteStream()
            val buffer = ByteArray(BUFFER_BYTES)
            var written = 0L
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                out.write(buffer, 0, read)
                written += read
                onProgress(written)
            }
        }
    }

    companion object {
        private const val BUFFER_BYTES = 64 * 1024
        const val LATEST_RELEASE_URL = "https://api.github.com/repos/QuantumFF/segue/releases/latest"
    }
}

/** The fields of a GitHub release the update check reads. */
@Serializable
data class NetworkRelease(
    /** e.g. "v0.1.1". */
    @SerialName("tag_name") val tagName: String,
    /** The release page. */
    @SerialName("html_url") val htmlUrl: String,
    val assets: List<NetworkReleaseAsset> = emptyList(),
)

/** A file attached to a GitHub release. */
@Serializable
data class NetworkReleaseAsset(
    /** e.g. "segue-v0.1.1.apk". */
    val name: String,
    @SerialName("browser_download_url") val downloadUrl: String,
    /** In bytes. */
    val size: Long,
    /** e.g. "sha256:9f86d0…". GitHub has none for files uploaded before mid-2025. */
    val digest: String? = null,
)

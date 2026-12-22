package com.quantumff.segue.core.data.session

import com.quantumff.segue.core.data.RemoteException
import com.quantumff.segue.core.datastore.AccountsDataSource
import com.quantumff.segue.core.model.Server
import java.io.IOException
import java.io.InterruptedIOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Calls for signed media URLs (stream, cover art), each made with the HTTP client of the account
 * the URL was signed for, whichever server is active by then. A request that matches no account
 * fails: there is no plain client to fall back to.
 *
 * [newCall] reads the account store and blocks, so call it only from loader and I/O threads. The
 * media loaders do; never call it on the main thread.
 */
interface ServerCallFactory : Call.Factory

@Singleton
internal class AccountCallFactory @Inject constructor(
    private val accounts: AccountsDataSource,
    private val clients: SubsonicClientProvider,
    private val okHttpClient: Provider<OkHttpClient>,
) : ServerCallFactory {
    /** Fails every call before it reaches the network. Lazy: building a client initializes TLS. */
    private val rejected by lazy {
        okHttpClient.get().newBuilder()
            .apply { interceptors().clear() }
            .addInterceptor { throw IOException("No server account for this request") }
            .build()
    }

    override fun newCall(request: Request): Call = (accountCalls(request.url) ?: rejected).newCall(request)

    private fun accountCalls(url: HttpUrl): Call.Factory? = try {
        runBlocking {
            val server = accounts.accounts.first().firstOrNull { it.signed(url) }
            server?.let { clients.client(it.id).callFactory }
        }
    } catch (_: RemoteException) {
        null
    } catch (_: IOException) {
        null
    } catch (_: InterruptedException) {
        // A cancelled load. Keep the interrupt for the loader to see.
        Thread.currentThread().interrupt()
        throw InterruptedIOException()
    }
}

/**
 * Whether [url] is a `<base address>/rest/<endpoint>` URL signed with this account's username. The
 * whole path must fit, so an account at `/` never takes the requests of one at `/music`.
 */
private fun Server.signed(url: HttpUrl): Boolean {
    val rest = (baseUrl.trimEnd('/') + "/").toHttpUrlOrNull()?.newBuilder()?.addPathSegment("rest")?.build()
        ?: return false
    return url.scheme == rest.scheme && url.host == rest.host && url.port == rest.port &&
        url.pathSegments.dropLast(1) == rest.pathSegments && url.queryParameter("u") == username
}

package com.quantumff.segue.core.network

import com.quantumff.segue.core.model.AdvancedOptions
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.model.hasUnsendableValue
import com.quantumff.segue.core.model.nameError
import com.quantumff.segue.core.model.withoutBlankHeaders
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adds the account's custom headers to each request that goes to its server.
 *
 * It must be a **network** interceptor. Those run once per hop, so a redirect to another server is
 * sent without the headers. OkHttp copies an application interceptor's headers into the redirected
 * request and only strips `Authorization`, which would hand other secrets to the new host.
 *
 * A header that can't be sent is left out, so stored options never make a request throw.
 */
internal class CustomHeadersInterceptor(private val server: HttpUrl, options: AdvancedOptions) : Interceptor {
    private val headers: List<CustomHeader> = options.withoutBlankHeaders().customHeaders
        .filter { it.nameError == null && !it.hasUnsendableValue }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (headers.isEmpty() || !request.url.isOn(server)) return chain.proceed(request)
        val builder = request.newBuilder()
        // Replaces what OkHttp set itself, such as User-Agent. A name listed twice is sent twice.
        headers.forEach { builder.removeHeader(it.name) }
        headers.forEach { builder.addHeader(it.name, it.value) }
        return chain.proceed(builder.build())
    }
}

/**
 * Whether this URL is on [server]: the same host and port, never dropping from HTTPS to HTTP. An
 * upgrade to HTTPS counts, on the same port or from port 80 to 443.
 */
internal fun HttpUrl.isOn(server: HttpUrl): Boolean {
    if (host != server.host) return false
    if (scheme == server.scheme) return port == server.port
    val upgrade = isHttps && !server.isHttps
    return upgrade && (port == server.port || (server.port == HTTP_PORT && port == HTTPS_PORT))
}

private const val HTTP_PORT = 80
private const val HTTPS_PORT = 443

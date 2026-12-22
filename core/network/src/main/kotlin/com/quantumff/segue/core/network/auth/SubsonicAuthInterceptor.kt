package com.quantumff.segue.core.network.auth

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/** Adds the auth parameters of [SubsonicAuthParams] and `f` to every API request. Parameters already set are kept. */
internal class SubsonicAuthInterceptor(private val authParams: SubsonicAuthParams) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = authParams.applyTo(request.url.newBuilder(), existing = request.url)
            .setIfAbsent(request.url, "f", "json")
            .build()
        return chain.proceed(request.newBuilder().url(url).build())
    }
}

/**
 * Builds the auth query parameters: `u`, `v`, `c`, and either a token `t` with a fresh salt `s`, or
 * with [legacyAuth] the password itself as `p=enc:<hex>`, for servers that can't check tokens.
 */
internal class SubsonicAuthParams(
    private val username: String,
    private val password: String,
    private val legacyAuth: Boolean,
    private val clientName: String,
    private val apiVersion: String,
    private val saltGenerator: SaltGenerator,
) {
    fun applyTo(builder: HttpUrl.Builder, existing: HttpUrl? = null): HttpUrl.Builder {
        builder.setIfAbsent(existing, "u", username)
        if (legacyAuth) {
            builder.setIfAbsent(existing, "p", "enc:" + password.toByteArray(Charsets.UTF_8).toHex())
        } else {
            val salt = saltGenerator.next()
            builder
                .setIfAbsent(existing, "t", SubsonicToken.create(password, salt))
                .setIfAbsent(existing, "s", salt)
        }
        return builder
            .setIfAbsent(existing, "v", apiVersion)
            .setIfAbsent(existing, "c", clientName)
    }
}

private fun HttpUrl.Builder.setIfAbsent(existing: HttpUrl?, name: String, value: String): HttpUrl.Builder =
    if (existing?.queryParameter(name) != null) this else setQueryParameter(name, value)

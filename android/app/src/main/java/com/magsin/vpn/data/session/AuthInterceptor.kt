package com.magsin.vpn.data.session

import okhttp3.Interceptor
import okhttp3.Response

/** Adds the PocketBase auth token to every request. */
class AuthInterceptor(
    private val tokenStore: TokenStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val token = tokenStore.token()

        val request = if (token.isNullOrBlank()) {
            chain.request()
        } else {
            chain.request().newBuilder()
                .header("Authorization", token)
                .build()
        }

        return chain.proceed(request)
    }
}

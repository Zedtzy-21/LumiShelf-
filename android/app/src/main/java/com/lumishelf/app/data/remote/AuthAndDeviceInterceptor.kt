package com.lumishelf.app.data.remote

import com.lumishelf.app.data.local.DeviceIdManager
import com.lumishelf.app.data.local.SessionStore
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

class AuthAndDeviceInterceptor(
    private val deviceIds: DeviceIdManager,
    private val sessions: SessionStore
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val deviceId = runBlocking { deviceIds.getOrCreate() }
        val token = runBlocking { sessions.current().accessToken }

        val authedRequest = original.newBuilder().apply {
            header("x-device-id", deviceId)
            if (!token.isNullOrBlank()) {
                header("Authorization", "Bearer $token")
            }
        }.build()

        val response = chain.proceed(authedRequest)

        // If the saved Supabase JWT expired, clear it and retry public endpoints cleanly as guest
        if (response.code == 401 && !token.isNullOrBlank()) {
            runBlocking { sessions.clearAuth() }
            response.close()
            val retryRequest = original.newBuilder()
                .header("x-device-id", deviceId)
                .removeHeader("Authorization")
                .build()
            return chain.proceed(retryRequest)
        }

        return response
    }
}

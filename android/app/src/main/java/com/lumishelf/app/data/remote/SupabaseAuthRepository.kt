package com.lumishelf.app.data.remote

import com.google.gson.Gson
import com.lumishelf.app.data.local.AuthSession
import com.lumishelf.app.data.local.SessionStore

class SupabaseAuthRepository(
    private val authApi: SupabaseAuthApi,
    private val anonKey: String,
    private val sessions: SessionStore
) {
    private val gson = Gson()

    suspend fun login(email: String, password: String): Result<AuthSession> = runCatching {
        val cleanEmail = email.trim().lowercase()
        val response = authApi.login(anonKey, body = SupabaseAuthRequest(cleanEmail, password))
        if (!response.isSuccessful) {
            throw IllegalStateException(parseError(response.errorBody()?.string(), response.code()))
        }
        val body = response.body() ?: throw IllegalStateException("Empty login response.")
        val session = AuthSession(
            accessToken = body.access_token,
            refreshToken = body.refresh_token,
            userId = body.user?.id,
            email = body.user?.email ?: cleanEmail
        )
        if (!session.isLoggedIn) throw IllegalStateException("Supabase did not return a valid session.")
        sessions.save(session)
        session
    }

    suspend fun register(email: String, password: String): Result<AuthSession> = runCatching {
        val cleanEmail = email.trim().lowercase()
        val response = authApi.signup(anonKey, SupabaseAuthRequest(cleanEmail, password))
        if (!response.isSuccessful) {
            throw IllegalStateException(parseError(response.errorBody()?.string(), response.code()))
        }
        val body = response.body() ?: throw IllegalStateException("Empty sign-up response.")
        val session = AuthSession(
            accessToken = body.access_token,
            refreshToken = body.refresh_token,
            userId = body.user?.id,
            email = body.user?.email ?: cleanEmail
        )
        if (session.isLoggedIn) sessions.save(session)
        session
    }

    suspend fun recoverPassword(email: String): Result<Unit> = runCatching {
        val cleanEmail = email.trim().lowercase()
        val response = authApi.recoverPassword(anonKey, SupabaseRecoveryRequest(cleanEmail))
        if (!response.isSuccessful) {
            throw IllegalStateException(parseError(response.errorBody()?.string(), response.code()))
        }
    }

    suspend fun logout(): Result<Unit> = runCatching {
        val token = sessions.current().accessToken
        if (!token.isNullOrBlank()) {
            runCatching { authApi.logout(anonKey, "Bearer $token") }
        }
        sessions.clearAuth()
    }

    suspend fun expireSession() {
        sessions.clearAuth()
    }

    private fun parseError(raw: String?, code: Int): String {
        val parsed = runCatching { gson.fromJson(raw, SupabaseAuthError::class.java) }.getOrNull()
        return parsed?.msg ?: parsed?.error_description ?: parsed?.message ?: parsed?.error
            ?: "Authentication failed (HTTP $code)."
    }
}

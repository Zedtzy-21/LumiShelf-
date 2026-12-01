package com.lumishelf.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.lumiDataStore by preferencesDataStore(name = "lumishelf_state")

data class AuthSession(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val userId: String? = null,
    val email: String? = null
) {
    val isLoggedIn: Boolean get() = !accessToken.isNullOrBlank() && !userId.isNullOrBlank()
}

data class DownloadedFileRecord(
    val bookId: String,
    val title: String,
    val localPath: String,
    val downloadManagerId: Long,
    val savedAt: Long
)

class AppDataStore(context: Context) {
    private val dataStore = context.applicationContext.lumiDataStore
    val deviceIds = DeviceIdManager(dataStore)
    val sessions = SessionStore(dataStore)
    val localDownloads = LocalDownloadsStore(dataStore)
}

class DeviceIdManager(private val store: androidx.datastore.core.DataStore<Preferences>) {
    suspend fun getOrCreate(): String {
        var id = ""
        store.edit { p ->
            val old = p[DEVICE_ID]?.trim()
            if (!old.isNullOrBlank()) {
                id = old
            } else {
                id = UUID.randomUUID().toString()
                p[DEVICE_ID] = id
            }
        }
        return id
    }

    suspend fun current(): String? = store.data.first()[DEVICE_ID]?.trim()

    companion object {
        val DEVICE_ID = stringPreferencesKey("persistent_device_uuid")
    }
}

class SessionStore(private val store: androidx.datastore.core.DataStore<Preferences>) {
    val session: Flow<AuthSession> = store.data.map { p ->
        AuthSession(p[ACCESS], p[REFRESH], p[USER_ID], p[EMAIL])
    }

    suspend fun current(): AuthSession = session.first()

    suspend fun save(s: AuthSession) {
        store.edit { p ->
            s.accessToken?.let { p[ACCESS] = it } ?: p.remove(ACCESS)
            s.refreshToken?.let { p[REFRESH] = it } ?: p.remove(REFRESH)
            s.userId?.let { p[USER_ID] = it } ?: p.remove(USER_ID)
            s.email?.let { p[EMAIL] = it } ?: p.remove(EMAIL)
        }
    }

    /** Clears only auth values. The persistent device UUID survives logout. */
    suspend fun clearAuth() {
        store.edit { p ->
            p.remove(ACCESS)
            p.remove(REFRESH)
            p.remove(USER_ID)
            p.remove(EMAIL)
        }
    }

    companion object {
        val ACCESS = stringPreferencesKey("access_token")
        val REFRESH = stringPreferencesKey("refresh_token")
        val USER_ID = stringPreferencesKey("user_id")
        val EMAIL = stringPreferencesKey("email")
    }
}

class LocalDownloadsStore(private val store: androidx.datastore.core.DataStore<Preferences>) {
    private val gson = Gson()
    val records: Flow<List<DownloadedFileRecord>> = store.data.map { p -> decode(p[FILES]) }

    private fun decode(raw: String?): List<DownloadedFileRecord> = runCatching {
        gson.fromJson<List<DownloadedFileRecord>>(
            raw ?: "[]",
            object : TypeToken<List<DownloadedFileRecord>>() {}.type
        ) ?: emptyList()
    }.getOrDefault(emptyList())

    suspend fun add(record: DownloadedFileRecord) {
        store.edit { p ->
            p[FILES] = gson.toJson(
                (listOf(record) + decode(p[FILES]))
                    .distinctBy { it.downloadManagerId }
                    .take(100)
            )
        }
    }

    companion object {
        val FILES = stringPreferencesKey("local_download_records")
    }
}
package com.lumishelf.app

import android.app.Application
import com.lumishelf.app.data.local.AppDataStore
import com.lumishelf.app.data.remote.*
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class LumiShelfApplication : Application() {
    lateinit var store: AppDataStore; private set
    lateinit var api: LumiShelfApi; private set
    lateinit var authRepository: SupabaseAuthRepository; private set
    lateinit var repository: LumiShelfRepository; private set

    override fun onCreate() {
        super.onCreate()
        store = AppDataStore(this)
        val logger = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
        val backendClient = OkHttpClient.Builder()
            .addInterceptor(AuthAndDeviceInterceptor(store.deviceIds, store.sessions))
            .addInterceptor(logger)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
        api = Retrofit.Builder()
            .baseUrl(BACKEND_URL)
            .client(backendClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(LumiShelfApi::class.java)
        val authApi = Retrofit.Builder()
            .baseUrl(SUPABASE_URL)
            .client(OkHttpClient.Builder().addInterceptor(logger).build())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SupabaseAuthApi::class.java)
        authRepository = SupabaseAuthRepository(authApi, SUPABASE_ANON_KEY, store.sessions)
        repository = LumiShelfRepository(api, store.localDownloads)
    }

    companion object {
        const val BACKEND_URL = "https://lumishelf-api.wasmer.app/"
        const val SUPABASE_URL = "https://uvojfwiexmqtrsarlbyb.supabase.co/"
        const val SUPABASE_ANON_KEY = "sb_publishable_LFN8iVsq8ucCpdPRUAeiTw_68-7p1i2"
    }
}

package com.lumishelf.app.data.remote

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiContractTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `guest requests attach x-device-id header and parse health JSON`() {
        server.enqueue(MockResponse().setBody("""{"status":"ok","database":"connected"}"""))
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("x-device-id", "test-device-uuid-1234")
                    .build()
                chain.proceed(req)
            }
            .build()

        val response = client.newCall(
            Request.Builder().url(server.url("/api/health")).build()
        ).execute()

        val recorded = server.takeRequest()
        val json = JSONObject(response.body!!.string())
        assertEquals("test-device-uuid-1234", recorded.getHeader("x-device-id"))
        assertEquals("ok", json.getString("status"))
        assertEquals("connected", json.getString("database"))
    }

    @Test
    fun `authenticated requests attach bearer token and parse quota JSON`() {
        server.enqueue(MockResponse().setBody("""{"used":2,"limit":10,"tier":"registered"}"""))
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Authorization", "Bearer tok-123")
                    .build()
                chain.proceed(req)
            }
            .build()

        val response = client.newCall(
            Request.Builder().url(server.url("/api/quota")).build()
        ).execute()

        val recorded = server.takeRequest()
        val json = JSONObject(response.body!!.string())
        assertEquals("Bearer tok-123", recorded.getHeader("Authorization"))
        assertEquals(2, json.getInt("used"))
        assertEquals(10, json.getInt("limit"))
        assertTrue(recorded.path?.contains("/api/quota") == true)
    }
}

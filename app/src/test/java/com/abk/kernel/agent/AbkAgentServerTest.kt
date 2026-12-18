package com.abk.kernel.agent

import android.app.Application
import android.content.ComponentName
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AbkAgentServerTest {
    @Test
    fun serviceRequiresPlatformPermission() {
        val app = RuntimeEnvironment.getApplication()
        val service = app.packageManager.getServiceInfo(ComponentName(app, AbkAgentService::class.java), 0)
        assertTrue(service.exported)
        assertEquals("android.permission.DUMP", service.permission)
    }

    @Test
    fun onlyCurrentSessionCanReadBenignResource() {
        val token = "a".repeat(64)
        val server = AbkAgentServer(RuntimeEnvironment.getApplication(), 0, token)
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()
        assertEquals("127.0.0.1", server.hostname)
        assertTrue(AbkAgentServer.isValidToken(token))
        assertFalse(AbkAgentServer.isValidToken(""))
        server.start(5000, true)
        try {
            val request = Request.Builder()
                .url("http://127.0.0.1:${server.listeningPort}/internal/insets.css")
                .build()
            client.newCall(request).execute().use {
                assertEquals(401, it.code)
            }
            client.newCall(request.newBuilder().header("Authorization", "Bearer ${"b".repeat(64)}").build())
                .execute().use {
                    assertEquals(401, it.code)
                }
            client.newCall(request.newBuilder().header("Authorization", "Bearer $token").build())
                .execute().use {
                    assertEquals(200, it.code)
                    assertTrue(it.body!!.string().contains("--ksu-safe-area-inset-top"))
                }
        } finally {
            server.stop()
            client.connectionPool.evictAll()
        }
    }
}

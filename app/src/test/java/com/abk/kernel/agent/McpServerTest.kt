package com.abk.kernel.agent

import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class McpServerTest {
    private val calls = mutableListOf<String>()
    private val server = McpServer(0, "secret", "test") { name, _ -> calls.add(name); "ok" }
    private val client = OkHttpClient()

    @Before fun start() = server.start(5000, true)
    @After fun stop() = server.stop()

    private fun post(json: String, status: Int = 200, token: String = "secret", origin: String? = null): String {
        val request = Request.Builder().url("http://127.0.0.1:${server.listeningPort}/mcp")
            .header("Authorization", "Bearer $token")
            .apply { if (origin != null) header("Origin", origin) }
            .post(json.toRequestBody("application/json".toMediaType())).build()
        return client.newCall(request).execute().use {
            assertEquals(status, it.code)
            it.body!!.string()
        }
    }

    private fun rpc(method: String, params: String = "{}") = JsonParser.parseString(
        post("""{"jsonrpc":"2.0","method":"$method","id":1,"params":$params}""")
    ).asJsonObject

    @Test fun lifecycle() {
        assertEquals("2025-06-18", rpc("initialize", """{"protocolVersion":"2025-06-18"}""")
            .getAsJsonObject("result").get("protocolVersion").asString)
        post("""{"jsonrpc":"2.0","method":"notifications/initialized"}""", 202)
        val names = rpc("tools/list").getAsJsonObject("result").getAsJsonArray("tools")
            .map { it.asJsonObject.get("name").asString }
        assertEquals(mcpTools.keys.toList(), names)
        val simple = names.filter { mcpTools.getValue(it).required.isEmpty() }
        simple.forEach {
            assertEquals(false, rpc("tools/call", """{"name":"$it","arguments":{}}""")
                .getAsJsonObject("result").get("isError").asBoolean)
        }
        assertEquals(simple, calls)
    }

    @Test fun requiresExplicitWorkspaceAndStrictParameters() {
        for (params in listOf(
            """{"name":"abk_request_build","arguments":{}}""",
            """{"name":"abk_jobs","arguments":{"runId":-1}}""",
            """{"name":"abk_request_build","arguments":{"workspace":"a/b@main","approve":true}}""",
            """{"name":"abk_build_preview","arguments":{"changes":[{"id":"root.provider"}]}}"""
        )) {
            assertEquals(-32602, rpc("tools/call", params).getAsJsonObject("error").get("code").asInt)
        }
        assertEquals(emptyList<String>(), calls)
        val valid = """{"name":"abk_jobs","arguments":{"runId":123}}"""
        assertEquals(false, rpc("tools/call", valid).getAsJsonObject("result").get("isError").asBoolean)
        assertEquals(listOf("abk_jobs"), calls)
    }

    @Test fun rejectsUnauthorizedAndUnsupportedCalls() {
        val invalid = JsonParser.parseString(post("{")).asJsonObject
        assertEquals(true, invalid.get("id").isJsonNull)
        assertEquals(-32700, invalid.getAsJsonObject("error").get("code").asInt)
        val body = """{"jsonrpc":"2.0","method":"tools/call","id":2,"params":{"name":"abk_device"}}"""
        post(body, 401, token = "wrong")
        post(body, 403, origin = "https://example.org")
        post("a".repeat(65537), 413)
        for (params in listOf("""{"name":"shell"}""", """{"name":"abk_device","arguments":{"x":1}}""")) {
            assertEquals(-32602, rpc("tools/call", params).getAsJsonObject("error").get("code").asInt)
        }
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun failedBindClosesEachAllocatedSocket() {
        repeat(3) {
            val other = McpServer(server.listeningPort, "other", "test") { _, _ -> error("unexpected call") }
            val socket = java.net.ServerSocket()
            other.setServerSocketFactory { socket }
            org.junit.Assert.assertThrows(java.io.IOException::class.java) { other.start(5000, true) }
            assertEquals(true, socket.isClosed)
        }
    }

    @Test fun revocationRejectsOldTokenEvenBeforeListenerCloses() {
        val request = """{"jsonrpc":"2.0","method":"tools/call","id":1,"params":{"name":"abk_device"}}"""
        post(request)
        server.revoke()
        post(request, 401)
        post("""{"jsonrpc":"2.0","method":"tools/list","id":2}""", 401)
        assertEquals(listOf("abk_device"), calls)
    }
}

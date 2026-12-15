package com.abk.kernel.agent

import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.tls.decodeCertificatePem
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class McpServerTest {
    private val calls = mutableListOf<String>()
    @Volatile private var permissions = McpPolicy()
    private val server = McpServer(0, "secret", "test", policy = { permissions }) { name, _ -> calls.add(name); "ok" }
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

    @Test fun permissionsFilterDiscoveryAndBlockCachedToolNamesImmediately() {
        fun names() = rpc("tools/list").getAsJsonObject("result").getAsJsonArray("tools")
            .map { it.asJsonObject.get("name").asString }.toSet()
        for (group in McpAccess.entries) {
            permissions = McpPolicy(access = McpAccess.entries.toSet() - group)
            val disabled = mcpTools.filterValues { it.access == group }.keys
            assertEquals(emptySet<String>(), names().intersect(disabled))
            for (name in disabled) {
                val error = rpc("tools/call", """{"name":"$name"}""").getAsJsonObject("error")
                assertEquals("Tool disabled in ABK settings", error.get("message").asString)
            }
        }
        permissions = McpPolicy(access = setOf(McpAccess.SUBMIT))
        assertEquals(emptySet<String>(), names())
        permissions = McpPolicy(access = setOf(McpAccess.MODULES))
        assertEquals(setOf("abk_modules", "abk_module_catalog"), names())
        assertEquals(emptyList<String>(), calls)
        rpc("tools/call", """{"name":"abk_modules"}""")
        assertEquals(listOf("abk_modules"), calls)
    }

    @Test fun httpsRequiresTheSessionCertificateAndBearerToken() {
        val ip = java.net.InetAddress.getByName("127.0.0.1") as java.net.Inet4Address
        val lan = McpLan(true, listOf(ip))
        val secure = McpServer(0, "token", "test", lan) { _, _ -> "ok" }
        secure.start(5000, true)
        try {
            val trust = okhttp3.tls.HandshakeCertificates.Builder()
                .addTrustedCertificate(lan.tls!!.certificate.decodeCertificatePem()).build()
            val trusted = client.newBuilder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).build()
            val request = Request.Builder().url("https://127.0.0.1:${secure.listeningPort}/mcp")
                .post("""{"jsonrpc":"2.0","method":"ping","id":1}""".toRequestBody("application/json".toMediaType()))
                .build()
            org.junit.Assert.assertThrows(javax.net.ssl.SSLHandshakeException::class.java) {
                client.newCall(request).execute().close()
            }
            trusted.newCall(request).execute().use { assertEquals(401, it.code) }
            trusted.newCall(request.newBuilder().header("Authorization", "Bearer token").build()).execute()
                .use { assertEquals(200, it.code) }
        } finally {
            secure.stop()
        }
    }

    @Test fun httpOnAllInterfacesNeedsNoWifiOrCertificate() {
        assertEquals("127.0.0.1", server.hostname)
        val lan = McpLan(false, emptyList())
        assertEquals(null, lan.tls)
        assertEquals(listOf("http://127.0.0.1:18745/mcp"), lan.urls(18745))
        val http = McpServer(0, "token", "test", lan) { name, _ -> name }
        http.start(5000, true)
        try {
            assertEquals("0.0.0.0", http.hostname)
            val request = Request.Builder().url("http://127.0.0.1:${http.listeningPort}/mcp")
                .post("""{"jsonrpc":"2.0","method":"tools/call","params":{"name":"abk_device"},"id":1}""".toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { assertEquals(401, it.code) }
            val auth = request.newBuilder().header("Authorization", "Bearer token").build()
            client.newCall(auth).execute().use {
                assertEquals(200, it.code)
                assertEquals(true, it.body!!.string().contains("abk_device"))
            }
            client.newCall(auth.newBuilder().header("Origin", "https://example.org").build()).execute()
                .use { assertEquals(403, it.code) }
            client.newCall(auth.newBuilder().header("Host", "example.org").build()).execute()
                .use { assertEquals(403, it.code) }
        } finally {
            http.stop()
        }
    }

    @Test fun urlsAndCertificateCoverMultipleInterfacesWithoutSubnetFilters() {
        val addresses = listOf("0.0.0.0", "100.64.1.2", "192.168.1.2", "100.64.1.2")
            .map { java.net.InetAddress.getByName(it) as java.net.Inet4Address }
        val lan = McpLan(true, addresses)
        val hosts = listOf("100.64.1.2", "192.168.1.2", "127.0.0.1")
        assertEquals(hosts.map { "https://$it:18745/mcp" }, lan.urls(18745))
        val names = lan.tls!!.certificate.decodeCertificatePem().subjectAlternativeNames.map { it[1] }
        for (host in hosts) {
            assertEquals(true, lan.acceptsHost(host))
            assertEquals(true, host in names)
        }
        assertEquals(false, lan.acceptsHost("0.0.0.0"))
    }
}

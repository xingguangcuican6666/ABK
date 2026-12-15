package com.abk.kernel.agent

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.google.gson.JsonObject
import fi.iki.elonen.NanoHTTPD
import java.security.MessageDigest

/** Stateless Streamable HTTP. Deliberately independent of the privileged Agent routes. */
internal class McpServer(
    port: Int,
    private val token: String,
    private val version: String,
    private val lan: McpLan? = null,
    private val policy: () -> McpPolicy = { McpPolicy() },
    private val invokeTool: (String, JsonObject) -> Any
) : NanoHTTPD(if (lan == null) "127.0.0.1" else "0.0.0.0", port) {
    init {
        lan?.tls?.let { makeSecure(it.socketFactory, it.protocols) }
    }

    private val gson = GsonBuilder().serializeNulls().create()
    private val protocols = listOf("2025-06-18", "2025-03-26")

    @Volatile private var revoked = false

    fun revoke() {
        revoked = true
    }

    override fun start(timeout: Int, daemon: Boolean) {
        check(!revoked)
        try {
            super.start(timeout, daemon)
        } catch (failure: Throwable) {
            runCatching { stop() }.exceptionOrNull()?.let { failure.addSuppressed(it) }
            throw failure
        }
    }

    override fun stop() {
        revoke()
        super.stop()
    }

    override fun serve(session: IHTTPSession): Response {
        val headers = session.headers
        fun reject(status: Response.Status) = newFixedLengthResponse(status, "text/plain", "")
            .apply { addHeader("Connection", "close") }
        if (revoked) return reject(Response.Status.UNAUTHORIZED)
        if (session.uri != "/mcp") return reject(Response.Status.NOT_FOUND)
        val host = headers["host"]?.substringBefore(':')
        val validHost = if (lan == null) host == "127.0.0.1" || host == "localhost" else lan.acceptsHost(host)
        if ("origin" in headers || !validHost)
            return reject(Response.Status.FORBIDDEN)
        if (!MessageDigest.isEqual("Bearer $token".toByteArray(), headers["authorization"].orEmpty().toByteArray()))
            return reject(Response.Status.UNAUTHORIZED).apply { addHeader("WWW-Authenticate", "Bearer") }
        if (session.method != Method.POST)
            return reject(Response.Status.METHOD_NOT_ALLOWED).apply { addHeader("Allow", "POST") }
        if (headers["mcp-protocol-version"]?.let { it !in protocols } == true ||
            headers["content-type"]?.substringBefore(';')?.trim() != "application/json" ||
            "transfer-encoding" in headers) return reject(Response.Status.BAD_REQUEST)
        val length = headers["content-length"]?.toIntOrNull() ?: return reject(Response.Status.BAD_REQUEST)
        if (length !in 1..65536) return reject(Response.Status.PAYLOAD_TOO_LARGE)
        val bytes = ByteArray(length)
        java.io.DataInputStream(session.inputStream).readFully(bytes)
        if (revoked) return reject(Response.Status.UNAUTHORIZED)
        val reply = rpc(bytes.toString(Charsets.UTF_8))
        if (revoked) return reject(Response.Status.UNAUTHORIZED)
        return if (reply == null) newFixedLengthResponse(Response.Status.ACCEPTED, "application/json", "")
        else newFixedLengthResponse(Response.Status.OK, "application/json", reply)
            .apply { addHeader("Cache-Control", "no-store") }
    }

    private fun rpc(body: String): String? {
        var id: Any = com.google.gson.JsonNull.INSTANCE
        fun reply(key: String, value: Any) = gson.toJson(mapOf("jsonrpc" to "2.0", "id" to id, key to value))
        fun error(code: Int, text: String) = reply("error", mapOf("code" to code, "message" to text))
        val json = try { JsonParser.parseString(body) } catch (_: Exception) {
            return error(-32700, "Parse error")
        }
        if (!json.isJsonObject) return error(-32600, "Invalid Request")
        val request = json.asJsonObject
        fun com.google.gson.JsonObject.string(key: String) =
            get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
        val method = request.string("method")
        if (request.string("jsonrpc") != "2.0" || method == null) return error(-32600, "Invalid Request")
        val requestId = request.get("id") ?: return null
        if (!requestId.isJsonPrimitive || requestId.asJsonPrimitive.isBoolean) return error(-32600, "Invalid id")
        id = requestId
        val params = request.get("params")?.let {
            if (!it.isJsonObject) return error(-32602, "Invalid params")
            it.asJsonObject
        }
        val permissions = policy()
        val result = when (method) {
            "initialize" -> mapOf(
                "protocolVersion" to (params?.string("protocolVersion")?.takeIf { it in protocols } ?: protocols.first()),
                "capabilities" to mapOf("tools" to emptyMap<String, Any>()),
                "serverInfo" to mapOf("name" to "abk", "version" to version)
            )
            "ping" -> emptyMap<String, Any>()
            "tools/list" -> mapOf("tools" to mcpTools
                .filterValues { permissions.allows(it.access) }
                .map { (name, tool) -> tool.describe(name) })
            "tools/call" -> {
                val name = params?.string("name") ?: return error(-32602, "Missing tool")
                val tool = mcpTools[name] ?: return error(-32602, "Unknown tool")
                if (!permissions.allows(tool.access)) return error(-32602, "Tool disabled in ABK settings")
                val args = params.get("arguments") ?: JsonObject()
                if (!args.isJsonObject || !tool.accepts(args.asJsonObject)) return error(-32602, "Invalid arguments")
                if (revoked) return error(-32603, "Session ended")
                val data = runCatching { gson.toJson(invokeTool(name, args.asJsonObject)) }
                if (!policy().allows(tool.access)) return error(-32602, "Access revoked")
                val reason = (data.exceptionOrNull() as? McpFailure)?.message ?: "Runtime data unavailable"
                mapOf("isError" to data.isFailure, "content" to listOf(mapOf(
                    "type" to "text", "text" to data.getOrDefault(reason)
                )))
            }
            else -> return error(-32601, "Method not found")
        }
        return reply("result", result)
    }
}

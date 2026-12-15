package com.abk.kernel.agent

import android.content.Context
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import com.abk.kernel.BuildConfig
import com.abk.kernel.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.util.Base64

internal object McpSession {
    private const val PORT = 18745
    private val lan = mutableStateOf<McpLan?>(null)
    val urls get() = lan.value?.urls(PORT) ?: listOf("http://127.0.0.1:$PORT/mcp")
    val certificate get() = lan.value?.tls?.certificate
    private val preferences = mutableStateOf<McpPolicy?>(null)
    private fun store(context: Context) = context.getSharedPreferences("mcp_access", Context.MODE_PRIVATE)

    fun settings(context: Context): McpPolicy = preferences.value ?: McpPolicy.load(store(context))

    fun update(context: Context, next: McpPolicy) {
        val current = settings(context)
        if (busy.value || current == next || (server != null && (next.allInterfaces != current.allInterfaces || next.https != current.https))) return
        next.save(store(context))
        preferences.value = next
        if (next.timeoutSeconds != current.timeoutSeconds || !next.allows(McpAccess.SUBMIT)) McpApproval.reset()
        error.value = null
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var server: McpServer? = null
    val token = mutableStateOf<String?>(null)
    val busy = mutableStateOf(false)
    val stopping = mutableStateOf(false)
    val error = mutableStateOf<Int?>(null)

    fun toggle(context: Context, enable: Boolean) {
        if (busy.value || enable == (server != null)) return
        val app = context.applicationContext
        stopping.value = !enable
        busy.value = true
        error.value = null
        scope.launch {
            var failure = R.string.mcp_error
            try {
                if (enable) {
                    val secret = Base64.getUrlEncoder().withoutPadding()
                        .encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
                    val initial = settings(app)
                    preferences.value = initial
                    val endpoint = if (initial.allInterfaces) {
                        if (initial.https) failure = R.string.mcp_tls_error
                        withContext(Dispatchers.IO) { McpLan(initial.https) }
                    } else null
                    val next = McpServer(PORT, secret, BuildConfig.VERSION_NAME, endpoint,
                        policy = { checkNotNull(preferences.value) }) { name, args ->
                        if (secret != token.value || busy.value) throw McpFailure("Session ended")
                        val access = checkNotNull(preferences.value)
                        if (!access.allows(mcpTools.getValue(name).access)) throw McpFailure("Access revoked")
                        when (name) {
                            "abk_device", "abk_runtime", "abk_modules", "abk_kernel_features" -> read(app, name)
                            "abk_request_status" -> McpApproval.status
                            else -> {
                                val vm = McpApproval.model ?: throw McpFailure("Open ABK on the phone")
                                runBlocking { withTimeout(30_000) { vm.mcpCall(name, args, secret, access) } }
                            }
                        }
                    }
                    failure = R.string.mcp_bind_error
                    withContext(Dispatchers.IO) { next.start(5000, true) }
                    lan.value = endpoint
                    server = next
                    token.value = secret
                } else {
                    val previous = server
                    previous?.revoke()
                    token.value = null
                    lan.value = null
                    server = null
                    McpApproval.reset()
                    withContext(Dispatchers.IO) { previous?.stop() }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("McpSession", "MCP service transition failed", e)
                error.value = when (e) {
                    is java.net.BindException -> R.string.mcp_port_error
                    is javax.net.ssl.SSLException -> R.string.mcp_tls_error
                    else -> failure
                }
            } finally {
                busy.value = false
                stopping.value = false
            }
        }
    }

    private fun read(context: Context, name: String): Any = when (name) {
        "abk_device" -> mapOf("android" to Build.VERSION.RELEASE, "kernel" to System.getProperty("os.version"),
            "app" to BuildConfig.VERSION_NAME)
        "abk_runtime" -> AbkAgentFacade.runtime(context).let {
            mapOf("rootGranted" to it.rootGranted, "access" to it.managerAccessKind,
                "manager" to it.runtimeStatus?.manager?.displayName, "workMode" to it.runtimeStatus?.workMode,
                "backend" to it.runtimeStatus?.runtimeBackend?.displayName, "schema" to it.runtimeStatus?.schema)
        }
        "abk_kernel_features" -> AbkAgentFacade.kernelFeatures(context).items.map {
            mapOf("id" to it.id, "checked" to it.checked, "available" to it.enabled, "status" to it.status)
        }
        "abk_modules" -> checkNotNull(AbkAgentFacade.runtime(context).runtimeStatus).modules.map {
            mapOf("id" to it.id, "name" to it.name, "version" to it.version, "enabled" to it.enabled)
        }
        else -> error("Unknown tool")
    }
}

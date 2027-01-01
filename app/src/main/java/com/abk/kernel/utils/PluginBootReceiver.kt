package com.abk.kernel.utils

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.system.Os
import android.util.AtomicFile
import android.util.Log
import com.abk.kernel.data.model.PluginRestore
import java.io.File
import kotlin.concurrent.thread

private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "plugin-edits-v1.json"))

// Serialize boot and foreground read-modify-write operations in the application process.
internal object PluginSession {
    @Synchronized
    fun <T> use(context: Context, native: Boolean, block: (PluginRestore) -> T): T {
        val storage = file(context)
        val identity = runCatching {
            val os = Os.uname()
            listOf(os.release, os.version, os.machine, native).joinToString("\u0000")
        }.getOrDefault("")
        val boot = if (identity.isEmpty()) -1 else runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1)
        val restore = PluginRestore(pluginTransport(native), identity, boot,
            read = { storage.openRead().bufferedReader().use { it.readText() } },
            save = { json ->
                runCatching {
                    if (json == null) {
                        storage.delete()
                        check(!storage.baseFile.exists())
                    } else {
                        val output = storage.startWrite()
                        try {
                            output.write(json.toByteArray())
                            storage.finishWrite(output)
                        } catch (e: Exception) {
                            storage.failWrite(output)
                            throw e
                        }
                    }
                }.isSuccess
            })
        return block(restore)
    }
}

class PluginBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val deadline = SystemClock.elapsedRealtime() + 6000L
        thread(name = "abk-plugin-restore") {
            try {
                if (file(context).baseFile.exists()) {
                    PluginSession.use(context, RootUtils.isNativeManagerActive()) {
                        it.restore { SystemClock.elapsedRealtime() >= deadline }
                    }
                }
            } catch (error: Exception) {
                Log.w("PluginRestore", "Boot restore deferred to settings", error)
            } finally {
                pending.finish()
            }
        }
    }
}

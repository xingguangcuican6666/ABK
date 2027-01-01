package com.abk.kernel.utils

import android.system.Os
import android.system.OsConstants
import com.abk.kernel.data.model.PluginSettingsStore
import java.io.File

private const val NODE = "/dev/abk_plugins"

// The standalone node is optional. No su fallback, chmod or app-selected paths.
internal fun pluginTransport(nativeManager: Boolean): PluginSettingsStore {
    if (nativeManager) return PluginSettingsStore(
        read = { RootUtils.readAbkControlStatus().takeIf { it.success }?.output?.singleOrNull() },
        write = { RootUtils.writeAbkControlCommand(it).success }
    )
    return PluginSettingsStore(
        read = {
            runCatching {
                File(NODE).inputStream().use { input ->
                    val bytes = ByteArray(65536)
                    var n = 0
                    while (n < bytes.size) {
                        val count = input.read(bytes, n, bytes.size - n)
                        if (count <= 0) break
                        n += count
                    }
                    String(bytes, 0, n, Charsets.UTF_8)
                }
            }.getOrNull()
        },
        write = { command ->
            runCatching {
                val bytes = command.toByteArray(Charsets.US_ASCII)
                val fd = Os.open(NODE, OsConstants.O_WRONLY or OsConstants.O_CLOEXEC or OsConstants.O_NOFOLLOW, 0)
                try {
                    Os.write(fd, bytes, 0, bytes.size) == bytes.size
                } finally {
                    Os.close(fd)
                }
            }.getOrDefault(false)
        }
    )
}

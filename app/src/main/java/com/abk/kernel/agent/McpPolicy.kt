package com.abk.kernel.agent

import android.content.SharedPreferences

internal enum class McpAccess { DEVICE, MODULES, WORKSPACE, RUNS, ARTIFACTS, SUBMIT }

internal data class McpPolicy(
    val access: Set<McpAccess> = McpAccess.entries.toSet(),
    val timeoutSeconds: Int = 90,
    val wifi: Boolean = false,
) {
    fun allows(group: McpAccess) = group in access &&
        (group != McpAccess.SUBMIT || McpAccess.WORKSPACE in access)

    fun save(prefs: SharedPreferences) {
        prefs.edit().putStringSet("access", access.map { it.name }.toSet())
            .putInt("timeout", timeoutSeconds).putBoolean("wifi", wifi).apply()
    }

    companion object {
        val timeouts = listOf(30, 90, 180)
        fun load(prefs: SharedPreferences): McpPolicy {
            val groups = prefs.getStringSet("access", null)
            return McpPolicy(
                access = McpAccess.entries.filter { groups == null || it.name in groups }.toSet(),
                timeoutSeconds = prefs.getInt("timeout", 90).takeIf { it in timeouts } ?: 90,
                wifi = prefs.getBoolean("wifi", false)
            )
        }
    }
}

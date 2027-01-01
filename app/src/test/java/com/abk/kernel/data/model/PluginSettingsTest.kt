package com.abk.kernel.data.model

import org.junit.Assert.*
import org.junit.Test

class PluginSettingsTest {
    private val row = """{"spec":{"id":"demo","title":"Demo","version":"1","schema":1,
        "groups":[{"id":"main","title":"Main","items":[
        {"id":"flag","type":"switch","title":"Toggle","default":false},
        {"id":"level","type":"slider","title":"Level","min":-5,"max":5,"step":2,"default":1},
        {"id":"mode","type":"select","title":"Mode","options":[{"label":"Test","value":4}],"default":4},
        {"id":"size","type":"number","title":"Size","min":1,"max":5,"step":1,"default":3},
        {"id":"counter","type":"info","title":"Count"}]}]},"values":[0,1,4,3,9]}"""
    private val active = row.replace("[0,1,4", "[1,1,4")

    @Test fun parseBothTransportsAndIsolateInvalidRows() {
        val direct = devicePlugins("[$row]").single()
        assertEquals(direct, devicePlugins("""{"abk_plugins":[null,$row]}""").single())
        assertEquals(listOf(0, 1, 4, 3, 9), direct.fields.map { it.value })
        assertTrue(direct.fields[1].accepts(-3))
        for (raw in listOf("", "{}", """{"modules":[{"has_web_ui":true}]}""", "[$row,$row]",
            "[$row]".replace("demo", "demo other"), "[$row]".replace("counter", "flag"),
            "[$row]".replace("[0,1,4", "[2,1,4"), "[$row]".replace("[0,1,4", "[0,1"),
            "[$row]".replace("switch", "script"))) {
            assertTrue(raw, devicePlugins(raw).isEmpty())
        }
    }

    @Test fun invalidWritesNeverReachTransport() {
        val store = PluginSettingsStore({ "[$row]" }) { error("unexpected write") }
        for ((key, value) in mapOf("counter" to 0, "level" to 2, "mode" to 0, "size" to 6,
                "flag" to -1, "flag 1" to 0)) {
            assertFalse(store.update("demo", key, value).second)
        }
        assertFalse(store.update("other", null, null).second)
    }

    @Test fun writesAndResetsAreVerifiedAgainstDevice() {
        var snapshot = "[$row]"
        val commands = mutableListOf<String>()
        val store = PluginSettingsStore({ snapshot }) {
            commands.add(it)
            snapshot = if (it == "plugin demo") "[$row]" else "[$active]"
            true
        }
        assertTrue(store.update("demo", "flag", 1).second)
        assertTrue(store.update("demo", null, null).second)
        assertEquals(listOf("plugin demo flag 1", "plugin demo"), commands)
        val stale = PluginSettingsStore({ snapshot }) { true }
        assertFalse(stale.update("demo", "flag", 1).second)
    }
}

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

    private val persistent = row.replace("\"schema\":1", "\"schema\":1,\"storage\":\"persistent\"")

    @Test fun verifiedEditsRestoreOncePerBootAndResetForgetsThem() {
        var saved: String? = null
        var device = persistent
        val writes = mutableListOf<String>()
        val store = PluginSettingsStore({ "[$device]" }) { command ->
            writes.add(command)
            device = if (command == "plugin demo flag 1") persistent.replace("[0,1,4", "[1,1,4") else persistent
            true
        }
        fun session(boot: Int, kernel: String = "A") =
            PluginRestore(store, kernel, boot, { saved }, { saved = it; true })
        assertTrue(session(1).edit(store.load().single(), "flag", 1).second)
        assertNotNull(saved)
        device = persistent
        session(1).restore()
        session(2, "B").restore()
        session(2).restore { true }
        device = persistent.replace("\"version\":\"1\"", "\"version\":\"2\"")
        session(2).restore()
        device = persistent.replace("Toggle", "Renamed")
        session(2).restore()
        assertEquals(1, writes.size)
        device = persistent
        assertTrue(session(2).restore().second)
        assertEquals(1, store.load().single().fields.first().value)
        device = persistent
        session(2).restore()
        assertEquals(listOf("plugin demo flag 1", "plugin demo flag 1"), writes)
        assertTrue(session(2).edit(store.load().single(), null, null).second)
        assertNull(saved)
        session(3).restore()
        assertEquals(3, writes.size)
    }

    @Test fun noPersistenceWithoutDeclarationAndVerifiedWrite() {
        for (source in listOf(row, row.replace("\"schema\":1", "\"schema\":1,\"storage\":\"plugin\""), persistent)) {
            var device = source
            val store = PluginSettingsStore({ "[$device]" }) {
                if (source != persistent) device = source.replace("[0,1,4", "[1,1,4")
                true
            }
            val session = PluginRestore(store, "A", 10, { null }, { error("unexpected save") })
            assertEquals(source != persistent, session.edit(store.load().single(), "flag", 1).second)
        }
    }

    @Test fun deniedRestoreCanRetryAndCorruptStateIsIgnored() {
        var saved: String? = "broken"
        var device = persistent
        var access = true
        val store = PluginSettingsStore({ "[$device]" }) {
            if (access) device = persistent.replace("[0,1,4", "[1,1,4")
            access
        }
        fun session(boot: Int) = PluginRestore(store, "A", boot, { saved }, { saved = it; true })
        assertTrue(session(1).restore().second)
        assertTrue(session(1).edit(store.load().single(), "flag", 1).second)
        access = false
        device = persistent
        assertFalse(session(2).restore().second)
        access = true
        assertEquals(1, session(2).restore().first.single().fields.first().value)
    }

    @Test fun displayRulesPreserveDeviceIdentityAndValuePositions() {
        val source = row.replace("\"schema\":1", """"schema":1,"i18n":{"zh":{"Demo":"示例","Test":"测试"},"zh-CN":{"Demo":"本地示例"}}""")
            .replace("\"id\":\"mode\"", """"id":"mode","visibleWhen":{"id":"flag","equals":1}""")
            .replace("\"id\":\"size\"", """"id":"size","restartRequired":true,"visibleWhen":{"id":"mode","equals":4}""")
        val original = devicePlugins("[$source]").single()
        val hidden = original.forDisplay(java.util.Locale.CHINA)
        assertEquals("本地示例", hidden.title)
        assertEquals(listOf("flag", "level", "counter"), hidden.fields.map { it.id })
        assertEquals(9, hidden.fields.last().value)
        assertEquals(original.descriptor, hidden.descriptor)
        val visible = devicePlugins("[" + source.replace("[0,1,4", "[1,1,4") + "]").single()
        assertEquals("测试", visible.forDisplay(java.util.Locale.CHINA).fields[2].options[4])
        assertTrue(visible.fields[3].restartRequired)
        assertEquals("Demo", visible.forDisplay(java.util.Locale.ENGLISH).title)
        assertTrue(devicePlugins("[" + source.replace("\"id\":\"flag\",\"equals\"", "\"id\":\"size\",\"equals\"") + "]").isEmpty())
    }
}

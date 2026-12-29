package com.abk.kernel.data.model

import com.abk.kernel.viewmodel.toInputMap
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class OverlayFormTest {
    private val root = listOf(File(".."), File(".")).first { it.resolve("overlay.yaml").isFile }
    private val example = root.resolve("docs/build-overlay-v2.md").readText().replace("\r\n", "\n")
        .substringAfter("```yaml\n").substringBefore("\n```")
    private val repository = "owner/project@dev"

    @Test fun guideFormHidesStepsAndMapsVisibleInputs() {
        val form = requireNotNull(BuildOverlay.parse(example).form)
        fun resolve(vararg fields: Pair<String, String>): FormSnapshot {
            val config = KernelBuildConfig(overlayScope = form.scope(repository), overlayValues = mapOf(*fields))
            return form.evaluate(config, repository, "dev", mapOf("ignored" to "value"))
        }
        assertTrue("options" in resolve().errors)
        val hidden = resolve("options.label" to "weekly", "compression.level" to "9")
        assertEquals(listOf("options", "check"), hidden.pages.map { it.stage.id })
        assertEquals(mapOf("version" to "weekly", "debug_build" to "false"), hidden.inputs)
        val visible = resolve("options.label" to "weekly", "options.advanced" to "true",
            "compression.algorithms" to "zstd,debug,lz4")
        assertTrue(visible.errors.isEmpty())
        assertEquals("lz4|zstd", visible.inputs["algorithms"])
        val disabled = resolve("options.advanced" to "true", "options.debug" to "true", "compression.level" to "9")
        assertEquals("3", disabled.inputs["level"])
        assertTrue("compression.level" in disabled.disabled)
    }

    @Test fun translationsOnlyAffectPresentation() {
        val form = requireNotNull(BuildOverlay.parse(example).form)
        val config = KernelBuildConfig(overlayScope = form.scope(repository),
            overlayValues = mapOf("options.label" to "weekly"))
        val english = form.localized(java.util.Locale.UK).evaluate(config, repository, "dev", emptyMap())
        val chinese = form.localized(java.util.Locale.CHINA).evaluate(config, repository, "dev", emptyMap())
        assertEquals(english.inputs, chinese.inputs)
        assertEquals(listOf(ReviewItem("Version name", "weekly"), ReviewItem("Debug build", "Off")), english.review)
        assertEquals(listOf(ReviewItem("版本名称", "weekly"), ReviewItem("调试构建", "关闭")), chinese.review)
    }

    @Test fun officialTargetsPreserveTheirNativeInputs() {
        val overlay = BuildOverlay.parse(root.resolve("overlay-v2.yaml").readText())
        val form = requireNotNull(overlay.form)
        for (target in overlay.workflows.keys) {
            val config = KernelSupport.normalize(KernelBuildConfig(buildTarget = target))
            val base = config.toInputMap()
            val localized = form.localized(java.util.Locale.CHINA)
            assertTrue(base.keys.all { "input.$it" in localized.strings })
            val snapshot = localized.evaluate(config, repository, "dev", base)
            assertEquals(base, snapshot.inputs)
            assertTrue(snapshot.errors.toString(), snapshot.errors.isEmpty())
            assertEquals(if (target == BUILD_TARGET_ONEPLUS) 4 else 5, snapshot.pages.size)
        }
    }

    @Test fun staleValuesAndInvalidSchemasAreRejected() {
        val form = requireNotNull(BuildOverlay.parse(example).form)
        val saved = KernelBuildConfig(overlayScope = form.scope(repository), overlayValues = mapOf("options.label" to "old"))
        assertTrue("options" in form.evaluate(saved, "owner/project@other", "other", emptyMap()).errors)
        listOf(
            example.replace("type: slider", "type: exec"),
            example.replace("id: advanced", "id: label"),
            example.replace("options.advanced ==", "missing.flag =="),
            example.replace("build-demo.yml", "../demo.yml"),
            example.replace("transform: join", "transform: eval"),
            example.replace("\$repository.branch", "other")
        ).forEach { assertTrue(runCatching { BuildOverlay.parse(it) }.isFailure) }
    }

    @Test fun v3BindingsRoundTripAcrossTargets() {
        val source = root.resolve("overlay-v3.yaml").readText()
        val form = requireNotNull(BuildOverlay.parse(source).form).localized(java.util.Locale.CHINA)
        assertEquals(3, form.schema)
        fun snapshot(c: KernelBuildConfig) = form.evaluate(c, repository, "dev", c.toInputMap())
        for (target in listOf("gki", "custom_source", "oneplus")) {
            val initial = KernelBuildConfig()
            val config = KernelSupport.normalize(initial.updateOverlayField(snapshot(initial),
                form.scope(repository), "target.platform", target))
            assertEquals(target, config.buildTarget)
            val page = snapshot(config)
            assertTrue(page.errors.toString(), page.errors.isEmpty())
            assertEquals(config.toInputMap(), page.inputs)
            assertEquals(target == "oneplus", "features.use_bbr" in page.bindings)
            assertEquals(target != "oneplus", "features.use_zram" in page.bindings)
            val next = config.updateOverlayField(page, form.scope(repository), "root.provider", "BakaSU")
            assertEquals("BakaSU", snapshot(next).inputs[if (target == "oneplus") "ksu_variant" else "kernelsu_variant"])
        }
        for (invalid in listOf("kpm_password", "unknown")) {
            assertThrows(IllegalArgumentException::class.java) {
                BuildOverlay.parse(source.replace("bind: use_bbg", "bind: $invalid"))
            }
        }
    }

    @Test fun officialCatalogMatchesVisibleBindingsAndRootOptions() {
        val overlay = BuildOverlay.parse(root.resolve("overlay-v3.yaml").readText())
        val form = requireNotNull(overlay.form)
        val modules = root.resolve("build-modules").listFiles()!!.filter { it.isDirectory }.map {
            java.util.Properties().apply { it.resolve("module.prop").reader().use { stream -> load(stream) } }
        }
        for (target in overlay.workflows.keys) {
            val config = KernelSupport.normalize(KernelBuildConfig(buildTarget = target))
            val page = form.evaluate(config, repository, "dev", config.toInputMap())
            for (module in modules) {
                val input = module.getProperty("abkInput") ?: continue
                if (input == "always") continue
                assertEquals(input, target in module.getProperty("abkTargets").split(","),
                    input in page.bindings.values)
            }
            val choices = page.pages.flatMap { it.nodes }.single { it.bind == "root.variant" }.options
            assertEquals(form.workspace.roots.toSet(), choices.map { it.value }.toSet())
        }
    }

    @Test fun v3GuideIsStandaloneAndHiddenFieldsAreOmitted() {
        val source = root.resolve("docs/build-overlay-v3.md").readText().replace("\r\n", "\n")
            .substringAfter("version: 3\n").substringBefore("\n```")
        val form = requireNotNull(BuildOverlay.parse("version: 3\n$source").form)
        val config = KernelBuildConfig(overlayScope = form.scope(repository), overlayValues = mapOf("options.tag" to "saved"))
        val page = form.evaluate(config, repository, "dev", config.toInputMap())
        assertEquals(mapOf("debug" to "false"), page.inputs)
        val next = config.updateOverlayField(page, form.scope(repository), "options.debug", "true")
        assertEquals(mapOf("debug" to "true", "build_tag" to "saved"),
            form.evaluate(next, repository, "dev", next.toInputMap()).inputs)
    }

    @Test fun providerDependenciesAreTransientAndAppearInReview() {
        val form = requireNotNull(BuildOverlay.parse(root.resolve("overlay-v3.yaml").readText()).form)
            .localized(java.util.Locale.CHINA)
        for (variant in listOf("BakaSU", "Official", "SukiSU", "None", "NyaSU")) {
            val config = KernelSupport.normalize(KernelBuildConfig(kernelsuVariant = variant))
            val state = form.evaluate(config, repository, "dev", config.toInputMap())
            assertEquals(config.toInputMap(), state.inputs)
            assertTrue(state.errors.isEmpty())
            val automatic = state.review.filter { it.label == "自动依赖" }
            if (variant in setOf("None", "NyaSU")) {
                assertTrue(automatic.isEmpty())
            } else {
                val name = if (variant == "Official") "KernelSU" else variant
                assertEquals("$name → ABK Control", automatic.single().value)
                assertEquals(automatic.single(), state.automatic["root.variant"])
            }
        }
    }

    @Test fun repositoryPreviewExpandsKnownTransitiveDependencies() {
        val source = """
            version: 3
            workflow: demo.yml
            module_index:
              - {id: a, repository: https://github.com/example/a, depends: [b, c]}
              - {id: b, depends: [c]}
              - {id: c, roots: [NyaSU]}
            steps:
              - {id: pick, type: module_picker}
        """.trimIndent()
        val form = requireNotNull(BuildOverlay.parse(source).form)
        val config = KernelBuildConfig(kernelsuVariant = "NyaSU", nyasuModules = listOf("https://github.com/example/a.git"))
        val state = form.evaluate(config, repository, "dev", emptyMap())
        val rows = form.modules.moduleTree(form.modules.selectedModules(config, state.inputs))
        assertEquals(listOf("a", "b", "c", "c"), rows.map { it.module.id })
        assertEquals(listOf(0, 1, 2, 1), rows.map { it.depth })
        assertTrue(rows.all { it.rootRepo == "https://github.com/example/a" })
        assertEquals("a → b\na → b → c", state.automatic["module_picker"]?.value)
        assertTrue(form.evaluate(config.copy(nyasuModules = emptyList()), repository, "dev", emptyMap()).automatic.isEmpty())
        assertTrue(form.evaluate(config.copy(kernelsuVariant = "None"), repository, "dev", emptyMap()).errors.isNotEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            BuildOverlay.parse(source.replace("roots: [NyaSU]", "depends: [a]"))
        }
    }
}

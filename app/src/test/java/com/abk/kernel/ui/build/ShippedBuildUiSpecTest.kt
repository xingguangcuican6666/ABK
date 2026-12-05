package com.abk.kernel.ui.build

import com.abk.kernel.logic.BuildUiAnswers
import com.abk.kernel.logic.BuildUiFieldType
import com.abk.kernel.logic.BuildUiSpec
import com.abk.kernel.logic.BuildUiSpecParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The form shipped at `abk/buildui.yml` is what a fork inherits, so it has to keep parsing
 * and to stay wired to the workflow that actually exists. These assertions read the real file
 * from the repository root (the unit-test working directory is the module directory).
 */
class ShippedBuildUiSpecTest {

    private val shipped: BuildUiSpec = run {
        val file = java.io.File("../abk/buildui.yml")
        assertTrue("abk/buildui.yml is missing", file.isFile)
        when (val parsed = BuildUiSpecParser.parse(file.readText())) {
            is com.abk.kernel.logic.BuildUiParseResult.Ok -> parsed.spec
            is com.abk.kernel.logic.BuildUiParseResult.Error -> throw AssertionError(
                "abk/buildui.yml does not parse: ${parsed.message}"
            )
        }
    }

    @Test
    fun dispatchesTheShippedKernelWorkflow() {
        assertEquals("kernel-custom.yml", shipped.workflow)
        assertTrue(java.io.File("../.github/workflows/${shipped.workflow}").isFile)
    }

    @Test
    fun startsFromTheOfficialDefaults() {
        // A fork that inherits the file gets the same starting answers the team uses.
        val answers = BuildUiAnswers().reusing(shipped, emptyMap()).inputsOf(shipped)
        assertEquals("android14", answers["android_version"])
        assertEquals("6.1", answers["kernel_version"])
        assertEquals("66", answers["sub_level"])
        assertEquals("2022-01", answers["os_patch_level"])
        assertEquals("NyaSU", answers["kernelsu_variant"])
        assertEquals("Stable(标准)", answers["kernelsu_branch"])
        assertEquals("off", answers["virtualization_support"])
        assertEquals("false", answers["use_bbg"])
    }

    @Test
    fun everySelectValueLooksLikeAWorkflowChoice() {
        shipped.fields.filter { it.type == BuildUiFieldType.Select }.forEach { field ->
            assertTrue("${field.id} needs options", field.options.isNotEmpty())
            assertTrue(
                "${field.id} default ${field.defaultValue} is not one of its options",
                field.options.any { it.value == field.defaultValue },
            )
        }
    }

    @Test
    fun fieldIdsAreUniqueAndNonEmpty() {
        val ids = shipped.fields.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertNull(ids.firstOrNull { it.isBlank() })
    }
}

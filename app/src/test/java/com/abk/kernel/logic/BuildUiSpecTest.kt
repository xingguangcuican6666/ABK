package com.abk.kernel.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildUiSpecTest {

    @Test
    fun readsTheShippedShape() {
        val yaml = """
            # The kernel the team ships
            workflow: kernel-custom.yml
            title: Custom kernel
            description: "Build with your own options"
            fields:
              - id: android_version
                label: Android version
                type: select
                options: [android12, android13, android14]
                default: android13
                required: true
              - id: sub_level
                label: Sub level
                type: text
                default: "66"
              - id: clean_build
                label: Clean build
                type: bool
                default: true
              - id: extra_modules
                label: Extra modules
                type: multi
        """.trimIndent()

        val spec = ok(BuildUiSpecParser.parse(yaml))
        assertEquals("kernel-custom.yml", spec.workflow)
        assertEquals("Custom kernel", spec.title)
        assertEquals("Build with your own options", spec.description)
        assertEquals(listOf("android_version", "sub_level", "clean_build", "extra_modules"), spec.fields.map { it.id })
        val android = spec.fields[0]
        assertEquals(BuildUiFieldType.Select, android.type)
        assertEquals(listOf("android12", "android13", "android14"), android.options.map { it.value })
        assertEquals("android13", android.defaultValue)
        assertTrue(android.required)
        assertEquals("66", spec.fields[1].defaultValue)
        assertEquals(BuildUiFieldType.Bool, spec.fields[2].type)
        assertEquals("true", spec.fields[2].defaultValue)
        assertEquals(BuildUiFieldType.Multi, spec.fields[3].type)
    }

    @Test
    fun optionsMayBeMapsWithLabels() {
        val spec = ok(
            BuildUiSpecParser.parse(
                """
                workflow: w.yml
                fields:
                  - id: profile
                    type: select
                    options:
                      - value: sm8650
                        label: OnePlus 12
                      - value: mt6989
                        label: MediaTek
                """.trimIndent()
            )
        )
        val profile = spec.fields.single()
        assertEquals(listOf("sm8650", "mt6989"), profile.options.map { it.value })
        assertEquals(listOf("OnePlus 12", "MediaTek"), profile.options.map { it.label })
    }

    @Test
    fun blockScalarKeepsItsLines() {
        val spec = ok(
            BuildUiSpecParser.parse(
                """
                workflow: w.yml
                fields:
                  - id: defconfig
                    type: multi
                    default: |
                      gki_defconfig
                      vendor_defconfig
                """.trimIndent()
            )
        )
        assertEquals("gki_defconfig\nvendor_defconfig", spec.fields.single().defaultValue)
    }

    @Test
    fun aMissingWorkflowIsRejected() {
        val result = BuildUiSpecParser.parse("fields: []")
        assertTrue(result is BuildUiParseResult.Error)
    }

    @Test
    fun aPathInWorkflowIsRejected() {
        val result = BuildUiSpecParser.parse("workflow: ../evil.yml\nfields: []")
        assertTrue(result is BuildUiParseResult.Error)
    }

    @Test
    fun aSelectWithoutOptionsIsRejected() {
        assertTrue(
            BuildUiSpecParser.parse("workflow: w.yml\nfields:\n  - id: a\n    type: select")
                is BuildUiParseResult.Error
        )
    }

    @Test
    fun duplicateIdsAreRejected() {
        assertTrue(
            BuildUiSpecParser.parse("workflow: w.yml\nfields:\n  - id: a\n  - id: a")
                is BuildUiParseResult.Error
        )
    }

    @Test
    fun unknownTypeIsRejectedByName() {
        val result = BuildUiSpecParser.parse("workflow: w.yml\nfields:\n  - id: a\n    type: colour")
        val message = (result as BuildUiParseResult.Error).message
        assertTrue(message.contains("colour"))
    }

    @Test
    fun tabsAreRejectedWithALineNumber() {
        val result = BuildUiSpecParser.parse("workflow: w.yml\nfields:\n\t- id: a")
        val message = (result as BuildUiParseResult.Error).message
        assertTrue(message.startsWith("Line 3"))
    }

    @Test
    fun linksKeepTheirColonsInPlainScalars() {
        val spec = ok(
            BuildUiSpecParser.parse(
                """
                workflow: w.yml
                fields:
                  - id: url
                    type: text
                    default: https://github.com/owner/repo
                """.trimIndent()
            )
        )
        assertEquals("https://github.com/owner/repo", spec.fields.single().defaultValue)
    }

    @Test
    fun answersFillDefaultsAndCarryOnlyKnownIds() {
        val spec = ok(
            BuildUiSpecParser.parse(
                """
                workflow: w.yml
                fields:
                  - id: a
                    type: text
                    default: one
                  - id: b
                    type: bool
                  - id: c
                    type: select
                    options: [x, y]
                """.trimIndent()
            )
        )
        val answers = BuildUiAnswers()
            .reusing(spec, mapOf("a" to "typed", "gone" to "stale", "c" to "nope"))
            .inputsOf(spec)
        assertEquals(mapOf("a" to "typed", "b" to "false", "c" to "x"), answers)
    }

    @Test
    fun blankRequiredAnswersAreReported() {
        val spec = ok(
            BuildUiSpecParser.parse(
                "workflow: w.yml\nfields:\n  - id: a\n    required: true\n  - id: b"
            )
        )
        assertEquals(listOf("a"), BuildUiAnswers().missingRequired(spec).map { it.id })
        assertEquals(emptyList<BuildUiField>(), BuildUiAnswers().with("a", "x").missingRequired(spec))
    }

    @Test
    fun commentsInsideQuotesAreText() {
        val spec = ok(
            BuildUiSpecParser.parse(
                """
                workflow: w.yml
                title: "ship it #1"   # the hash in quotes stays
                fields: []
                """.trimIndent()
            )
        )
        assertEquals("ship it #1", spec.title)
    }

    @Test
    fun anEmptyFileIsAnError() {
        assertTrue(BuildUiSpecParser.parse("") is BuildUiParseResult.Error)
    }

    private fun ok(result: BuildUiParseResult): BuildUiSpec =
        (result as? BuildUiParseResult.Ok)?.spec
            ?: throw AssertionError("expected a spec, got $result")
}

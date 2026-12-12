package com.abk.kernel.data.repository

import com.abk.kernel.data.model.shouldOfferAppUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubRepositoryParsingTest {

    private val repository = GitHubRepository()

    @Test
    fun parsesGithubRepositoryUrlVariants() {
        assertEquals(
            GithubRepositoryParts("owner", "repo", "feature/test"),
            repository.parseGithubRepository("https://github.com/owner/repo/tree/feature/test")
        )
        assertEquals(
            GithubRepositoryParts("owner", "repo", null),
            repository.parseGithubRepository("git@github.com:owner/repo.git")
        )
        assertNull(repository.parseGithubRepository("https://gitlab.com/owner/repo"))
    }

    @Test
    fun parsesRuntimeModuleCatalogAndKeepsRuntimeRepositorySupport() {
        assertEquals(
            listOf("https://example.com/runtime-modules.json"),
            repository.runtimeModuleCatalogCandidates("https://example.com/runtime-modules.json")
        )
        assertTrue(repository.runtimeModuleCatalogCandidates("https://github.com/example/modules").isEmpty())

        val parsed = repository.parseRuntimeModuleCatalogDocument(
            """
                {
                  "name": "Runtime modules",
                  "modules": [
                    {
                      "id": "demo",
                      "name": "Demo module",
                      "author": "tester",
                      "versions": [{
                        "version": "1.2.3",
                        "versionCode": 123,
                        "zipUrl": "https://example.com/demo.zip",
                        "changelog": "Fixes"
                      }],
                      "website": "https://example.com",
                      "verified": true
                    },
                    { "name": "Missing download" }
                  ]
                }
            """.trimIndent(),
            "https://example.com/runtime-modules.json"
        )

        assertEquals("Runtime modules", parsed.name)
        assertEquals(1, parsed.modules.size)
        assertEquals(1, parsed.skippedCount)
        assertEquals("demo", parsed.modules.single().id)
        assertEquals("1.2.3", parsed.modules.single().version)
        assertEquals("https://example.com/demo.zip", parsed.modules.single().zipUrl)
        assertTrue(parsed.modules.single().verified)
    }

    @Test
    fun parsesBuildModuleCatalogKindsAndReadOnlyModuleSetChildren() {
        assertEquals(
            listOf(
                "https://raw.githubusercontent.com/owner/repo/main/abk-modules.json",
                "https://raw.githubusercontent.com/owner/repo/master/abk-modules.json"
            ),
            repository.buildModuleCatalogCandidates("https://github.com/owner/repo")
        )
        val parsed = repository.parseBuildModuleCatalogDocument(
            """
                {
                  "name": "Build modules",
                  "modules": [
                    {"name": "Patch module", "repoUrl": "https://github.com/example/patch"},
                    {
                      "name": "Module set",
                      "type": "module_set",
                      "repoUrl": "https://github.com/example/set",
                      "children": [{"id": "child", "name": "Child", "repoUrl": "https://github.com/example/child"}]
                    }
                  ]
                }
            """.trimIndent(),
            "https://github.com/owner/repo"
        )
        assertEquals(2, parsed.modules.size)
        assertEquals("module_set", parsed.modules.last().kind)
        assertEquals("https://github.com/example/child", parsed.modules.last().children.single().repoUrl)

        val children = repository.parseBuildModuleSetChildren(
            """
                ABK_MODULE_SET_KIND="module_set"
                ABK_MODULE_SET_ITEMS="
                linux|Linux patches|Patch-only child|https://github.com/example/linux|ignored|ignored
                sdk|NyaSU hooks|SDK child|https://github.com/example/sdk|ignored|ignored
                "
            """.trimIndent()
        )
        assertEquals(listOf("linux", "sdk"), children.map { it.id })
        assertEquals("https://github.com/example/linux", children.first().repoUrl)
    }

    @Test
    fun parsesAppUpdateMetadataAndKeepsStableUntouched() {
        val document = """
            {
              "stable": {
                "normal": {
                  "versionName": "1.2.0",
                  "versionCode": 10020,
                  "downloadUrl": "https://example.com/abk-stable.apk"
                }
              },
              "unstable": {
                "normal": {
                  "versionName": "1.2.1-dev",
                  "versionCode": 10020,
                  "downloadUrl": "https://nightly.link/example/normal.zip",
                  "buildTimestampEpochMillis": 1710000000000,
                  "sourceWorkflow": "Build ABK App",
                  "commitSha": "abc123",
                  "runId": 42
                },
                "dev": {
                  "versionName": "1.2.1-dev2",
                  "versionCode": 10021,
                  "downloadUrl": "https://nightly.link/example/dev.zip"
                }
              }
            }
        """.trimIndent()

        val parsed = repository.parseAppUpdateMetadata(document)

        assertEquals("1.2.0", parsed.stable.normal?.versionName)
        assertEquals("https://example.com/abk-stable.apk", parsed.stable.normal?.downloadUrl)
        assertEquals("1.2.1-dev", parsed.unstable.normal?.versionName)
        assertEquals(1710000000000, parsed.unstable.normal?.buildTimestampEpochMillis)
        assertEquals("Build ABK App", parsed.unstable.normal?.sourceWorkflow)
        assertEquals("1.2.1-dev2", parsed.unstable.dev?.versionName)
        assertNull(parsed.stable.dev)
    }

    @Test
    fun appUpdateComparisonUsesBuildTimestampForSameVersionCode() {
        assertTrue(
            shouldOfferAppUpdate(
                remote = com.abk.kernel.data.model.AppUpdateEntry(
                    versionName = "1.2.0",
                    versionCode = 10020,
                    buildTimestampEpochMillis = 2000L
                ),
                currentVersionCode = 10020,
                currentBuildTimestampEpochMillis = 1000L
            )
        )
        assertFalse(
            shouldOfferAppUpdate(
                remote = com.abk.kernel.data.model.AppUpdateEntry(
                    versionName = "1.2.0",
                    versionCode = 10020,
                    buildTimestampEpochMillis = 1000L
                ),
                currentVersionCode = 10020,
                currentBuildTimestampEpochMillis = 1000L
            )
        )
        assertTrue(
            shouldOfferAppUpdate(
                remote = com.abk.kernel.data.model.AppUpdateEntry(
                    versionName = "1.3.0",
                    versionCode = 10021,
                    buildTimestampEpochMillis = 500L
                ),
                currentVersionCode = 10020,
                currentBuildTimestampEpochMillis = 999999L
            )
        )
    }

    @Test
    fun parsesKernelVersionFromMakefileHeader() {
        val makefile = """
            # SPDX-License-Identifier: GPL-2.0
            VERSION = 5
            PATCHLEVEL = 10
            SUBLEVEL = 177
            EXTRAVERSION =
            NAME = Dare mighty things
        """.trimIndent()
        val detected = repository.parseMakefileKernelVersion(makefile)
        assertEquals(DetectedKernelVersion(5, 10, 177), detected)
        assertEquals("5.10.177", detected?.toVersionString())
    }

    @Test
    fun ignoresExtraversionAndCommentsAndToleratesWhitespace() {
        val makefile = """
            VERSION = 6
            # a comment line
            PATCHLEVEL   =   12
            EXTRAVERSION = -rc3
            SUBLEVEL=38
        """.trimIndent()
        assertEquals(DetectedKernelVersion(6, 12, 38), repository.parseMakefileKernelVersion(makefile))
    }

    @Test
    fun returnsNullWhenVersionFieldsMissing() {
        val makefile = """
            VERSION = 5
            PATCHLEVEL = 15
            NAME = No sublevel here
        """.trimIndent()
        assertNull(repository.parseMakefileKernelVersion(makefile))
        assertNull(repository.parseMakefileKernelVersion(""))
    }
}

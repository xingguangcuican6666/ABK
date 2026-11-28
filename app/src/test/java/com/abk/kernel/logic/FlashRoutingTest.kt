package com.abk.kernel.logic

import com.abk.kernel.data.model.ArtifactCategory
import com.abk.kernel.data.model.ArtifactType
import com.abk.kernel.data.model.BuildArtifact
import com.abk.kernel.data.model.DownloadedArtifact
import com.abk.kernel.data.model.WorkflowRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashRoutingTest {

    @Test
    fun doesNotSurfaceManifestNoticeWhenOpeningFlashList() {
        val group = workflowGroupWithManifestNotice()

        assertTrue(
            manifestNoticeCandidates(
                flashDetailRouteActive = false,
                selectedRunId = null,
                workflowGroups = listOf(group),
            ).isEmpty()
        )
    }

    @Test
    fun surfacesManifestNoticeOnlyForOpenedWorkflowDetail() {
        val group = workflowGroupWithManifestNotice()

        assertEquals(
            listOf(group.local.single()),
            manifestNoticeCandidates(
                flashDetailRouteActive = true,
                selectedRunId = group.runId,
                workflowGroups = listOf(group),
            )
        )
    }

    @Test
    fun filtersAbkManagerArtifactsOutOfWorkflowGroups() {
        val groups = buildWorkflowGroups(
            remoteArtifacts = listOf(
                BuildArtifact(
                    id = 1L,
                    name = "abk-apks",
                    sizeInBytes = 1L,
                    archiveDownloadUrl = "https://example.com/abk.zip",
                    expired = false,
                    createdAt = "",
                    runId = 99L,
                    runTitle = "Build ABK App",
                    runNumber = 1,
                    runCreatedAt = ""
                )
            ),
            downloadedArtifacts = emptyList(),
            unlinkedWorkflowTitle = "Unlinked",
            runs = emptyMap()
        )

        assertEquals(1, groups.size)
        val group = groups.first()
        assertTrue(group.remote.isEmpty())
        assertTrue(group.local.isEmpty())
        assertTrue(group.categories.isEmpty())
        assertFalse(group.hasManagerArtifact())
    }

    @Test
    fun hidesAbkManagerWorkflowFromFlashList() {
        val run = WorkflowRun(
            id = 77L,
            name = "Build ABK App Dev",
            status = "completed",
            conclusion = "success",
            htmlUrl = "",
            createdAt = "",
            updatedAt = "",
            runNumber = 12,
            workflowId = 1L,
            headBranch = "dev",
            displayTitle = "Build ABK App Dev"
        )
        val group = emptyWorkflowGroupFor(run, "Unlinked")

        assertTrue(run.isAbkManagerFlashRun(group.runTitle))
        assertFalse(group.shouldAppearInWorkflowList(run))
    }

    @Test
    fun keepsKsuManagerArtifactsVisible() {
        val groups = buildWorkflowGroups(
            remoteArtifacts = listOf(
                BuildArtifact(
                    id = 2L,
                    name = "KernelSU-Manager.apk",
                    sizeInBytes = 1L,
                    archiveDownloadUrl = "https://example.com/ksu.apk",
                    expired = false,
                    createdAt = "",
                    runId = 100L,
                    runTitle = "KernelSU Manager",
                    runNumber = 2,
                    runCreatedAt = ""
                )
            ),
            downloadedArtifacts = emptyList(),
            unlinkedWorkflowTitle = "Unlinked",
            runs = emptyMap()
        )

        assertEquals(1, groups.size)
        val group = groups.first()
        assertEquals(listOf(ArtifactCategory.MANAGER), group.categories.toList())
        assertTrue(group.hasManagerArtifact())
        assertEquals(ArtifactType.KSU_MANAGER, artifactTypeForGroup(group))
    }

    @Test
    fun hidesKsuManagerWorkflowWithoutKernelArtifacts() {
        val run = WorkflowRun(
            id = 88L,
            name = "Build KernelSU Manager",
            status = "completed",
            conclusion = "success",
            htmlUrl = "",
            createdAt = "",
            updatedAt = "",
            runNumber = 3,
            workflowId = 1L,
            headBranch = "dev",
            displayTitle = "Build KernelSU Manager"
        )
        val groups = buildWorkflowGroups(
            remoteArtifacts = listOf(
                BuildArtifact(
                    id = 4L,
                    name = "KernelSU-Manager.apk",
                    sizeInBytes = 1L,
                    archiveDownloadUrl = "https://example.com/ksu.apk",
                    expired = false,
                    createdAt = "",
                    runId = run.id,
                    runTitle = run.displayTitle.orEmpty(),
                    runNumber = run.runNumber,
                    runCreatedAt = ""
                )
            ),
            downloadedArtifacts = emptyList(),
            unlinkedWorkflowTitle = "Unlinked",
            runs = mapOf(run.id to run),
        )

        assertEquals(1, groups.size)
        assertFalse(groups.single().shouldAppearInWorkflowList(run))
    }

    @Test
    fun hidesArtifactsWhoseRunIsNoLongerAKernelBuild() {
        val run = WorkflowRun(
            id = 89L,
            name = "Build ABK CLI",
            status = "completed",
            conclusion = "success",
            htmlUrl = "",
            createdAt = "",
            updatedAt = "",
            runNumber = 16,
            workflowId = 1L,
            headBranch = "dev",
            displayTitle = "feat(ci): support custom Lineage-like kernel source builds (#233)"
        )
        val group = buildWorkflowGroups(
            remoteArtifacts = listOf(
                BuildArtifact(
                    id = 5L,
                    name = "None_kernel-android14-6.1",
                    sizeInBytes = 1L,
                    archiveDownloadUrl = "https://example.com/kernel.zip",
                    expired = false,
                    createdAt = "",
                    runId = run.id,
                    runTitle = run.displayTitle.orEmpty(),
                    runNumber = run.runNumber,
                    runCreatedAt = ""
                )
            ),
            downloadedArtifacts = emptyList(),
            unlinkedWorkflowTitle = "Unlinked",
            runs = mapOf(run.id to run),
        ).single()

        assertTrue(group.hasRemoteKernelArtifact())
        assertFalse(group.shouldAppearInWorkflowList(run))
    }

    @Test
    fun hidesUnlinkedFilesThatOnlyLookLikeAKernel() {
        // "kernel" sits in a bundle's name, but no run and no kernel artifact back it.
        val group = buildWorkflowGroups(
            remoteArtifacts = emptyList(),
            downloadedArtifacts = listOf(
                DownloadedArtifact(
                    id = 6L,
                    name = "NotKernel-tools.zip",
                    filePath = "/tmp/tools.zip",
                    type = ArtifactType.OTHER,
                    sizeBytes = 1L,
                    runId = 404L,
                )
            ),
            unlinkedWorkflowTitle = "Unlinked",
        ).single()

        assertFalse(group.shouldAppearInWorkflowList(null))
    }

    @Test
    fun keepsUnlinkedKernelPackageVisible() {
        val group = buildWorkflowGroups(
            remoteArtifacts = emptyList(),
            downloadedArtifacts = listOf(
                DownloadedArtifact(
                    id = 7L,
                    name = "custom-kernel.zip",
                    filePath = "/tmp/custom-kernel.zip",
                    type = ArtifactType.KERNEL_PACKAGE,
                    sizeBytes = 1L,
                    runId = 405L,
                )
            ),
            unlinkedWorkflowTitle = "Unlinked",
        ).single()

        assertTrue(group.shouldAppearInWorkflowList(null))
    }

    @Test
    fun keepsSuccessfulLineageKernelRunVisibleBeforeArtifactsArrive() {
        val run = WorkflowRun(
            id = 32330451402L,
            name = "Android 内核构建-类 LineageOS 源码",
            status = "completed",
            conclusion = "success",
            htmlUrl = "https://github.com/xingguangcuicanrec/ABK/actions/runs/32330451402",
            createdAt = "2026-08-20T04:03:16Z",
            updatedAt = "2026-08-20T04:17:07Z",
            runNumber = 5,
            workflowId = 337872312L,
            headBranch = "dev",
            displayTitle = "Android 内核构建-类 LineageOS 源码"
        )
        val group = emptyWorkflowGroupFor(run, "Unlinked")

        assertTrue(run.isSuccessfulKernelFlashRun())
        assertTrue(group.shouldAppearInWorkflowList(run))
    }

    @Test
    fun recognizesLineageKernelPackageFromSuccessfulRun() {
        val run = successfulLineageKernelRun()
        val groups = buildWorkflowGroups(
            remoteArtifacts = listOf(
                BuildArtifact(
                    id = 9393097992L,
                    name = "None_kernel-android12-5.10-256",
                    sizeInBytes = 68658102L,
                    archiveDownloadUrl = "https://api.github.com/repos/xingguangcuicanrec/ABK/actions/artifacts/9393097992/zip",
                    expired = false,
                    createdAt = "2026-08-20T04:17:01Z",
                    runId = run.id,
                    runTitle = run.displayTitle.orEmpty(),
                    runNumber = run.runNumber,
                    runCreatedAt = run.createdAt,
                    runHtmlUrl = run.htmlUrl,
                )
            ),
            downloadedArtifacts = emptyList(),
            unlinkedWorkflowTitle = "Unlinked",
            runs = mapOf(run.id to run),
        )

        val group = groups.single()
        assertEquals(1, group.remote.size)
        assertEquals(listOf(ArtifactCategory.KERNEL), group.categories.toList())
        assertTrue(group.hasRemoteKernelArtifact())
        assertTrue(group.shouldAppearInWorkflowList(run))
    }

    @Test
    fun doesNotTreatCommitTitleAsKernelWorkflowName() {
        val run = WorkflowRun(
            id = 32264674101L,
            name = "Build ABK CLI",
            status = "completed",
            conclusion = "success",
            htmlUrl = "https://github.com/xingguangcuicanrec/ABK/actions/runs/32264674101",
            createdAt = "2026-08-19T14:32:56Z",
            updatedAt = "2026-08-19T14:43:00Z",
            runNumber = 16,
            workflowId = 288730750L,
            headBranch = "dev",
            displayTitle = "feat(ci): support custom Lineage-like kernel source builds (#233)",
        )
        val group = emptyWorkflowGroupFor(run, "Unlinked")

        assertFalse(run.isSuccessfulKernelFlashRun())
        assertFalse(group.shouldAppearInWorkflowList(run))
    }

    private fun successfulLineageKernelRun() = WorkflowRun(
        id = 32330451402L,
        name = "Android 内核构建-类 LineageOS 源码",
        status = "completed",
        conclusion = "success",
        htmlUrl = "https://github.com/xingguangcuicanrec/ABK/actions/runs/32330451402",
        createdAt = "2026-08-20T04:03:16Z",
        updatedAt = "2026-08-20T04:17:07Z",
        runNumber = 5,
        workflowId = 337872312L,
        headBranch = "dev",
        displayTitle = "Android 内核构建-类 LineageOS 源码",
    )

    private fun workflowGroupWithManifestNotice(): WorkflowArtifactGroup {
        val run = successfulLineageKernelRun()
        val artifact = DownloadedArtifact(
            id = 1L,
            name = "lineage-kernel.zip",
            filePath = "/tmp/lineage-kernel.zip",
            type = ArtifactType.KERNEL_PACKAGE,
            sizeBytes = 1L,
            runId = run.id,
            verified = true,
            manifestClientNotice = "{\"message\":\"custom source\"}",
        )
        return buildWorkflowGroups(
            remoteArtifacts = emptyList(),
            downloadedArtifacts = listOf(artifact),
            unlinkedWorkflowTitle = "Unlinked",
            runs = mapOf(run.id to run),
        ).single()
    }

    private fun artifactTypeForGroup(group: WorkflowArtifactGroup): ArtifactType =
        group.remote.firstOrNull()?.let { com.abk.kernel.utils.DownloadUtils.classifyArtifact(it.name) }
            ?: group.local.firstOrNull()?.type
            ?: ArtifactType.OTHER
}

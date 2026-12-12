package com.abk.kernel.viewmodel

import com.abk.kernel.data.model.GitHubReleaseSummary
import com.abk.kernel.data.model.KernelBuildConfig
import com.abk.kernel.data.model.PrebuiltGkiAsset
import com.abk.kernel.data.model.ReleaseAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrebuiltGkiSelectionTest {

    @Test
    fun releaseAndAssetConversionUseStableFallbackIds() {
        val release = prebuiltGkiReleaseFromGitHub(
            GitHubReleaseSummary(
                id = 0L,
                tagName = "gki-android14-6.1.162",
                name = "",
                htmlUrl = "https://github.com/example/repo/releases/tag/gki",
                publishedAt = "2026-03-01T00:00:00Z",
                body = "Prebuilt boot.img"
            )
        )
        val assets = prebuiltGkiAssetsFromReleaseAssets(
            release,
            listOf(
                ReleaseAsset(
                    id = 0L,
                    name = "boot-android14-6.1.162.img",
                    size = 1234L,
                    browserDownloadUrl = "https://example.com/boot.img"
                )
            )
        )

        assertTrue(release.id > 0L)
        assertEquals(0L, release.apiId)
        assertEquals("gki-android14-6.1.162", release.name)
        assertEquals(1, assets.size)
        assertTrue(assets.first().id > 0L)
        assertEquals("gki-android14-6.1.162", assets.first().releaseTag)
        assertEquals(1234L, assets.first().sizeBytes)
    }

    @Test
    fun onlyFullMatrixTagsQualifyEvenWhenAppNotesMentionGki() {
        val matrix = listOf("full-feature-27064565676-a1", "full-feature-26822860389-a3")
        val unrelated = listOf("app_v1.2.9", "app_v1.2.7", "app_v1.2.1", "gki-android14-boot",
            "full-feature-123", "full-feature-123-a1-extra", "other-full-feature-123-a1")
        val releases = matrix.map { GitHubReleaseSummary(tagName = it, htmlUrl = "") } +
            unrelated.map { GitHubReleaseSummary(tagName = it, htmlUrl = "", name = it,
                body = "修复预编译 GKI 全属性矩阵 boot.img 和 AnyKernel3 下载") }
        assertEquals(matrix, releases.filter(::isPrebuiltGkiReleaseCandidate).map { it.tagName })
    }

    @Test
    fun filtersPrebuiltAssetCandidates() {
        assertTrue(isPrebuiltGkiCandidate(asset("boot-android14-6.1.162.img")))
        assertTrue(isPrebuiltGkiCandidate(asset("AnyKernel3-android14-6.1.162.zip")))
        assertFalse(isPrebuiltGkiCandidate(asset("KernelSU-Manager.apk")))
    }

    @Test
    fun comparatorPrefersRecommendedAndroidKernelPatchMatch() {
        val recommended = KernelBuildConfig(
            androidVersion = "android14",
            kernelVersion = "6.1",
            subLevel = "162",
            osPatchLevel = "2026-03"
        )
        val exact = asset(
            name = "boot-android14-6.1.162-2026-03.img",
            releaseTag = "gki-android14-6.1.162",
            releaseName = "Android 14 GKI",
            releaseBody = "2026-03"
        )
        val generic = asset(
            name = "boot-6.1.141.img",
            releaseTag = "gki-6.1.141",
            publishedAt = "2026-04-01T00:00:00Z"
        )

        val sorted = listOf(generic, exact).sortedWith(prebuiltGkiComparator(recommended))

        assertEquals(exact, sorted.first())
        assertTrue(prebuiltRecommendationScore(exact, recommended) > prebuiltRecommendationScore(generic, recommended))
    }

    private fun asset(
        name: String,
        releaseTag: String = "test",
        releaseName: String = "Test",
        releaseBody: String = "",
        publishedAt: String = "2026-03-01T00:00:00Z"
    ): PrebuiltGkiAsset = PrebuiltGkiAsset(
        id = name.hashCode().toLong().let { if (it < 0) -it else it },
        name = name,
        sizeBytes = 1L,
        browserDownloadUrl = "https://example.com/$name",
        releaseTag = releaseTag,
        releaseName = releaseName,
        releaseHtmlUrl = "https://example.com/releases/$releaseTag",
        publishedAt = publishedAt,
        releaseBody = releaseBody
    )
}

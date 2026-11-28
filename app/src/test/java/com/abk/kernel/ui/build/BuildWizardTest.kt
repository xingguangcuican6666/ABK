package com.abk.kernel.ui.build

import com.abk.kernel.data.model.BUILD_TARGET_CUSTOM_SOURCE
import com.abk.kernel.data.model.BUILD_TARGET_GKI
import com.abk.kernel.data.model.BUILD_TARGET_ONEPLUS
import com.abk.kernel.data.model.KSU_VARIANT_NONE
import com.abk.kernel.data.model.KSU_VARIANT_NYASU
import com.abk.kernel.data.model.KernelBuildConfig
import io.github.xingguangcuican6666.abk.ui.components.AbkStepState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildWizardTest {

    @Test
    fun stepStatesMarksEarlierCompleteAndLaterPending() {
        assertEquals(
            listOf(
                AbkStepState.Complete,
                AbkStepState.Complete,
                AbkStepState.Current,
                AbkStepState.Pending,
                AbkStepState.Pending,
            ),
            stepStates(currentIndex = 2),
        )
        assertEquals(
            List(BuildWizardSteps.size) { AbkStepState.Pending }
                .toMutableList()
                .also { it[0] = AbkStepState.Current },
            stepStates(currentIndex = 0),
        )
        assertEquals(
            List(BuildWizardSteps.size - 1) { AbkStepState.Complete } + AbkStepState.Current,
            stepStates(currentIndex = BuildWizardSteps.lastIndex),
        )
    }

    @Test
    fun stepStatesClampsOutOfRangeIndexesAndHonoursCustomCount() {
        // 越界索引不能抛异常，也不能产生“没有当前步”的进度条。
        assertEquals(stepStates(0), stepStates(currentIndex = -3))
        assertEquals(stepStates(BuildWizardSteps.lastIndex), stepStates(currentIndex = 99))
        assertEquals(listOf(AbkStepState.Current), stepStates(currentIndex = 5, count = 1))
        assertEquals(emptyList<AbkStepState>(), stepStates(currentIndex = 0, count = 0))
    }

    @Test
    fun canAdvanceTargetForEverySupportedPlatform() {
        listOf(BUILD_TARGET_GKI, BUILD_TARGET_ONEPLUS, BUILD_TARGET_CUSTOM_SOURCE).forEach { target ->
            assertTrue("<$target> should be selectable", canAdvanceFrom(KernelBuildConfig(buildTarget = target), BuildWizardStep.Target))
        }
        assertFalse(canAdvanceFrom(KernelBuildConfig(buildTarget = "not-a-target"), BuildWizardStep.Target))
    }

    @Test
    fun canAdvanceKernelRequiresACompleteVersionLine() {
        assertTrue(canAdvanceFrom(KernelBuildConfig(buildTarget = BUILD_TARGET_GKI), BuildWizardStep.Kernel))
        // normalize() 会把空值补成默认版本线，所以只有自定义源码会真正卡住。
        assertFalse(
            canAdvanceFrom(
                KernelBuildConfig(buildTarget = BUILD_TARGET_CUSTOM_SOURCE, sourceUrl = "", sourceRef = ""),
                BuildWizardStep.Kernel,
            )
        )
        assertFalse(
            canAdvanceFrom(
                KernelBuildConfig(
                    buildTarget = BUILD_TARGET_CUSTOM_SOURCE,
                    sourceUrl = "https://user:pass@github.com/example/kernel.git",
                    sourceRef = "lineage-21",
                ),
                BuildWizardStep.Kernel,
            )
        )
        assertTrue(
            canAdvanceFrom(
                KernelBuildConfig(
                    buildTarget = BUILD_TARGET_CUSTOM_SOURCE,
                    sourceUrl = "https://github.com/example/kernel.git",
                    sourceRef = "lineage-21",
                    sourceDefconfigs = listOf("gki_defconfig"),
                ),
                BuildWizardStep.Kernel,
            )
        )
    }

    @Test
    fun rootStepAcceptsNyasuAndNoneOnly() {
        assertTrue(canAdvanceFrom(KernelBuildConfig(kernelsuVariant = KSU_VARIANT_NYASU), BuildWizardStep.Root))
        assertTrue(canAdvanceFrom(KernelBuildConfig(kernelsuVariant = KSU_VARIANT_NONE), BuildWizardStep.Root))
        // 旧变体归一成 NyaSU，而不是把用户挡在向导里。
        assertTrue(canAdvanceFrom(KernelBuildConfig(kernelsuVariant = "SukiSU"), BuildWizardStep.Root))
    }

    @Test
    fun featuresAndReviewStepsNeverBlock() {
        assertTrue(canAdvanceFrom(KernelBuildConfig(), BuildWizardStep.Features))
        assertTrue(canAdvanceFrom(KernelBuildConfig(), BuildWizardStep.Review))
    }
}

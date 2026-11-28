package com.abk.kernel.logic

import com.abk.kernel.data.model.ArtifactType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashTargetTest {

    @Test
    fun kernelImageTargetsTheDetectedDefaultPartition() {
        val target = flashTargetFor(
            type = ArtifactType.KERNEL_IMG,
            partitions = listOf("init_boot", "boot", "vendor_boot"),
            defaultPartition = "init_boot",
            supportsInactiveSlot = true,
        )

        assertEquals(FlashAction.Image, target?.action)
        assertEquals("init_boot", target?.partition)
    }

    @Test
    fun kernelImageFallsBackToTheFirstKnownPartition() {
        val target = flashTargetFor(
            type = ArtifactType.KERNEL_IMG,
            partitions = listOf("boot"),
            defaultPartition = "vendor_boot",
            supportsInactiveSlot = false,
        )

        assertEquals("boot", target?.partition)
    }

    @Test
    fun anyKernelPackageUsesTheZipScriptAndOffersTheOtherSlot() {
        val target = flashTargetFor(
            type = ArtifactType.KERNEL_PACKAGE,
            partitions = listOf("boot"),
            defaultPartition = "boot",
            supportsInactiveSlot = true,
        )

        assertEquals(FlashAction.AnyKernel3, target?.action)
        assertTrue(target?.allowInactiveSlot == true)
    }

    @Test
    fun anyKernelPackageWithoutSlotSupportHidesTheOtherSlot() {
        val target = flashTargetFor(
            type = ArtifactType.ANYKERNEL3,
            partitions = listOf("boot"),
            defaultPartition = "boot",
            supportsInactiveSlot = false,
        )

        assertFalse(target?.allowInactiveSlot == true)
    }

    @Test
    fun managerAndModuleArtifactsAreNotFlashedHere() {
        listOf(ArtifactType.ABK_MANAGER, ArtifactType.KSU_MANAGER, ArtifactType.SUSFS_MODULE, ArtifactType.OTHER)
            .forEach { type ->
                assertNull(type.name, flashTargetFor(type, listOf("boot"), "boot", true))
            }
    }

    @Test
    fun flashingNeedsRootAndAKnownTarget() {
        assertTrue(canFlash(ArtifactType.KERNEL_IMG, rootGranted = true, targets = listOf("boot")))
        assertFalse(canFlash(ArtifactType.KERNEL_IMG, rootGranted = false, targets = listOf("boot")))
        assertFalse(canFlash(ArtifactType.KERNEL_IMG, rootGranted = true, targets = emptyList()))
        assertFalse(canFlash(ArtifactType.KSU_MANAGER, rootGranted = true, targets = listOf("boot")))
    }
}

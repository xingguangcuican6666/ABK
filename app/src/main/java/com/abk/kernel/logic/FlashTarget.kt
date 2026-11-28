package com.abk.kernel.logic

import com.abk.kernel.data.model.ArtifactType

/**
 * What a flash action would do to a downloaded artifact, decided without touching the device.
 *
 * Kept Compose-free so the choice between "write this image to a partition" and "run this
 * AnyKernel3 zip into a slot" can be unit tested; the UI only renders the result.
 */
enum class FlashAction { Image, AnyKernel3 }

data class FlashTarget(
    val action: FlashAction,
    /** Partition the image is written to; empty for an AnyKernel3 target. */
    val partition: String = "",
    /** True when the user may also pick the other slot; the zip decides for itself otherwise. */
    val allowInactiveSlot: Boolean = false,
)

/** The partitions a kernel image can be written to, in the order the device reports them. */
const val FLASH_DEFAULT_PARTITION = "boot"

/**
 * Returns the flash shape for [type], or null when the artifact cannot be flashed directly
 * (manager APKs and module zips install through other paths).
 */
fun flashTargetFor(
    type: ArtifactType,
    partitions: List<String>,
    defaultPartition: String,
    supportsInactiveSlot: Boolean,
): FlashTarget? = when (type) {
    ArtifactType.KERNEL_IMG -> FlashTarget(
        action = FlashAction.Image,
        partition = when {
            defaultPartition.isNotBlank() && partitions.contains(defaultPartition) -> defaultPartition
            partitions.isNotEmpty() -> partitions.first()
            else -> FLASH_DEFAULT_PARTITION
        },
    )
    ArtifactType.KERNEL_PACKAGE, ArtifactType.ANYKERNEL3 -> FlashTarget(
        action = FlashAction.AnyKernel3,
        allowInactiveSlot = supportsInactiveSlot,
    )
    ArtifactType.ABK_MANAGER,
    ArtifactType.KSU_MANAGER,
    ArtifactType.SUSFS_MODULE,
    ArtifactType.OTHER -> null
}

/** A flash needs root; the target list only decides what would be written. */
fun canFlash(type: ArtifactType, rootGranted: Boolean, targets: List<String>): Boolean =
    rootGranted && targets.isNotEmpty() && flashTargetFor(
        type = type,
        partitions = targets,
        defaultPartition = targets.first(),
        supportsInactiveSlot = targets.size > 1,
    ) != null

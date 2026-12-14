package com.abk.kernel.data.model

// Only explicit bindings can update existing build plans. Other fields stay scoped to the overlay.
internal fun KernelBuildConfig.selectOverlayTarget(target: String): KernelBuildConfig =
    if (target == BUILD_TARGET_ONEPLUS) {
        copy(
            buildTarget = BUILD_TARGET_ONEPLUS,
            androidVersion = "android14",
            kernelVersion = "6.1",
            kernelsuVariant = KSU_VARIANT_NONE,
            cancelSusfs = true,
            useKpm = false,
            useBbg = true,
            onePlusCpu = "sm8650",
            onePlusDeviceManifest = "oneplus_12_b",
            onePlusUseLz4kd = false,
            onePlusUseBbr = false,
            onePlusUseProxyOptimization = true,
            onePlusUseUnicodeBypass = false
        )
    } else if (target == BUILD_TARGET_CUSTOM_SOURCE) {
        copy(
            buildTarget = BUILD_TARGET_CUSTOM_SOURCE,
            kernelsuVariant = KSU_VARIANT_NONE,
            kernelsuBranch = KSU_BRANCH_STABLE,
            sourceUrl = sourceUrl,
            sourceRef = sourceRef,
            sourceAccessMode = SOURCE_ACCESS_PUBLIC,
            sourceDefconfigs = sourceDefconfigs.ifEmpty { listOf("gki_defconfig") },
            sourceDeviceLabel = sourceDeviceLabel,
            useZram = false,
            useBbg = false,
            useDdk = false,
            useNtsync = false,
            useNetworking = false,
            useKpm = false,
            useRekernel = false,
            cancelSusfs = true,
            virtualizationSupport = "off",
            customKernelOptions = emptyList()
        )
    } else {
        copy(
            buildTarget = BUILD_TARGET_GKI,
            kernelsuVariant = KSU_VARIANT_NONE
        )
    }

internal val overlayBindings = mapOf(
    "build.target" to "radio_card", "root.variant" to "radio_card",
    "virtualization_support" to "select", "zram_extra_algos" to "multi_select",
    "version" to "text_input", "build_time" to "text_input",
    "use_zram" to "switch",
    "use_bbg" to "switch",
    "use_networking" to "switch",
    "use_rekernel" to "switch",
    "use_ntsync" to "switch",
    "supp_op" to "switch",
    "use_lz4kd" to "switch",
    "use_bbr" to "switch",
    "use_proxy_optimization" to "switch",
    "use_unicode_bypass" to "switch",
    "zram_full_algo" to "switch",
)

internal fun KernelBuildConfig.updateOverlayField(
    snapshot: FormSnapshot, scope: String, id: String, value: String
): KernelBuildConfig {
    if (id in snapshot.disabled || id !in snapshot.values) return this
    return when (snapshot.bindings[id]) {
        null -> copy(overlayScope = scope, overlayValues =
            overlayValues.takeIf { overlayScope == scope }.orEmpty() + (id to value))
        "build.target" -> if (value == buildTarget) this else selectOverlayTarget(value)
        "root.variant" -> copy(kernelsuVariant = value)
        "virtualization_support" -> copy(virtualizationSupport = value)
        "zram_extra_algos" -> copy(zramExtraAlgos = value)
        "version" -> copy(version = value)
        "build_time" -> copy(buildTime = value)
        "use_zram" -> copy(useZram = value.toBooleanStrict())
        "use_bbg" -> copy(useBbg = value.toBooleanStrict())
        "use_networking" -> copy(useNetworking = value.toBooleanStrict())
        "use_rekernel" -> copy(useRekernel = value.toBooleanStrict())
        "use_ntsync" -> copy(useNtsync = value.toBooleanStrict())
        "supp_op" -> copy(suppOp = value.toBooleanStrict())
        "use_lz4kd" -> copy(onePlusUseLz4kd = value.toBooleanStrict())
        "use_bbr" -> copy(onePlusUseBbr = value.toBooleanStrict())
        "use_proxy_optimization" -> copy(onePlusUseProxyOptimization = value.toBooleanStrict())
        "use_unicode_bypass" -> copy(onePlusUseUnicodeBypass = value.toBooleanStrict())
        "zram_full_algo" -> copy(zramFullAlgo = value.toBooleanStrict())
        else -> error("Unknown overlay binding")
    }
}

internal fun KernelBuildConfig.supportsBinding(key: String?) = when (key) {
    "use_bbg" -> buildTarget == BUILD_TARGET_ONEPLUS || KernelSupport.bbgSupported(androidVersion, kernelVersion)
    "supp_op" -> KernelSupport.suppOpSupported(androidVersion, kernelVersion)
    "use_lz4kd" -> KernelSupport.onePlusLz4kdSupported(kernelVersion)
    "use_proxy_optimization" -> !onePlusCpu.startsWith("mt")
    else -> true
}

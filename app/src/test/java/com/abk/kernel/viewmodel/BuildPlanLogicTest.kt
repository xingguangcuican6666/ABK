package com.abk.kernel.viewmodel

import com.abk.kernel.data.model.CustomKernelOption
import com.abk.kernel.data.model.CustomKernelOptionMode
import com.abk.kernel.data.model.BUILD_TARGET_GKI
import com.abk.kernel.data.model.BUILD_TARGET_CUSTOM_SOURCE
import com.abk.kernel.data.model.BUILD_TARGET_ONEPLUS
import com.abk.kernel.data.model.KSU_BRANCH_CUSTOM
import com.abk.kernel.data.model.KSU_BRANCH_STABLE
import com.abk.kernel.data.model.KSU_VARIANT_NONE
import com.abk.kernel.data.model.KSU_VARIANT_OFFICIAL
import com.abk.kernel.data.model.KSU_VARIANT_BAKASU
import com.abk.kernel.data.model.KSU_VARIANT_SUKISU
import com.abk.kernel.data.model.KSU_VARIANT_NYASU
import com.abk.kernel.data.model.SOURCE_ACCESS_GITHUB_PRIVATE
import com.abk.kernel.data.model.KernelBuildConfig
import com.abk.kernel.data.model.KernelSupport
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class BuildPlanLogicTest {

    @Test
    fun decodingLegacyBuildPlansNeverRestoresRootImplementations() {
        listOf(KSU_VARIANT_OFFICIAL, KSU_VARIANT_SUKISU, KSU_VARIANT_BAKASU).forEach { legacyVariant ->
            val payload = encodeBuildPlanPayload(
                KernelBuildConfig(kernelsuVariant = legacyVariant),
                "legacy $legacyVariant",
                BuildPlanShareScope.FULL
            )

            val decoded = decodeBuildPlanPayload(payload, KernelBuildConfig())

            assertEquals(KSU_VARIANT_NONE, decoded.config.kernelsuVariant)
            assertEquals(KSU_BRANCH_STABLE, decoded.config.kernelsuBranch)
            assertEquals(false, decoded.config.useKpm)
            assertEquals(true, decoded.config.cancelSusfs)
        }
    }

    @Test
    fun fullBuildPlanPayloadRoundTripsConfigAndModules() {
        val config = KernelSupport.normalize(
            KernelBuildConfig(
                androidVersion = "android14",
                kernelVersion = "6.1",
                subLevel = "162",
                osPatchLevel = "2026-03",
                kernelsuVariant = KSU_VARIANT_NYASU,
                kernelsuBranch = KSU_BRANCH_CUSTOM,
                customRef = "feature:5",
                version = "test-build",
                buildTime = "Sun Dec 01 08:10:00 UTC 2024",
                useZram = true,
                useBbg = true,
                useDdk = true,
                useNtsync = true,
                useNetworking = true,
                useKpm = true,
                useRekernel = true,
                cancelSusfs = true,
                suppOp = true,
                zramFullAlgo = true,
                zramExtraAlgos = "lz4,zstd",
                kpmPassword = "super-secret",
                virtualizationSupport = "678",
                customKernelOptions = listOf(
                    CustomKernelOption("CONFIG_TMPFS", CustomKernelOptionMode.ENABLED_Y),
                    CustomKernelOption("CONFIG_IP_SET_MAX", CustomKernelOptionMode.RAW, "65534")
                ),
                nyasuModules = listOf(
                    " https://github.com/example/module-one.git ",
                    "https://github.com/example/module-two.git"
                )
            )
        )

        val payload = encodeBuildPlanPayload(config, "My Plan", BuildPlanShareScope.FULL)
        val decoded = decodeBuildPlanPayload(payload, KernelBuildConfig())

        assertEquals("My Plan", decoded.name)
        assertEquals(BuildPlanShareScope.FULL, decoded.scope)
        assertEquals(config.androidVersion, decoded.config.androidVersion)
        assertEquals(config.kernelVersion, decoded.config.kernelVersion)
        assertEquals(config.subLevel, decoded.config.subLevel)
        assertEquals(config.osPatchLevel, decoded.config.osPatchLevel)
        assertEquals(config.kernelsuVariant, decoded.config.kernelsuVariant)
        assertEquals(config.kernelsuBranch, decoded.config.kernelsuBranch)
        assertEquals(config.customRef, decoded.config.customRef)
        assertEquals(config.version, decoded.config.version)
        assertEquals(config.buildTime, decoded.config.buildTime)
        assertEquals(config.zramExtraAlgos, decoded.config.zramExtraAlgos)
        assertEquals(config.kpmPassword, decoded.config.kpmPassword)
        assertEquals(config.virtualizationSupport, decoded.config.virtualizationSupport)
        assertEquals(config.customKernelOptions, decoded.config.customKernelOptions)
        assertEquals(
            listOf(
                "https://github.com/example/module-one.git",
                "https://github.com/example/module-two.git"
            ),
            decoded.config.nyasuModules
        )
    }

    @Test
    fun legacyModuleSlotIsConsumedAndDiscarded() {
        val currentPayload = encodeBuildPlanPayload(
            KernelBuildConfig(),
            "legacy module plan",
            BuildPlanShareScope.FULL
        )
        // Version 9 adds a NyaSU repository count after the legacy module slot. With an empty
        // NyaSU list both trailing values are single zero bytes, so remove that new field and
        // replace the old slot with a version 8 module record.
        val legacyPayload = ByteArrayOutputStream().apply {
            write(currentPayload.copyOfRange(0, currentPayload.size - 2).also { it[0] = 8 })
            writeVarInt(1)
            writeString("https://github.com/example/legacy-module.git")
            write(1) // legacy injection stage
            repeat(8) { writeString("legacy metadata") }
        }.toByteArray()

        val decoded = decodeBuildPlanPayload(legacyPayload, KernelBuildConfig())

        assertEquals(emptyList<String>(), decoded.config.nyasuModules)
    }

    @Test
    fun featuresOnlyPayloadKeepsBaseVersionLine() {
        val baseConfig = KernelSupport.normalize(
            KernelBuildConfig(
                androidVersion = "android12",
                kernelVersion = "5.10",
                subLevel = "66",
                osPatchLevel = "2022-01"
            )
        )
        val sharedFeatures = KernelSupport.normalize(
            KernelBuildConfig(
                androidVersion = "android16",
                kernelVersion = "6.12",
                subLevel = "69",
                osPatchLevel = "2026-03",
                useZram = true,
                useNetworking = true,
                virtualizationSupport = "678",
                customKernelOptions = listOf(
                    CustomKernelOption("CONFIG_TMPFS", CustomKernelOptionMode.ENABLED_Y)
                )
            )
        )

        val payload = encodeBuildPlanPayload(sharedFeatures, "features", BuildPlanShareScope.FEATURES_ONLY)
        val decoded = decodeBuildPlanPayload(payload, baseConfig)

        assertEquals(BuildPlanShareScope.FEATURES_ONLY, decoded.scope)
        assertEquals(baseConfig.androidVersion, decoded.config.androidVersion)
        assertEquals(baseConfig.kernelVersion, decoded.config.kernelVersion)
        assertEquals(baseConfig.subLevel, decoded.config.subLevel)
        assertEquals(baseConfig.osPatchLevel, decoded.config.osPatchLevel)
        assertEquals(sharedFeatures.useZram, decoded.config.useZram)
        assertEquals(sharedFeatures.useNetworking, decoded.config.useNetworking)
        assertEquals(sharedFeatures.customKernelOptions, decoded.config.customKernelOptions)
    }

    @Test
    fun customSourceFullPlanRoundTripsWithoutCredentials() {
        val config = KernelSupport.normalize(
            KernelBuildConfig(
                buildTarget = BUILD_TARGET_CUSTOM_SOURCE,
                sourceUrl = "https://github.com/example/private-kernel.git",
                sourceRef = "lineage-23.2",
                sourceAccessMode = SOURCE_ACCESS_GITHUB_PRIVATE,
                sourceDefconfigs = listOf(
                    "gki_defconfig",
                    "vendor/pineapple_GKI.config",
                    "vendor/peridot_GKI.config"
                ),
                sourceDeviceLabel = "POCO F6 / peridot",
                osPatchLevel = "2025-09",
                kernelsuVariant = KSU_VARIANT_NONE,
            )
        )

        val payload = encodeBuildPlanPayload(config, "private source", BuildPlanShareScope.FULL)
        val decoded = decodeBuildPlanPayload(payload, KernelBuildConfig())

        assertEquals(BUILD_TARGET_CUSTOM_SOURCE, decoded.config.buildTarget)
        assertEquals(config.sourceUrl, decoded.config.sourceUrl)
        assertEquals(config.sourceRef, decoded.config.sourceRef)
        assertEquals(config.sourceAccessMode, decoded.config.sourceAccessMode)
        assertEquals(config.sourceDefconfigs, decoded.config.sourceDefconfigs)
        assertEquals(config.sourceDeviceLabel, decoded.config.sourceDeviceLabel)
        assertEquals(config.osPatchLevel, decoded.config.osPatchLevel)
    }

    @Test
    fun customSourceWorkflowInputMapMatchesTwentyFiveInputContract() {
        val inputs = KernelBuildConfig(
            buildTarget = BUILD_TARGET_CUSTOM_SOURCE,
            sourceUrl = "https://github.com/LineageOS/android_kernel_xiaomi_sm8635.git",
            sourceRef = "lineage-23.2",
            sourceAccessMode = SOURCE_ACCESS_GITHUB_PRIVATE,
            sourceDefconfigs = listOf("gki_defconfig", "vendor/peridot_GKI.config"),
            sourceDeviceLabel = "POCO F6 / peridot",
            osPatchLevel = "2025-09",
            kernelsuVariant = KSU_VARIANT_NONE,
        ).toInputMap()

        assertEquals(25, inputs.size)
        assertEquals("true", inputs["source_private"])
        assertEquals("gki_defconfig\nvendor/peridot_GKI.config", inputs["defconfigs"])
        assertEquals("None", inputs["kernelsu_variant"])
        assertEquals(false, inputs.keys.any { it.contains("token", ignoreCase = true) || it.contains("credential", ignoreCase = true) })
        // os_patch_level 与 kernel_version_override 合并进 version_overrides（JSON），规避 dispatch 25 输入上限
        assertEquals(false, inputs.containsKey("os_patch_level"))
        assertEquals(false, inputs.containsKey("kernel_version_override"))
        val overrides = com.google.gson.Gson().fromJson(inputs["version_overrides"], Map::class.java)
        assertEquals("2025-09", overrides["os_patch_level"])
        assertEquals("", overrides["kernel_version_override"])
    }

    @Test
    fun workflowInputMapSerializesBooleansAndNyaSuModules() {
        val inputs = KernelBuildConfig(
            androidVersion = "android14",
            kernelVersion = "6.1",
            subLevel = "162",
            osPatchLevel = "2026-03",
            useZram = true,
            useDdk = true,
            kernelsuVariant = KSU_VARIANT_NYASU,
            kernelsuBranch = KSU_BRANCH_CUSTOM,
            customRef = "  main:5  ",
            nyasuModules = listOf(" https://github.com/example/a.git ", "https://github.com/example/b.git")
        ).toInputMap()

        assertEquals("android14", inputs["android_version"])
        assertEquals("6.1", inputs["kernel_version"])
        assertEquals("162", inputs["sub_level"])
        assertEquals("true", inputs["use_zram"])
        assertEquals("false", inputs["use_ddk"])
        assertEquals(KSU_VARIANT_NYASU, inputs["kernelsu_variant"])
        assertEquals(KSU_BRANCH_STABLE, inputs["kernelsu_branch"])
        assertEquals("", inputs["custom_ref"])
        assertEquals("", inputs["custom_kernel_options"])
        assertEquals("https://github.com/example/a.git\nhttps://github.com/example/b.git", inputs["nyasu_modules"])
        assertEquals(false, inputs.containsKey("custom_external_modules"))
    }

    @Test
    fun workflowInputMapDoesNotExposeLegacyModuleInput() {
        val inputs = KernelBuildConfig(
            kernelsuVariant = KSU_VARIANT_NONE,
            nyasuModules = listOf("https://github.com/example/linux-patches.git")
        ).toInputMap()

        assertEquals("https://github.com/example/linux-patches.git", inputs["nyasu_modules"])
        assertEquals(false, inputs.containsKey("custom_external_modules"))
        assertEquals(false, inputs.containsKey("setup_sh"))
    }

    private fun ByteArrayOutputStream.writeVarInt(value: Int) {
        var remaining = value
        do {
            var byteValue = remaining and 0x7f
            remaining = remaining ushr 7
            if (remaining != 0) byteValue = byteValue or 0x80
            write(byteValue)
        } while (remaining != 0)
    }

    private fun ByteArrayOutputStream.writeString(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeVarInt(bytes.size)
        write(bytes)
    }

    @Test
    fun workflowInputMapSerializesCustomKernelOptionsWithoutIgnoreEntries() {
        val inputs = KernelBuildConfig(
            customKernelOptions = listOf(
                CustomKernelOption("CONFIG_TMPFS", CustomKernelOptionMode.ENABLED_Y),
                CustomKernelOption("CONFIG_NETFILTER", CustomKernelOptionMode.ENABLED_M),
                CustomKernelOption("CONFIG_UNUSED", CustomKernelOptionMode.IGNORE),
                CustomKernelOption("CONFIG_IP_SET_MAX", CustomKernelOptionMode.RAW, "65534"),
                CustomKernelOption("CONFIG_FOO", CustomKernelOptionMode.DISABLED)
            )
        ).toInputMap()

        assertEquals(
            "CONFIG_TMPFS=y\nCONFIG_NETFILTER=m\nCONFIG_IP_SET_MAX=65534\n# CONFIG_FOO is not set",
            inputs["custom_kernel_options"]
        )
    }

    @Test
    fun workflowInputMapKeepsNoneVariantAsNone() {
        val inputs = KernelBuildConfig(
            kernelsuVariant = KSU_VARIANT_NONE,
            kernelsuBranch = KSU_BRANCH_CUSTOM,
            customRef = "ignored"
        ).toInputMap()

        assertEquals(KSU_VARIANT_NONE, inputs["kernelsu_variant"])
        assertEquals(KSU_BRANCH_STABLE, inputs["kernelsu_branch"])
        assertEquals("", inputs["custom_ref"])
    }

    @Test
    fun onePlusWorkflowInputMapUsesOnePlusWorkflowFields() {
        val inputs = KernelBuildConfig(
            buildTarget = BUILD_TARGET_ONEPLUS,
            androidVersion = "android14",
            kernelVersion = "6.1",
            kernelsuVariant = KSU_VARIANT_SUKISU,
            cancelSusfs = false,
            useKpm = true,
            useBbg = true,
            onePlusCpu = "sm8650",
            onePlusDeviceManifest = "oneplus_12_b",
            onePlusUseLz4kd = true,
            onePlusUseBbr = true,
            onePlusUseProxyOptimization = true,
            onePlusUseUnicodeBypass = true
        ).toInputMap()

        assertEquals("sm8650", inputs["cpu"])
        assertEquals("oneplus_12_b", inputs["device_manifest"])
        assertEquals("android14", inputs["android_version"])
        assertEquals("6.1", inputs["kernel_version"])
        assertEquals(KSU_VARIANT_NONE, inputs["ksu_variant"])
        assertEquals("false", inputs["enable_susfs"])
        assertEquals("false", inputs["use_kpm"])
        assertEquals("true", inputs["use_lz4kd"])
        assertEquals("true", inputs["use_bbr"])
        assertEquals("true", inputs["use_proxy_optimization"])
        assertEquals("true", inputs["use_unicode_bypass"])
    }

    @Test
    fun onePlusBuildPlanPayloadRoundTripsTargetAndDeviceFields() {
        val config = KernelSupport.normalize(
            KernelBuildConfig(
                buildTarget = BUILD_TARGET_ONEPLUS,
                androidVersion = "android15",
                kernelVersion = "6.6",
                kernelsuVariant = KSU_VARIANT_SUKISU,
                onePlusCpu = "sm8750",
                onePlusDeviceManifest = "oneplus_13_b",
                onePlusUseLz4kd = true,
                onePlusUseBbr = true,
                onePlusUseProxyOptimization = true,
                onePlusUseUnicodeBypass = true
            )
        )

        val payload = encodeBuildPlanPayload(config, "OnePlus", BuildPlanShareScope.FULL)
        val decoded = decodeBuildPlanPayload(payload, KernelBuildConfig())

        assertEquals(BUILD_TARGET_ONEPLUS, decoded.config.buildTarget)
        assertEquals("sm8750", decoded.config.onePlusCpu)
        assertEquals("oneplus_13_b", decoded.config.onePlusDeviceManifest)
        assertEquals(config.onePlusUseLz4kd, decoded.config.onePlusUseLz4kd)
        assertEquals(config.onePlusUseBbr, decoded.config.onePlusUseBbr)
        assertEquals(config.onePlusUseProxyOptimization, decoded.config.onePlusUseProxyOptimization)
        assertEquals(config.onePlusUseUnicodeBypass, decoded.config.onePlusUseUnicodeBypass)
    }

    @Test
    fun onePlusFeaturesOnlyPayloadKeepsBaseBuildTarget() {
        val baseConfig = KernelSupport.normalize(
            KernelBuildConfig(
                buildTarget = BUILD_TARGET_GKI,
                kernelsuVariant = KSU_VARIANT_BAKASU
            )
        )
        val sharedFeatures = KernelSupport.normalize(
            KernelBuildConfig(
                buildTarget = BUILD_TARGET_ONEPLUS,
                kernelsuVariant = KSU_VARIANT_SUKISU,
                onePlusUseLz4kd = true,
                onePlusUseBbr = true
            )
        )

        val payload = encodeBuildPlanPayload(sharedFeatures, "features", BuildPlanShareScope.FEATURES_ONLY)
        val decoded = decodeBuildPlanPayload(payload, baseConfig)

        assertEquals(BUILD_TARGET_GKI, decoded.config.buildTarget)
        assertEquals(baseConfig.onePlusDeviceManifest, decoded.config.onePlusDeviceManifest)
        assertEquals(false, decoded.config.onePlusUseLz4kd)
        assertEquals(false, decoded.config.onePlusUseBbr)
    }

    @Test
    fun parseCustomKernelOptionsTextSupportsCommonKconfigFormats() {
        val result = parseCustomKernelOptionsText(
            """
            CONFIG_TMPFS=y
            CONFIG_NETFILTER=m
            # CONFIG_FOO is not set
            CONFIG_IP_SET_MAX=65534
            CONFIG_LOCALVERSION=\"-abk\"
            CONFIG_KEEP
            CONFIG_TMPFS=m
            # comment only

            """.trimIndent()
        )

        assertEquals(6, result.importedCount)
        assertEquals(1, result.duplicateCount)
        assertEquals(2, result.skippedCount)
        assertEquals(CustomKernelOptionMode.ENABLED_M, result.options.first { it.symbol == "CONFIG_TMPFS" }.mode)
        assertEquals(CustomKernelOptionMode.ENABLED_M, result.options.first { it.symbol == "CONFIG_NETFILTER" }.mode)
        assertEquals(CustomKernelOptionMode.DISABLED, result.options.first { it.symbol == "CONFIG_FOO" }.mode)
        assertEquals("65534", result.options.first { it.symbol == "CONFIG_IP_SET_MAX" }.rawValue)
        assertEquals("\"-abk\"", result.options.first { it.symbol == "CONFIG_LOCALVERSION" }.rawValue)
        assertEquals(CustomKernelOptionMode.IGNORE, result.options.first { it.symbol == "CONFIG_KEEP" }.mode)
    }

    @Test
    fun summarizeCustomKernelOptionsCountsRawAsEnabled() {
        val summary = summarizeCustomKernelOptions(
            listOf(
                CustomKernelOption("CONFIG_TMPFS", CustomKernelOptionMode.ENABLED_Y),
                CustomKernelOption("CONFIG_NETFILTER", CustomKernelOptionMode.ENABLED_M),
                CustomKernelOption("CONFIG_IP_SET_MAX", CustomKernelOptionMode.RAW, "65534"),
                CustomKernelOption("CONFIG_FOO", CustomKernelOptionMode.DISABLED),
                CustomKernelOption("CONFIG_KEEP", CustomKernelOptionMode.IGNORE)
            )
        )

        assertEquals(5, summary.total)
        assertEquals(3, summary.enabled)
        assertEquals(1, summary.disabled)
        assertEquals(1, summary.ignored)
    }

    @Test
    fun mergeCustomKernelOptionsLetsLaterEntriesOverrideEarlierOnes() {
        val merged = mergeCustomKernelOptions(
            options = listOf(
                CustomKernelOption("CONFIG_TMPFS", CustomKernelOptionMode.ENABLED_Y),
                CustomKernelOption("CONFIG_NETFILTER", CustomKernelOptionMode.ENABLED_M)
            ),
            updates = listOf(
                CustomKernelOption("config_tmpfs", CustomKernelOptionMode.DISABLED),
                CustomKernelOption("CONFIG_IP_SET_MAX", CustomKernelOptionMode.RAW, "65534")
            )
        )

        assertEquals(
            listOf(
                CustomKernelOption("CONFIG_NETFILTER", CustomKernelOptionMode.ENABLED_M),
                CustomKernelOption("CONFIG_TMPFS", CustomKernelOptionMode.DISABLED),
                CustomKernelOption("CONFIG_IP_SET_MAX", CustomKernelOptionMode.RAW, "65534")
            ),
            merged
        )
    }

    @Test
    fun removeCustomKernelOptionsAtIndicesOnlyDropsSelectedRows() {
        val remaining = removeCustomKernelOptionsAtIndices(
            options = listOf(
                CustomKernelOption("CONFIG_TMPFS", CustomKernelOptionMode.ENABLED_Y),
                CustomKernelOption("CONFIG_TMPFS", CustomKernelOptionMode.DISABLED),
                CustomKernelOption("CONFIG_IP_SET_MAX", CustomKernelOptionMode.RAW, "65534")
            ),
            indices = listOf(1)
        )

        assertEquals(
            listOf(
                CustomKernelOption("CONFIG_TMPFS", CustomKernelOptionMode.ENABLED_Y),
                CustomKernelOption("CONFIG_IP_SET_MAX", CustomKernelOptionMode.RAW, "65534")
            ),
            remaining
        )
    }
}

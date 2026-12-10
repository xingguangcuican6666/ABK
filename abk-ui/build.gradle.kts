import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.xingguangcuican6666.abk.ui"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_11) } }

dependencies {
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.ui)
    api(libs.androidx.compose.foundation)
    api(libs.androidx.material3)
    implementation(libs.material.color.utilities)
    api(libs.composables.ui)
    api(libs.composables.unstyled)
    api(libs.composables.unstyled.stack)
    api(libs.composables.unstyled.theming)
    api(libs.composables.interaction.capabilities)
    api(libs.composables.ripple.indication)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric.ui)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.test.manifest)
}

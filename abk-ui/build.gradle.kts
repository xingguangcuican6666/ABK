plugins {
    id("com.android.library")
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "dev.abk.ui"
    compileSdk = 37
    defaultConfig { minSdk = 26 }
    buildFeatures { compose = true }
}
dependencies {
    api(platform(libs.androidx.compose.bom))
    api("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
}

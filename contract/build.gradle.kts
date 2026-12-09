plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "frb.axeron.network.contract"
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
}

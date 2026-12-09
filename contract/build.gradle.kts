plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "frb.axtra.network.contract"
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}

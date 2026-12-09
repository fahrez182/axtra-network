plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "frb.axtra.network.contract"

    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}

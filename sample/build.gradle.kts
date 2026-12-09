plugins {
    alias(libs.plugins.android.application)
}

// The smallest network source plugin: fixed songs, no service behind it. A starting point for
// plugin makers, and what the app's tests drive (including the ways a plugin can misbehave).
android {
    namespace = "frb.axeron.network.sample"
    defaultConfig {
        applicationId = "frb.axeron.network.sample"
    }
}

dependencies {
    implementation(project(":network:contract"))
    implementation(libs.kotlinx.coroutines.android)
}

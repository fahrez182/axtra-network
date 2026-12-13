plugins {
    alias(libs.plugins.android.application)
}

// The smallest network source plugin: fixed songs, no service behind it. A starting point for
// plugin makers, and what the app's tests drive (including the ways a plugin can misbehave).
android {
    namespace = "frb.axtra.network.sample"
    defaultConfig {
        applicationId = "frb.axtra.network.sample"
    }
    buildFeatures {
        buildConfig = true
    }
    // Two plugins from one source, so two can be seen working together: `whole` plays whole
    // songs, `clip` only samples of the same ones (and one it alone has), as a service of
    // previews does. Each is its own APK beside the other.
    flavorDimensions += "audio"
    productFlavors {
        create("whole") {
            dimension = "audio"
            buildConfigField("boolean", "CLIP", "false")
            manifestPlaceholders += mapOf("sourceId" to "sample", "scheme" to "sample", "audio" to "full", "label" to "Sample source")
        }
        create("clip") {
            dimension = "audio"
            applicationIdSuffix = ".clip"
            buildConfigField("boolean", "CLIP", "true")
            manifestPlaceholders += mapOf("sourceId" to "clip", "scheme" to "clip", "audio" to "preview", "label" to "Sample clips")
        }
    }
    buildTypes {
        release {
            // Shrunk as a plugin should be: the SDK's consumer rules keep what the app calls.
            optimization {
                enable = true
            }
        }
    }
}

dependencies {
    // Its sibling: `:contract` here, `:network:contract` inside Axtra MP.
    implementation(project(path.substringBeforeLast(':') + ":contract"))
    implementation(libs.kotlinx.coroutines.android)
}

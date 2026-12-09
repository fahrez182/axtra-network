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

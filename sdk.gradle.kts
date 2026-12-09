import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.CommonExtension
import com.android.build.api.dsl.LibraryExtension

// What Axtra's root build sets for these modules when they are built inside it.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
}

fun CommonExtension.sdkDefaults() {
    compileSdk { version = release(37) }
    compileOptions.sourceCompatibility = JavaVersion.VERSION_11
    compileOptions.targetCompatibility = JavaVersion.VERSION_11
}

subprojects {
    pluginManager.withPlugin("com.android.library") {
        extensions.configure<LibraryExtension> {
            sdkDefaults()
            defaultConfig.minSdk = 28
        }
    }
    pluginManager.withPlugin("com.android.application") {
        extensions.configure<ApplicationExtension> {
            sdkDefaults()
            defaultConfig {
                minSdk = 28
                targetSdk = 37
                versionCode = 1
                versionName = "1.0"
            }
        }
    }
}

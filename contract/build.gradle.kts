plugins {
    alias(libs.plugins.android.library)
    `maven-publish`
}

android {
    namespace = "frb.axtra.network.contract"

    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
        // Left alone, AGP asks every plugin to compile against this SDK's own compileSdk. The API
        // needs only 28; 30 is for the manifest's <queries>, which older compileSdks cannot merge.
        aarMetadata { minCompileSdk = 30 }
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

dependencies {
    // Part of the API (StateFlow, suspend calls): a plugin compiles against it too.
    api(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}

// What JitPack builds from a tag: com.github.fahrez182:axtra-network:<tag>.
publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "com.github.fahrez182"
            artifactId = "axtra-network"
            version = providers.environmentVariable("VERSION").orElse("dev").get()
            afterEvaluate { from(components["release"]) }
        }
    }
}

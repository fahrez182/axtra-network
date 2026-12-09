plugins {
    alias(libs.plugins.android.library)
    `maven-publish`
}

android {
    namespace = "frb.axtra.network.contract"

    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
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

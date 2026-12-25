import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "app.lekker.android"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        // Fixed for good once the app is on Google Play, so settle it before the first release there.
        applicationId = "io.github.joeshuff.lekker"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // Set by .github/workflows/release.yml. Android only installs an update whose code is higher.
        versionCode = System.getenv("LEKKER_VERSION_CODE")?.toInt() ?: 1
        versionName = System.getenv("LEKKER_VERSION") ?: "dev"
    }

    // The key is in GitHub's secrets, so only the release workflow can make a signed release build.
    val keystore = System.getenv("LEKKER_KEYSTORE_FILE")
    if (keystore != null) {
        signingConfigs.create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("LEKKER_KEYSTORE_PASSWORD")
            keyAlias = "lekker"
            keyPassword = System.getenv("LEKKER_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release { signingConfig = signingConfigs.findByName("release") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
}

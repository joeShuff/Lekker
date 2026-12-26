import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose)
}

/** Puts shared/units.json in the app as a Kotlin constant, so it can be read straight away on every platform. */
abstract class GenerateUnits : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val json: RegularFileProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun generate() {
        val text = json.get().asFile.readText()
        output.file("UnitsJson.kt").get().asFile
            .writeText("package app.lekker.client.units.domain\n\ninternal const val UNITS_JSON = \"\"\"$text\"\"\"\n")
    }
}

val generateUnits = tasks.register<GenerateUnits>("generateUnits") {
    json = layout.projectDirectory.file("../../shared/units.json")
    output = layout.buildDirectory.dir("generated/units")
}

kotlin {
    android {
        namespace = "app.lekker.client"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_17 }
        // Compose resources (fonts, icons) travel as Android assets.
        androidResources { enable = true }
    }

    // Lets view models keep what's typed when the phone puts the app away.
    compilerOptions { optIn.add("androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi") }

    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "LekkerShared"
            isStatic = true
        }
    }

    // A desktop window for trying screens quickly, and where the tests run. Not released.
    jvm {
        compilerOptions { jvmTarget = JvmTarget.JVM_17 }
    }

    sourceSets {
        commonMain {
            // The API's request and response classes, compiled into the backend too.
            kotlin.srcDir("../../shared/models")
            kotlin.srcDir(generateUnits)
            dependencies {
                implementation(libs.compose.foundation)
                implementation(libs.compose.material3)
                implementation(libs.compose.resources)
                implementation(libs.navigation.compose)
                implementation(libs.navigationevent.compose)
                implementation(libs.lifecycle.runtime.compose)
                implementation(libs.lifecycle.viewmodel.compose)
                api(libs.koin.compose.viewmodel)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.json)
                implementation(libs.datetime)
                implementation(libs.coil.compose)
                implementation(libs.filekit)
                implementation(libs.coil.network.ktor3)
                api(libs.settings)
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.compose.ui.test)
            implementation(libs.coroutines.test)
            implementation(libs.ktor.client.mock)
            implementation(libs.settings.test)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.coroutines.swing)
        }
        jvmTest.dependencies {
            implementation(libs.koin.test)
        }
    }
}

compose.resources {
    packageOfResClass = "app.lekker.client.resources"
}

compose.desktop {
    application.mainClass = "app.lekker.client.MainKt"
}

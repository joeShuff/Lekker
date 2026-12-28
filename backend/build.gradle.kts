plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0"
    id("io.ktor.plugin") version "3.6.3"
}

group = "app.lekker"
version = "0.1.0"

application {
    mainClass.set("app.lekker.ApplicationKt")
}

repositories {
    mavenCentral()
}

val ktorVersion = "3.6.3"
val exposedVersion = "1.6.2"
val flywayVersion = "13.15.0"

dependencies {
    implementation("io.ktor:ktor-server-core:$ktorVersion")
    implementation("io.ktor:ktor-server-netty:$ktorVersion")
    implementation("io.ktor:ktor-server-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages:$ktorVersion")
    implementation("io.ktor:ktor-server-call-logging:$ktorVersion")
    implementation("io.ktor:ktor-server-sse:$ktorVersion")
    implementation("io.ktor:ktor-server-compression:$ktorVersion")
    implementation("io.ktor:ktor-server-body-limit:$ktorVersion")

    implementation("org.jetbrains.exposed:exposed-core:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-jdbc:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-java-time:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-json:$exposedVersion")
    implementation("org.postgresql:postgresql:42.7.15")
    implementation("com.zaxxer:HikariCP:7.1.0")
    implementation("org.flywaydb:flyway-core:$flywayVersion")
    implementation("org.flywaydb:flyway-database-postgresql:$flywayVersion")

    implementation("at.favre.lib:bcrypt:0.10.2")
    implementation("org.jsoup:jsoup:1.24.1")
    implementation("io.github.openhtmltopdf:openhtmltopdf-pdfbox:1.4.0")
    implementation("com.google.zxing:core:3.6.0")
    // Lets ImageIO read WebP photos.
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.15.3")
    implementation("io.github.classgraph:classgraph:4.8.201")
    implementation("ch.qos.logback:logback-classic:1.6.10")

    testImplementation(kotlin("test"))
    testImplementation("io.ktor:ktor-server-test-host:$ktorVersion")
    testImplementation("io.ktor:ktor-client-content-negotiation:$ktorVersion")
}

kotlin {
    jvmToolchain(21)
}

// Unit definitions are shared with the frontend, and request and response classes with the Kotlin app.
sourceSets {
    main {
        kotlin.srcDir("../shared/models")
        resources.srcDir("../shared")
        resources.exclude("models/**")
    }
}

tasks.test {
    useJUnitPlatform()
    // Tests share one database, so run test classes one at a time.
    maxParallelForks = 1
}

ktor {
    fatJar {
        archiveFileName.set("lekker.jar")
    }
}

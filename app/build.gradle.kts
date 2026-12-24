plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "pe.johan.astra"
    compileSdk = 35
    defaultConfig {
        applicationId = "pe.johan.astra"
        minSdk = 29
        targetSdk = 35
        versionCode = 11
        versionName = "0.11"
    }
    // CI keeps one key between builds so new APKs install over old ones.
    System.getenv("ASTRA_KEYSTORE")?.let { path ->
        signingConfigs.getByName("debug") { storeFile = file(path) }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

// The template for site APKs travels inside Astra as an asset.
val shellAssets = layout.buildDirectory.dir("generated/shellAssets")
val copyShell = tasks.register<Copy>("copyShell") {
    dependsOn(":shell:assembleRelease")
    from(project(":shell").layout.buildDirectory.dir("outputs/apk/release")) {
        include("*.apk")
        rename(".*", "shell.apk")
    }
    into(shellAssets)
}
android.sourceSets["main"].assets.srcDir(shellAssets)
tasks.configureEach {
    if ((name.startsWith("merge") && name.endsWith("Assets")) || name.contains("lint", ignoreCase = true) ||
        name.endsWith("UnitTest")) dependsOn(copyShell)
}

dependencies {
    implementation("com.android.tools.build:apksig:8.7.3")
    implementation("androidx.webkit:webkit:1.12.1")
    testImplementation("junit:junit:4.13.2")
}

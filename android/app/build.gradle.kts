plugins {
    id("com.android.application") version "8.12.0"
    id("org.jetbrains.kotlin.android") version "2.2.10"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

android {
    namespace = "com.rillboard.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.rillboard.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.2.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.2")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// Package the same offline calculator and MIT notice as the desktop build.
val bundleCalculator by tasks.registering(Sync::class) {
    from("../../vendor/nerdamer")
    from("../..") { include("geometry.js","shapes.js","india-boundary.js","LICENSE") }
    from("../../windows") { include("THIRD-PARTY-NOTICES.txt") }
    into(layout.buildDirectory.dir("generated/calculator"))
}
android.sourceSets["main"].assets.srcDir(bundleCalculator)
tasks.named("preBuild").configure { dependsOn(bundleCalculator) }

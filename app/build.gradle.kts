import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.koel.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.koel.app"
        minSdk = 31 // AudioRecord.Builder.setContext + AttributionSource
        targetSdk = 36
        versionCode = 10
        versionName = "0.7.2"
    }

    // Release key: release.jks + keystore.properties in the project root (both git-ignored;
    // backup in Drive: Projects/Koel Signing Keys/). Without them, builds use the debug key.
    val signingProps = Properties().apply {
        val file = rootProject.file("keystore.properties")
        if (file.exists()) file.inputStream().use { load(it) }
    }
    val releaseSigning = if (signingProps.isNotEmpty()) {
        signingConfigs.create("release") {
            storeFile = rootProject.file(signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    } else {
        signingConfigs.getByName("debug")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = releaseSigning
        }
        // Same key as release, so a debug build installs over the released app on a phone.
        debug {
            signingConfig = releaseSigning
        }
    }

    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    // Pinned above the BOM's 1.4.0: 1.5.0 has Material 3 Expressive (shapes, floating
    // toolbar, motion) and needs only Compose 1.12, which this BOM has.
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.graphics:graphics-shapes:1.0.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // The glass of the bottom bar (blur, and the bend at its rim). Apache 2.0. 2.0.1 is built
    // on Compose 1.12, like this BOM; 2.0.2 would pull all of Compose up to 1.13.
    implementation("io.github.kyant0:backdrop:2.0.1")

    // Playback: ExoPlayer, and a media session so calls keep playing with the screen off,
    // with controls in the notification, on the lock screen and on headphones.
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")

    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    testImplementation("junit:junit:4.13.2")
}

import java.util.Base64
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.example.privatevault"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "com.dhika.app"
        minSdk = 26; targetSdk = 35; versionCode = 22; versionName = "1.5.0"
    }
    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("ANDROID_KEYSTORE_PATH") ?: "missing-release-key.jks")
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: ""
            keyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: ""
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: ""
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}
dependencies {
    implementation("com.google.android.play:app-update:2.1.0")
    constraints {
        implementation("com.google.guava:guava:33.8.0-android") {
            because("Fixes GHSA-xxph-c9ww-hj94 in the Guava dependency pulled in by Media3")
        }
    }
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.biometric:biometric:1.4.0")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
}

// Keep the reference WebP lossless across text-only source uploads.
val launcherResources = layout.buildDirectory.dir("generated/dhikaRes")
val prepareLauncher = tasks.register("prepareLauncher") {
    val artwork = file("launcher.b64")
    inputs.file(artwork)
    outputs.dir(launcherResources)
    doLast {
        launcherResources.get().file("drawable-xxxhdpi/dhika_holiday.webp").asFile.apply {
            parentFile.mkdirs()
            writeBytes(Base64.getMimeDecoder().decode(artwork.readText()))
        }
    }
}
android.sourceSets.getByName("main").res.srcDir(launcherResources)
tasks.named("preBuild") { dependsOn(prepareLauncher) }

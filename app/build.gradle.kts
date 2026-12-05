import de.undercouch.gradle.tasks.download.Download

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("de.undercouch.download")
}

android {
    namespace = "com.example.emotiguard"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.facedynamics.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    // Stable debug key committed to the repo, so every CI build is signed with the
    // same certificate and new APKs install over the previous one (no uninstall).
    // Debug-only: use a real keystore / Play App Signing for a store release.
    // Release (upload) key is provided via environment variables in CI (from GitHub
    // secrets) and never committed. When they're absent, release builds are left
    // unsigned so local/CI debug builds keep working.
    val releaseStore = System.getenv("RELEASE_KEYSTORE_FILE")

    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseStore != null) {
            create("release") {
                storeFile = file(releaseStore)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            if (releaseStore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    // Keep the .task model uncompressed so MediaPipe can memory-map it
    androidResources { noCompress += listOf("task") }
}

// Downloads the MediaPipe Face Landmarker model (with blendshapes) into assets on first build
val downloadFaceModel by tasks.registering(Download::class) {
    src("https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task")
    dest(file("src/main/assets/face_landmarker.task"))
    overwrite(false)
}
tasks.named("preBuild") { dependsOn(downloadFaceModel) }

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")

    val camerax = "1.3.4"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    implementation("com.google.mediapipe:tasks-vision:0.10.14")

    implementation("com.android.billingclient:billing-ktx:7.1.1")
}

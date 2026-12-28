plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "tr.galeriarama"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "tr.galeriarama"
        minSdk = 30
        targetSdk = 36
        versionCode = 6
        versionName = "0.6"
        // Emülatör için: gradle -Pabi=x86_64
        ndk { abiFilters += (findProperty("abi") as String?) ?: "arm64-v8a" }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            // Ders projesi: ölçümler release derlemesinde alınır, debug anahtarıyla imzalanır.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    // Modeller sıkıştırılmaz: APK içinden doğrudan mmap edilir.
    androidResources { noCompress += listOf("onnx", "bin") }
    // ml/scripts/prepare_android_assets.py çıktısı
    sourceSets["main"].assets.directories.add("../../ml/models/android")
    testOptions.unitTests.all {
        it.systemProperty("assets", file("../../ml/models/android").absolutePath)
        it.systemProperty("parity", file("../../ml/data/parity").absolutePath)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    testImplementation("junit:junit:4.13.2")
}

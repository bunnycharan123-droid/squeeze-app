plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.charan.squeeze"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.charan.squeeze"
        minSdk = 30
        targetSdk = 35
        versionCode = 10
        versionName = "10.0"
        // jpegli native encoder (built from source at compile time).
        ndk { abiFilters += listOf("arm64-v8a") }  // other phones fall back to Android's encoder
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_static") } }
    }

    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt") }
    }

    signingConfigs {
        create("release") {
            // Fixed key so every new build installs over the previous one.
            // Before Play Store launch, move these values to GitHub Secrets.
            storeFile = file("squeeze-release.jks")
            storePassword = "R0nEazW-MGiAjGgswLnZXqwk"
            keyAlias = "squeeze"
            keyPassword = "R0nEazW-MGiAjGgswLnZXqwk"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Video: Google Media3 Transformer (hardware HEVC encoding)
    implementation("androidx.media3:media3-transformer:1.5.1")
    implementation("androidx.media3:media3-effect:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")

    // PDF: Apache PDFBox (Android port) – recompresses images inside PDFs
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("androidx.heifwriter:heifwriter:1.0.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
}

// Speech recognition module (engines arrive in G-07 and G-12).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "tr.yasliasistan.speech"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // G-12: whisper.cpp native code, arm64 only (emulators on x86 report Whisper as unavailable).
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake { arguments += listOf("-DANDROID_STL=c++_static", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON") }
        }
    }

    // G-12: NDK r27 is the installed LTS that supports 16 KB page sizes (Android 15+).
    ndkVersion = "27.1.12297006"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/whisper/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    androidResources { noCompress += "onnx" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    // 27.12.2026: the user's voice to the large recognizer (WebSocket), and its messages.
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    // sherpa-onnx 2.0.4 (Apache-2.0), classes of the official "static-link-onnxruntime" package; its arm64 library is
    // in src/main/jniLibs. Runs the Turkish model in src/main/assets/kulak.
    api(files("libs/sherpa-onnx-2.0.4.jar"))
    testImplementation(libs.junit)
    // G-07: on-device probe of the offline Turkish recognizer (no microphone, no UI).
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(testFixtures(project(":core")))
}

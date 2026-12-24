import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("com.android.application")
    id("dev.flutter.flutter-gradle-plugin")
}

// AGP 9 built-in Kotlin compiles Kotlin itself and rejects
// org.jetbrains.kotlin.android. Apply the Kotlin plugin only
// when AGP does not (AGP 8, or AGP 9 with built-in Kotlin off).
if (extensions.findByName("kotlin") == null) {
    apply(plugin = "org.jetbrains.kotlin.android")
}

android {
    namespace = "ai.thestage.qlip.tutor_support_assistant"
    compileSdk = 36
    // Pin the NDK the bundled plugins (jni / sonic / espeak-ng) build
    // against — silences the AGP "plugin requires NDK 28.2" warning.
    ndkVersion = "28.2.13676358"


    defaultConfig {
        applicationId = "com.example.tutor_support_assistant"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig =
                signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        // Extract the native libraries on install, so the NPU
        // runtime opens its modules from there and skips the
        // one-time copy into app storage.
        // AGP 9 rejects android:extractNativeLibs in the
        // manifest; this setting works on AGP 8 and 9.
        jniLibs.useLegacyPackaging = true
        // TheStageCore.aar and the espeak build both carry
        // libc++_shared.so.
        jniLibs.pickFirsts.add(
            "lib/arm64-v8a/libc++_shared.so"
        )
    }
}

// Same target under either Kotlin set-up.
tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

dependencies {
    // AARs live in the Flutter plugin (single source
    // of truth). scripts/setup.sh symlinks them there
    // once.
    val pluginLibs =
        "../../../../plugin/thestage_android_sdk/android/libs"

    implementation(files("$pluginLibs/TheStageCore.aar"))
    implementation(
        "com.microsoft.onnxruntime:onnxruntime-android:1.27.0"
    )

    // TFLite (for litert mode)
    implementation(
        "com.google.ai.edge.litertlm:litertlm-android:0.9.0"
    )

    // Transitive deps of TheStageCore
    implementation("com.google.code.gson:gson:2.11.0")
    implementation(
        "com.squareup.okhttp3:okhttp:4.12.0"
    )
    implementation(
        "org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0"
    )

    // Step 2: Play Integrity (Attestation.kt)
    implementation("com.google.android.play:integrity:1.4.0")
    implementation(
        "org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0"
    )
}

flutter {
    source = "../.."
}

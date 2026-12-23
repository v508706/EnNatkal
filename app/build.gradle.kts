plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Release signing key comes from GitHub repo secrets (never committed).
// CI decodes ENNATKAL_KEYSTORE_BASE64 to a file and passes its path + password as env vars.
// Same key every build = new APKs install over old ones without losing the diary.
val releaseKeystore: String? = System.getenv("ENNATKAL_KEYSTORE_FILE")
val releasePassword: String? = System.getenv("ENNATKAL_KEYSTORE_PASSWORD")

android {
    namespace = "com.bruce.ennatkal"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bruce.ennatkal"
        // Android 11+: needed for Keystore keys that accept fingerprint OR screen-lock PIN.
        minSdk = 30
        targetSdk = 35
        versionCode = 7
        versionName = "0.3.4"
        ndk {
            // 64-bit ARM phones only (every phone that runs Android 11 well).
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static", "-DCMAKE_BUILD_TYPE=Release")
            }
        }
    }

    signingConfigs {
        if (releaseKeystore != null && releasePassword != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = releasePassword
                keyAlias = "ennatkal"
                keyPassword = releasePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            // Without the secrets, fall back to the debug key so the build still works
            // (but that APK can't update one signed with the real key).
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    androidResources {
        // Whisper model files: keep uncompressed so the first-run copy is fast.
        noCompress += listOf("bin")
    }
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.core)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite)
    implementation(libs.androidx.biometric)
    // biometric 1.1.0 pulls in an old Fragment library whose FragmentActivity rejects the
    // request codes used by today's permission launcher ("Can only use lower 16 bits for
    // requestCode" crash on the Record screen). Pin a current Fragment.
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.tink.android)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}

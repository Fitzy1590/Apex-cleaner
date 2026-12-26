plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Native OpenVPN 3 engine: only when CI installed its deps (APEX_ENGINE_DEPS). Other builds are unchanged.
val engineDeps: String? = System.getenv("APEX_ENGINE_DEPS")

android {
    namespace = "com.fitzy.apexcleaner"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fitzy.apexcleaner"
        minSdk = 26
        targetSdk = 35
        // CI sets APEX_VERSION_CODE (the run number) so each release is newer than the last.
        val code = (System.getenv("APEX_VERSION_CODE") ?: "1").toInt()
        versionCode = code
        versionName = "2.0.$code"  // the updater reads the last number, so it must stay the build number
    }

    // A fixed test-signing key, so every build can update the one before it. Not for a store release.
    signingConfigs {
        getByName("debug") {
            storeFile = file("apex-test.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    if (engineDeps != null) {
        defaultConfig {
            externalNativeBuild {
                // Build the engine for arm64 only. Not ndk.abiFilters: that would stop 32-bit TVs installing the app.
                cmake { abiFilters += "arm64-v8a" }
                cmake { arguments += listOf("-DCMAKE_PREFIX_PATH=$engineDeps/arm64-android", "-DVCPKG_INSTALLED_DIR=$engineDeps", "-DANDROID_STL=c++_static") }
            }
        }
        externalNativeBuild {
            cmake { path = file("../third_party/openvpn3/CMakeLists.txt") }
        }
    }

    buildTypes {
        // The shared app is the debug build: not debuggable, so Android can optimise it (smoother, faster).
        debug {
            isDebuggable = false
        }
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        aidl = true
    }
    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.tv.material)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
}

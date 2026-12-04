import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    kotlin("kapt")
}

android {
    namespace = "com.magsin.vpn"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.magsin.vpn"
        minSdk = 24
        targetSdk = 35
        // Bumped for every published build: the in-app update check compares
        // this code with /api/magsin/app-version. Override at build time with
        // MAGSIN_VERSION_CODE / MAGSIN_VERSION_NAME.
        versionCode = (System.getenv("MAGSIN_VERSION_CODE") ?: "2").toIntOrNull() ?: 2
        versionName = System.getenv("MAGSIN_VERSION_NAME") ?: "1.1.0"

        vectorDrawables.useSupportLibrary = true

        // Only the two languages the app actually renders are kept in the APK.
        resourceConfigurations += listOf("fa", "en")

        val baseUrl = (project.findProperty("magsinBaseUrl") as String?)
            ?: "http://10.0.2.2:8090/"
        // Retrofit requires a trailing slash on the base URL.
        buildConfigField("String", "BASE_URL", "\"${if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"}\"")

        // Fake data must be opt-in: a release build without the property used
        // to ship with it enabled.
        val useFakeData = (project.findProperty("magsinUseFakeData") as String?) ?: "false"
        buildConfigField("boolean", "USE_FAKE_DATA", useFakeData)
    }

    // One APK per ABI instead of one universal 90 MB package: the core's
    // native libraries are the bulk of the download.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    // Release builds are signed from a keystore kept OUTSIDE the repository
    // (see tools/make-keystore.sh). Without it the release APK is unsigned,
    // which is fine for a local build but cannot be installed over an existing
    // app - and an update must keep the same signing key or Android refuses it.
    val keystorePath = System.getenv("MAGSIN_KEYSTORE")
    val hasKeystore = !keystorePath.isNullOrBlank() && File(keystorePath).exists()

    signingConfigs {
        if (hasKeystore) {
            create("release") {
                storeFile = File(keystorePath)
                storePassword = System.getenv("MAGSIN_KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("MAGSIN_KEY_ALIAS") ?: "magsin"
                keyPassword = System.getenv("MAGSIN_KEY_PASSWORD")
                    ?: System.getenv("MAGSIN_KEYSTORE_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
        }
        release {
            // No R8 yet: the Xray core loads native code and JNA through
            // reflection and the release path has never been run on a device.
            // Shipping a shrunk build that cannot load core is worse than a
            // larger APK.
            isMinifyEnabled = false
            isShrinkResources = false
            if (hasKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // libv2ray ships native code for all ABIs.
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    // --- Compose ---
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("com.google.android.material:material:1.12.0")

    // --- Hilt ---
    implementation("com.google.dagger:hilt-android:2.52")
    kapt("com.google.dagger:hilt-android-compiler:2.52")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // --- Room ---
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // --- Network ---
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // --- Secure token storage ---
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // --- Coroutines ---
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // --- VPN core (prebuilt, not written here) ---
    // libv2ray.aar (Xray core) from 2dust/AndroidLibXrayLite releases.
    // See android/app/libs/README.md for the pinned version.
    implementation(files("libs/libv2ray.aar"))
    implementation("net.java.dev.jna:jna:5.14.0@aar")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    // android.jar's org.json is a stub in JVM tests; use the real one.
    testImplementation("org.json:json:20240303")
}

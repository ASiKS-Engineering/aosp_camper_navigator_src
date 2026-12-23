plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.campernavigator"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.campernavigator"
        minSdk = 26 // Erforderlich für GraphHopper 11.0 (Android 8.0+)
        targetSdk = 34 // Android 14 Stable
        versionCode = 32
        versionName = "2.1.4"

        multiDexEnabled = true

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Unterstützt sowohl moderne 64-Bit als auch ältere 32-Bit CPUs (wichtig für Head Units)
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    
    // android.* stubs (e.g. Log in FileLogger) return defaults in JVM unit tests instead of throwing
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    buildFeatures {
        compose = true
        aidl = true // IHailoVisionPreview (camera stream of HailoVision for the AR view)
    }
}

base {
    archivesName.set("CamperNavigator")
}

dependencies {
    // Core Library Desugaring (Fix für fehlende java.nio Methoden auf Head Units)
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.splashscreen)

    // WorkManager for Background Tasks
    implementation(libs.androidx.work.runtime.ktx)

    // MapLibre
    implementation(libs.maplibre.android)
    implementation(libs.maplibre.navigation.core) {
        exclude(group = "org.maplibre.gl", module = "android-sdk")
    }
    implementation(libs.maplibre.navigation.ui) {
        exclude(group = "org.maplibre.gl", module = "android-sdk")
    }

    // GraphHopper
    implementation(libs.graphhopper.core)

    // Networking
    implementation(libs.okhttp)

    // Location
    implementation(libs.play.services.location)
    implementation("com.google.android.gms:play-services-base:18.5.0")

    // Commons Compress for ZIP64 large files (> 2GB entries)
    implementation("org.apache.commons:commons-compress:1.27.1")

    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    // org.json of android.jar is only a stub in local unit tests (country pack manifests, borders.json)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
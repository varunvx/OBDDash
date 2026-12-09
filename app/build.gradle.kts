import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

android {
    namespace = "com.obddash.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.obddash.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        ndk {
            // Real phones. For an emulator build: gradlew assembleDebug -Pabis=x86_64
            abiFilters += (project.findProperty("abis") as String? ?: "arm64-v8a").split(",")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so a release APK installs without extra setup.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        // keep the dashboard's sample data and json as-is
        noCompress += listOf("json", "jsonl", "csv", "html", "py")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.08.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Trip route map on OpenStreetMap tiles (no API key)
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // Android Auto screen (Android for Cars App Library)
    implementation("androidx.car.app:app:1.7.0")
}

chaquopy {
    defaultConfig {
        // NumPy for Android is published for Python 3.12 and older.
        version = "3.12"
        // Python 3.12 must be installed on the computer that builds the app.
        // On Windows Chaquopy uses "py -3.12" by default. If yours is elsewhere, uncomment:
        // buildPython("C:/Users/<you>/AppData/Local/Programs/Python/Python312/python.exe")
        pip {
            install("obd==0.7.3")
            install("pyserial==3.5")
            install("numpy")
        }
    }
}

plugins {
    id("com.android.application")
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
            // Real phones. Add "x86_64" to run on an emulator.
            abiFilters += listOf("arm64-v8a")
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

    androidResources {
        // keep the dashboard's sample data and json as-is
        noCompress += listOf("json", "jsonl", "csv", "html", "py")
    }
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

plugins {
    id("com.android.application")
}

android {
    namespace = "org.reilennux.swipefotos"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "org.reilennux.swipefotos"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

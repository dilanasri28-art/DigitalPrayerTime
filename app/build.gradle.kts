plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.digitalprayertime"
    compileSdk = 35

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures { buildConfig = true }

    flavorDimensions += "device"
    productFlavors {
        create("tv") {
            dimension = "device"
            manifestPlaceholders["appName"] = "Mihrab TV"
            buildConfigField("String", "DEVICE_LAYOUT", "\\"tv\\"")
        }
        create("phone") {
            dimension = "device"
            applicationIdSuffix = ".phone"
            manifestPlaceholders["appName"] = "Mihrab HP"
            buildConfigField("String", "DEVICE_LAYOUT", "\\"phone\\"")
        }
    }

    defaultConfig {
        applicationId = "com.digitalprayertime"
        minSdk = 23
        targetSdk = 28
        versionCode = 1
        versionName = "1.0"
    }
}


dependencies {
    implementation("org.nanohttpd:nanohttpd:2.3.1")
}

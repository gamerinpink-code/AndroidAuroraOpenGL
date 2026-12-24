plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ciVersionName = providers.gradleProperty("appVersionName").orNull
val ciVersionCode = providers.gradleProperty("appVersionCode").orNull?.toIntOrNull()

android {
    namespace = "com.aom.auroravisualiser"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aom.auroravisualiser.gl"
        minSdk = 26
        targetSdk = 35
        versionCode = ciVersionCode ?: 220
        versionName = ciVersionName ?: "2.2.0"
    }

    signingConfigs {
        create("release") {
            storeFile = file("release.keystore")
            storePassword = "android"
            keyAlias = "aom_aurora"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.leanback:leanback:1.0.0")
}

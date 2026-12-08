plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.scamshield"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.scamshield"
        minSdk = 26          // Android 8.0 and newer
        targetSdk = 36       // Android 16
        versionCode = 6
        versionName = "0.5.1-demo"
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        // Calling a newer Android API without an SDK_INT check would crash older phones: never allow it.
        error += "NewApi"
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// No extra libraries needed: plain Android + Kotlin.
dependencies {
    // JVM unit tests only (the app itself still has no libraries). org.json is needed because
    // android.jar's copy is a stub that does nothing outside a phone.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

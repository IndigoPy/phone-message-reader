plugins {
    alias(libs.plugins.android.application)
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ir.kohanfootclinic.test"
    compileSdk = 34

    defaultConfig {
        applicationId = "ir.kohanfootclinic.test"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".test"
            resValue("string", "app_name", "Kohan Sync TEST")
            buildConfigField("String", "BASE_URL", "\"https://kohanfootclinic.ir\"")
            buildConfigField("String", "API_KEY", "\"kohan-secret-key-2026-xyz123\"")
            buildConfigField("String", "DEVICE_ID", "\"test-phone\"")
        }
        release {
            buildConfigField("String", "BASE_URL", "\"https://kohanfootclinic.ir\"")
            buildConfigField("String", "API_KEY", "\"kohan-secret-key-2026-xyz123\"")
            buildConfigField("String", "DEVICE_ID", "\"main-phone\"")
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
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
}


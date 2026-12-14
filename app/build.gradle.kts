plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rapiflete.delivery"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.rapiflete.delivery"
        minSdk = 24
        targetSdk = 34
        versionCode = 15
        versionName = "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    flavorDimensions += "role"
    productFlavors {
        create("tienda") {
            dimension = "role"
            applicationId = "com.rapiflete.delivery"
            buildConfigField("Boolean", "IS_DRIVER_APP", "false")
            resValue("string", "app_name", "ColorShop Delivery")
        }
        create("motorizado") {
            dimension = "role"
            applicationId = "com.rapiflete.delivery.motorizado"
            buildConfigField("Boolean", "IS_DRIVER_APP", "true")
            resValue("string", "app_name", "ColorShop Motorizado")
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.0")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    // OpenStreetMap native Android map engine (100% free, no API key needed)
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    // Coroutines for OSRM route calculation & Google Maps short-link resolution
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // Firebase (Firestore offline-first + Anonymous Auth for token-based sessions)
    implementation(platform("com.google.firebase:firebase-bom:33.10.0"))
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-auth")

    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

if (file("google-services.json").exists() ||
    file("src/tienda/google-services.json").exists() ||
    file("src/motorizado/google-services.json").exists()
) {
    apply(plugin = "com.google.gms.google-services")
}

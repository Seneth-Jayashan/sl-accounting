plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val studentVersionCode = (System.getenv("STUDENT_VERSION_CODE")?.toIntOrNull()) ?: 100
val studentVersionName = System.getenv("STUDENT_VERSION_NAME") ?: "1.0.0"
val apiBaseUrl = System.getenv("SLA_API_BASE_URL") ?: "https://kalumwaduge.com/api/v1/"
val rootUrl = System.getenv("SLA_ROOT_URL") ?: "https://kalumwaduge.com/"

android {
    namespace = "com.slaccounting.student"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.slaccounting.student"
        minSdk = 24
        targetSdk = 35
        versionCode = studentVersionCode
        versionName = studentVersionName

        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "ROOT_URL", "\"$rootUrl\"")
        buildConfigField("String", "APP_KEY", "\"student\"")
    }

    signingConfigs {
        create("release") {
            val ksFile = rootProject.file("release.keystore")
            if (ksFile.exists()) {
                storeFile = ksFile
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: ""
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val ksFile = rootProject.file("release.keystore")
            if (ksFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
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
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.10.0")
}


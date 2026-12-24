plugins {
    id("com.android.application")
}

android {
    namespace = "com.faisal.notifix"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.faisal.notifix"
        minSdk = 34
        targetSdk = 36
        versionCode = 12
        versionName = "1.3.8"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Sign release APK with the debug key so it can be installed directly for testing
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}

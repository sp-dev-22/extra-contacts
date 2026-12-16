plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.spdev22.extracontacts"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.spdev22.extracontacts"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "0.2.3"
        vectorDrawables { useSupportLibrary = true }
    }

    // The release keystore is supplied by CI (GitHub Actions secrets). Locally
    // it is simply absent, and a debug build is produced instead.
    val keystorePath = System.getenv("KEYSTORE_FILE")

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Optimised, non-debuggable build: the debug build is far too
            // slow to start on low-end Android Go phones (ANR on launch).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (keystorePath != null) {
                signingConfigs.getByName("release")
            } else {
                // Local/fork build without the stable keystore: throwaway
                // debug signing, will not install over released APKs.
                signingConfigs.getByName("debug")
            }
        }
        debug {
            isMinifyEnabled = false
            // Same stable key as release when CI provides it, so the debug
            // APK also installs over previous versions.
            if (keystorePath != null) {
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
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // Unit tests (run in CI before the build). org.json is the real
    // implementation behind the android.jar stubs, so JSON round-trip
    // tests work on the JVM.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Donné par le workflow de release. Sans lui, l'APK de release n'est pas signé.
val releaseStoreFile: String? = System.getenv("KADENS_RELEASE_STORE_FILE")

android {
    namespace = "fr.antoninpamart.kadens.plan"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // Kadens Live est `fr.antoninpamart.kadens` : les deux apps cohabitent.
        applicationId = "fr.antoninpamart.kadens.plan"
        minSdk = 31
        targetSdk = 37
        versionCode = 6
        versionName = "1.2.1"
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = System.getenv("KADENS_RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("KADENS_RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("KADENS_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Le site lancé sur le Mac, vu du téléphone par `adb reverse tcp:8000 tcp:8000`.
            buildConfigField("String", "SERVER", "\"http://localhost:8000\"")
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            buildConfigField("String", "SERVER", "\"https://kadens.antoninpamart.fr\"")
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

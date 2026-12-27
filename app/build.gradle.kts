plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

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
        versionCode = 2
        versionName = "0.2.0"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Le site lancé sur le Mac, vu du téléphone par `adb reverse tcp:8000 tcp:8000`.
            buildConfigField("String", "SERVER", "\"http://localhost:8000\"")
        }
        release {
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

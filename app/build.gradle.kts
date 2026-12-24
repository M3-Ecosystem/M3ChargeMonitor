plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.m3.chargemonitor"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.m3.chargemonitor"
        minSdk = 30
        targetSdk = 36
        // Version written by hand. CI adds its build number, so every APK has its own
        // increasing versionCode and a name like "0.1.10-diag-b25".
        val baseVersion = "0.1.10-diag"
        val buildNumber = System.getenv("BUILD_NUMBER")?.toIntOrNull()
        versionCode = buildNumber?.let { 1000 + it } ?: 12
        versionName = if (buildNumber != null) "$baseVersion-b$buildNumber" else baseVersion
        // Poids : on ne garde que le français et l'anglais des bibliothèques.
        androidResources { localeFilters += listOf("fr", "en") }
    }

    // Signature : keystore fourni par GitHub Actions (variables d'environnement).
    // Sans keystore (build local), on retombe sur la clé debug pour pouvoir installer l'APK.
    signingConfigs {
        create("release") {
            val path = System.getenv("KEYSTORE_PATH")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 : réduction du code et des ressources dès la v0.0.1.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (!System.getenv("KEYSTORE_PATH").isNullOrBlank())
                signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/*.version", "/kotlin/**", "DebugProbesKt.bin")
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":m3-design-system"))
    val composeBom = platform("androidx.compose:compose-bom-alpha:2025.10.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}

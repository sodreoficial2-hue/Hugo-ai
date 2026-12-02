// HUGO AI — versão centralizada (única fonte de verdade).
// O CI valida o APK contra estes valores; não duplicar versões em outros arquivos.
val hugoVersionCode = 11
val hugoVersionName = "0.1.11"

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "br.drael.hugo"
    compileSdk = 35
    defaultConfig {
        applicationId = "br.drael.hugo"
        minSdk = 30
        targetSdk = 35
        versionCode = hugoVersionCode
        versionName = hugoVersionName
        ndk { abiFilters += "arm64-v8a" }
        ndkVersion = "27.2.12479018"
        // Motor offline (llama.cpp) embutido no APK a partir da v0.1.5.
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
                cppFlags += listOf("-std=c++17", "-O3")
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("../native/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation(project(":core"))
    implementation("androidx.compose.ui:ui:1.7.3")
    implementation("androidx.compose.material3:material3:1.2.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}

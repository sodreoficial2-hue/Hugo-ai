// HUGO AI — versão centralizada (única fonte de verdade).
// O CI valida o APK contra estes valores; não duplicar versões em outros arquivos.
val hugoVersionCode = 25
val hugoVersionName = "0.1.25"

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    packaging.resources.merges += setOf("META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES")
    namespace = "br.drael.hugo"
    compileSdk = 35
    defaultConfig {
        applicationId = "br.drael.hugo"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 30
        targetSdk = 35
        versionCode = hugoVersionCode
        versionName = hugoVersionName
        // arm64-v8a = aparelhos reais (Realme GT3). x86_64 = emulador do CI, que so assim
        // consegue carregar libhugo_native.so e exercitar a ponte JNI de verdade.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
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
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    implementation(project(":core"))
    implementation("androidx.compose.ui:ui:1.7.3")
    implementation("androidx.compose.material3:material3:1.2.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}



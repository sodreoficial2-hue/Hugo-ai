plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "br.drael.hugo.core"
    compileSdk = 35
    defaultConfig {
        minSdk = 30
        ndkVersion = "27.2.12479018"
        ndk { abiFilters += "arm64-v8a" }
        // Build nativo liga com -PhugoNative=true (exige NDK no ambiente)
    }
    if ((project.findProperty("hugoNative") ?: "false") == "true") {
        defaultConfig {
            externalNativeBuild { cmake { cppFlags("-std=c++17") } }
        }
        externalNativeBuild {
            cmake { path("../native/CMakeLists.txt") }
        }
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("org.apache.poi:poi-scratchpad:5.4.1")
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    // Git real (clone/commit/push) para Modo Programação e Autodesenvolvimento:
    implementation("org.eclipse.jgit:org.eclipse.jgit:6.10.0.202406032230-r")
}


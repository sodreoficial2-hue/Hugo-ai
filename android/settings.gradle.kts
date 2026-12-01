pluginManagement {
    repositories {
        // espelho: dl.google.com retorna 404 neste ambiente de build
        maven { url = uri("https://redirector.gvt1.com/edgedl/android/maven2/") }
        google(); mavenCentral(); gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("https://redirector.gvt1.com/edgedl/android/maven2/") }
        google(); mavenCentral()
    }
}
rootProject.name = "hugo-ai"
include(":app", ":core")

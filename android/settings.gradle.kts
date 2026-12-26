pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://build-artifacts.signal.org/libraries/maven/") }
    }
}
rootProject.name = "Mochat"
include(":app")

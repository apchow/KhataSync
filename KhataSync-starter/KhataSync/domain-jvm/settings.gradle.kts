// Standalone JVM build for KhataSync's pure-Kotlin rules (data + domain packages).
// It compiles the same source files as the Android app, so the money and date rules
// can be tested in CI without the Android SDK.
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "khatasync-domain-jvm"

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        maven { url = uri("/home/hatch/workspace/we-listen/local-maven") }
        mavenCentral()
    }
}

rootProject.name = "LogaRhythm"

include(":local-room")

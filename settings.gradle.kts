pluginManagement {
    repositories {
        // Google Maven 的官方 CDN 端点，全球可访问，与 google() 内容一致
        maven("https://dl.google.com/dl/android/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://dl.google.com/dl/android/maven2")
        mavenCentral()
    }
}

rootProject.name = "BikeComputer"
include(":app")

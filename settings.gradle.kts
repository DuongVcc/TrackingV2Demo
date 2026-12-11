pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Tracking SDK 2.0 (vcc.tracking.core:tracking-proto), tải không cần đăng nhập.
        maven {
            url = uri("https://msh-jfrog.sohatv.vn:443/artifactory/vcc-tracking-v2-gradle-release-local/")
            content { includeGroup("vcc.tracking.core") }
        }
    }
}

rootProject.name = "TrackingDemo"
include(":app")

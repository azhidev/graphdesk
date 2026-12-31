pluginManagement {
    repositories {
        google()
        mavenCentral {
            if (System.getenv("GRAPHDESK_ANDROID_CI_MAVEN_MIRROR") == "true") {
                setUrl("https://maven-central.storage-download.googleapis.com/maven2")
            }
        }
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral {
            if (System.getenv("GRAPHDESK_ANDROID_CI_MAVEN_MIRROR") == "true") {
                setUrl("https://maven-central.storage-download.googleapis.com/maven2")
            }
        }
    }
}

rootProject.name = "GraphDeskAndroid"
include(":app")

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
        maven { url = uri("https://maven.aliyun.com/repository/public/") }
        maven { url = uri("https://jitpack.io") }
        // Official camera/media SDK repository (same as the initial
        // working variant in this repo, commit 9dc4ba1). Credentials are
        // read from environment variables / CI secrets, never committed.
        maven {
            url = uri("https://androidsdk.insta360.com/repository/maven-public/")
            credentials {
                username = System.getenv("INSTA360_MAVEN_USER")?.takeIf { it.isNotBlank() } ?: "insta360guest"
                password = System.getenv("INSTA360_MAVEN_PASSWORD")?.takeIf { it.isNotBlank() } ?: ""
            }
        }
    }
}
rootProject.name = "Studio360"
include(":app")

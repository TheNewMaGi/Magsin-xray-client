// maven.google.com is not reachable from Iranian networks, so Aliyun's mirror of
// Google Maven is used instead.
//
// Ordering matters more than filtering here: the mirror answers 502 for groups
// it does not carry, and Gradle treats a 502 as fatal instead of trying the next
// repository. So Maven Central and the real Google repository are consulted
// first, and the mirror is the last resort where only artifacts that no other
// repository has can reach it.
pluginManagement {
    repositories {
        mavenCentral()
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google\\..*")
            }
        }
        gradlePluginPortal()
        maven("https://maven.aliyun.com/repository/google") {
            name = "AliyunGoogleMaven"
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google\\..*")
            }
        }
        maven("https://maven.aliyun.com/repository/google") {
            name = "AliyunGoogleMaven"
        }
        // libv2ray.aar is consumed from app/libs, not from a remote repo.
    }
}

rootProject.name = "MagsinVPN"
include(":app")

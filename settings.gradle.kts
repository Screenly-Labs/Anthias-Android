pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // gapless from GitHub Packages until it is on Maven Central. Central comes first, so it takes
        // over by itself once the version lands there; only io.screenly.labs is looked up here.
        maven("https://maven.pkg.github.com/Screenly-Labs/gapless") {
            name = "GitHubPackagesGapless"
            credentials {
                // CI: the workflow's GITHUB_TOKEN. Locally: gpr.user / gpr.key in ~/.gradle/gradle.properties.
                username = System.getenv("GITHUB_ACTOR") ?: providers.gradleProperty("gpr.user").orNull
                password = System.getenv("GITHUB_TOKEN") ?: providers.gradleProperty("gpr.key").orNull
            }
            content { includeGroup("io.screenly.labs") }
        }
    }
}

rootProject.name = "anthias-backend"
include(":app")
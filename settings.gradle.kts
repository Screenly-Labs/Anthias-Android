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
// gapless comes from GitHub Packages until it is on Maven Central, and GitHub Packages needs
// credentials even for public packages. CI passes the workflow's GITHUB_TOKEN; locally, set
// gpr.user / gpr.key in ~/.gradle/gradle.properties (see README.md). Without them the repository
// is left out, rather than failing every resolution with "Username must not be null".
val gprUser: String? = System.getenv("GITHUB_ACTOR") ?: providers.gradleProperty("gpr.user").orNull
val gprKey: String? = System.getenv("GITHUB_TOKEN") ?: providers.gradleProperty("gpr.key").orNull

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Central comes first, so it takes over by itself once the version lands there; only
        // io.screenly.labs is looked up here.
        if (gprUser != null && gprKey != null) {
            maven("https://maven.pkg.github.com/Screenly-Labs/gapless") {
                name = "GitHubPackagesGapless"
                credentials {
                    username = gprUser
                    password = gprKey
                }
                content { includeGroup("io.screenly.labs") }
            }
        } else {
            logger.warn(
                "No gpr.user/gpr.key (or GITHUB_ACTOR/GITHUB_TOKEN): gapless can only come from Maven Central " +
                    "or mavenLocal. See \"Gapless\" in README.md."
            )
        }
    }
}

rootProject.name = "anthias-backend"
include(":app")
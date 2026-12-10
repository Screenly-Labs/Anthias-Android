import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("io.sentry.android.gradle")
}

android {
    packaging {
        resources {
            // BouncyCastle's three jars each carry the same licence files and an OSGi manifest.
            excludes += setOf("META-INF/LICENSE.md", "META-INF/LICENSE.txt", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
        }
    }
    namespace = "io.screenly.labs.anthias"
    // Compose 1.13 (BOM 2026.11) needs android-37.1 or later to compile against
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.screenly.labs.anthias"
        minSdk = 26
        versionCode = 9
        versionName = "2026.12.0"
    }

    signingConfigs {
        create("release") {
            val props = Properties()
            val localPropsFile = rootProject.file("local.properties")
            if (localPropsFile.exists()) localPropsFile.inputStream().use(props::load)

            fun env(envKey: String, propKey: String): String? =
                System.getenv(envKey) ?: props.getProperty(propKey)

            storeFile     = env("SIGNING_STORE_FILE",     "signing.storeFile")?.let { file(it) }
            storePassword = env("SIGNING_STORE_PASSWORD", "signing.storePassword")
            keyAlias      = env("SIGNING_KEY_ALIAS",      "signing.keyAlias")
            keyPassword   = env("SIGNING_KEY_PASSWORD",   "signing.keyPassword")
        }
    }

    buildTypes {
        release {
            val rel = signingConfigs.getByName("release")
            if (rel.storeFile != null) signingConfig = rel
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Existing findings live in the baseline; anything new, warnings included, fails the build.
        // To accept the current state again: delete lint-baseline.xml and run ./gradlew lint.
        baseline = file("lint-baseline.xml")
        lintConfig = file("lint.xml")
        warningsAsErrors = true
        abortOnError = true
        // These report newer releases of AGP and libraries, so they would fail the build whenever
        // something upstream ships, with no change here. Updating dependencies is a separate job.
        disable += setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable")
    }

    testOptions {
        // android.util.Log and friends are no-ops on the JVM instead of throwing
        unitTests.isReturnDefaultValues = true
    }

    buildFeatures {
        viewBinding = true
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Uploads need an org auth token. Without one (local builds, PR CI) the build
// still embeds the mapping id, it just doesn't upload the mapping. Source
// context is only bundled with a token: the plugin's upload task runs whenever
// a bundle is made, whatever autoUploadSourceContext says, and fails without one.
val sentryAuthToken: String? = System.getenv("SENTRY_AUTH_TOKEN")?.takeIf { it.isNotBlank() }

sentry {
    url = "https://sentry.srly.io/"
    org = "srly"
    projectName = "anthias-android"
    authToken = sentryAuthToken

    includeProguardMapping = true
    autoUploadProguardMapping = sentryAuthToken != null

    includeSourceContext = sentryAuthToken != null
    autoUploadSourceContext = sentryAuthToken != null

    autoInstallation {
        enabled = true
    }

    // Bytecode instrumentation would turn OkHttp calls and Logcat lines into
    // breadcrumbs carrying asset URLs and file paths, so it stays off.
    tracingInstrumentation {
        enabled = false
    }

    // The plugin's own usage reporting to Sentry, not the app's.
    telemetry = false
}

val bunPath = "${System.getProperty("user.home")}/.bun/bin/bun"

val installFrontend = tasks.register<Exec>("installFrontend") {
    workingDir = rootProject.file("frontend")
    commandLine(bunPath, "install")

    inputs.file(rootProject.file("frontend/package.json"))
    inputs.file(rootProject.file("frontend/bun.lock"))
    outputs.dir(rootProject.file("frontend/node_modules"))
}

val buildFrontend = tasks.register<Exec>("buildFrontend") {
    dependsOn(installFrontend)
    workingDir = rootProject.file("frontend")
    commandLine(bunPath, "run", "build")

    // Everything the bundle can depend on: index.html, public/, the configs and the lockfile as
    // well as src/. Listing only some of them let an incremental build ship a stale web UI.
    inputs.files(
        fileTree(rootProject.file("frontend")) {
            exclude("node_modules/**", "dist/**")
        }
    ).withPropertyName("frontendSources").withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(rootProject.file("frontend/dist"))
}

// Sync, not Copy: bundles from earlier builds (hashed file names) are removed rather than shipped.
val copyFrontendAssets = tasks.register<Sync>("copyFrontendAssets") {
    dependsOn(buildFrontend)
    from(rootProject.file("frontend/dist"))
    into(project.file("src/main/assets/www"))
}

tasks.named("preBuild") {
    dependsOn(copyFrontendAssets)
}

val ktorVersion = "3.6.2"
val roomVersion = "2.8.5"
val media3Version = "1.11.1"
val coilVersion = "3.6.3"

dependencies {
    implementation("io.screenly.labs:gapless:2026.11.0")

    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-exoplayer-dash:$media3Version")
    implementation("androidx.media3:media3-exoplayer-rtsp:$media3Version")
    implementation("androidx.media3:media3-exoplayer-smoothstreaming:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-ui-compose:$media3Version")

    implementation("io.coil-kt.coil3:coil-compose:$coilVersion")
    implementation("io.coil-kt.coil3:coil-network-okhttp:$coilVersion")
    // Pinned HTTPS and the status WebSocket to a multi-screen controller.
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.squareup.okhttp3:okhttp-coroutines:5.5.1")
    // Only to build signing requests and read certificate names and CRL numbers;
    // keys, TLS and signature checks use the platform's own crypto.
    implementation("org.bouncycastle:bcpkix-jdk18on:1.87")

    implementation("io.ktor:ktor-server-core:$ktorVersion")
    implementation("io.ktor:ktor-server-cio:$ktorVersion")
    implementation("io.ktor:ktor-server-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages:$ktorVersion")
    implementation("io.ktor:ktor-server-cors:$ktorVersion")
    implementation("io.ktor:ktor-server-websockets:$ktorVersion")
    implementation("io.ktor:ktor-server-call-logging:$ktorVersion")
    implementation("io.ktor:ktor-server-partial-content:$ktorVersion")

    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")

    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.lifecycle:lifecycle-service:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
}

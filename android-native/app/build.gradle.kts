import java.net.URI
import java.util.Locale
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Release signing material never lives in the repository: it comes from -P properties, environment
// variables, or a git-ignored android-native/keystore.properties (same names as capacitor/native).
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

fun resolveOption(propName: String, envName: String, fallback: String = ""): String {
    if (project.hasProperty(propName)) {
        val value = project.property(propName)?.toString()?.trim().orEmpty()
        if (value.isNotEmpty()) return value
    }
    val envVal = System.getenv(envName)?.trim().orEmpty()
    if (envVal.isNotEmpty()) return envVal
    val fileVal = keystoreProps.getProperty(propName)?.trim().orEmpty()
    if (fileVal.isNotEmpty()) return fileVal
    return fallback
}

fun normalizeServerUrl(raw: String): String = raw.trim().trimEnd('/')

fun validateServerUrl(url: String, allowLoopbackHttp: Boolean) {
    if (url.isEmpty()) {
        throw GradleException(
            "Missing RunNote server URL for release build. Pass -Prunnote.serverUrl=https://your.domain or set RUNNOTE_SERVER_URL.",
        )
    }
    val parsed = try {
        URI(url)
    } catch (ex: Exception) {
        throw GradleException("Invalid RunNote server URL: $url", ex)
    }
    val scheme = parsed.scheme?.lowercase(Locale.ROOT).orEmpty()
    val host = parsed.host?.lowercase(Locale.ROOT).orEmpty()
    if (host.isEmpty() || parsed.userInfo != null || parsed.fragment != null || parsed.query != null) {
        throw GradleException("RunNote server URL must be an origin without credentials, query, or fragment: $url")
    }
    if (!parsed.rawPath.isNullOrEmpty()) {
        throw GradleException("RunNote server URL must be an origin without path: $url")
    }
    val isLoopback = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2"
    if (scheme == "https") {
        if (!allowLoopbackHttp && isLoopback) {
            throw GradleException("Release RunNote server URL must not point to loopback host: $url")
        }
        return
    }
    if (allowLoopbackHttp && scheme == "http" && isLoopback) {
        return
    }
    throw GradleException("RunNote server URL must use HTTPS for non-local hosts (and always for release): $url")
}

fun escapeJavaString(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

val repoRootDir = rootProject.projectDir.parentFile

fun parseUnifiedVersion(versionFile: File): Pair<String, Int> {
    if (!versionFile.isFile) {
        throw GradleException("Missing unified version source: ${versionFile.absolutePath}")
    }
    val raw = versionFile.readText(Charsets.UTF_8).trim()
    val match = Regex("^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)(?:-(alpha|beta|rc)\\.([1-9][0-9]*))?$")
        .matchEntire(raw)
        ?: throw GradleException("Invalid SemVer in VERSION: '$raw'")
    val major = match.groupValues[1].toInt()
    val minor = match.groupValues[2].toInt()
    val patch = match.groupValues[3].toInt()
    val stage = match.groupValues[4]
    val preNum = match.groupValues[5].toIntOrNull()
    val stageCode = when (stage) {
        "alpha" -> 100 + (preNum ?: throw GradleException("Missing alpha number in VERSION: '$raw'"))
        "beta" -> 200 + (preNum ?: throw GradleException("Missing beta number in VERSION: '$raw'"))
        "rc" -> 300 + (preNum ?: throw GradleException("Missing rc number in VERSION: '$raw'"))
        else -> 999
    }
    val code = major * 10_000_000 + minor * 100_000 + patch * 1_000 + stageCode
    return raw to code
}

val (unifiedVersionName, unifiedVersionCode) = parseUnifiedVersion(repoRootDir.resolve("VERSION"))

val configuredServerUrl = normalizeServerUrl(resolveOption("runnote.serverUrl", "RUNNOTE_SERVER_URL"))
val debugServerUrl = configuredServerUrl.ifEmpty { "http://10.0.2.2:8000" }
val releaseServerUrl = configuredServerUrl

validateServerUrl(debugServerUrl, allowLoopbackHttp = true)

val releaseKeystorePath = resolveOption("runnote.keystore.path", "RUNNOTE_KEYSTORE_PATH")
val releaseKeystorePassword = resolveOption("runnote.keystore.password", "RUNNOTE_KEYSTORE_PASSWORD")
val releaseKeyAlias = resolveOption("runnote.key.alias", "RUNNOTE_KEY_ALIAS")
val releaseKeyPassword = resolveOption("runnote.key.password", "RUNNOTE_KEY_PASSWORD")
val hasReleaseSigning = listOf(releaseKeystorePath, releaseKeystorePassword, releaseKeyAlias, releaseKeyPassword)
    .all { it.isNotEmpty() }

val robolectricSdk: Configuration by configurations.creating {
    isTransitive = false
}

val robolectricDepsDir = layout.buildDirectory.dir("robolectric-deps")
val prepareRobolectricSdk by tasks.registering(Sync::class) {
    from(robolectricSdk)
    into(robolectricDepsDir)
}

android {
    namespace = "com.tingchieh.runnote"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tingchieh.runnote"
        minSdk = 29
        targetSdk = 36
        versionCode = unifiedVersionCode
        versionName = unifiedVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "RUNNOTE_SERVER_URL", "\"${escapeJavaString(debugServerUrl)}\"")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            buildConfigField("String", "RUNNOTE_SERVER_URL", "\"${escapeJavaString(releaseServerUrl)}\"")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlinOptions {
        jvmTarget = "21"
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            val updateScreenshotsProp = providers.gradleProperty("runnote.updateScreenshots")
                .orElse(providers.systemProperty("runnote.updateScreenshots"))
            val ciEnv = providers.environmentVariable("CI")
            val ghActionsEnv = providers.environmentVariable("GITHUB_ACTIONS")
            fun isTruthyFlag(raw: String?): Boolean {
                return when (raw?.trim()?.lowercase(Locale.ROOT).orEmpty()) {
                    "true", "1", "yes", "on" -> true
                    "false", "0", "no", "off", "" -> false
                    else -> false
                }
            }
            all {
                it.dependsOn(prepareRobolectricSdk)
                it.systemProperty("runnote.repoRoot", repoRootDir.absolutePath)
                it.systemProperty("runnote.roomSchemas", "$projectDir/schemas")
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.dependency.dir", robolectricDepsDir.get().asFile.absolutePath)
                val requestedUpdate = updateScreenshotsProp.orNull
                if (isTruthyFlag(requestedUpdate)) {
                    if (isTruthyFlag(ciEnv.orNull) || isTruthyFlag(ghActionsEnv.orNull)) {
                        throw GradleException(
                            "Refusing -Prunnote.updateScreenshots=$requestedUpdate in CI environment " +
                                "(CI=${ciEnv.orNull}, GITHUB_ACTIONS=${ghActionsEnv.orNull}).",
                        )
                    }
                    it.systemProperty("runnote.updateScreenshots", requestedUpdate!!)
                }
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// Exported Room schemas are committed so every cache migration can be tested against the real
// previous shape.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

gradle.taskGraph.whenReady {
    val buildingRelease = allTasks.any { task ->
        task.path.startsWith(":app:") &&
            task.name.lowercase(Locale.ROOT).contains("release") &&
            !task.name.lowercase(Locale.ROOT).contains("test")
    }
    if (buildingRelease) {
        validateServerUrl(releaseServerUrl, allowLoopbackHttp = false)
        if (!hasReleaseSigning) {
            throw GradleException(
                "Release APK requires signing credentials outside the repository. " +
                    "Provide RUNNOTE_KEYSTORE_PATH / RUNNOTE_KEYSTORE_PASSWORD / RUNNOTE_KEY_ALIAS / RUNNOTE_KEY_PASSWORD " +
                    "via environment variables, Gradle -P properties, or git-ignored android-native/keystore.properties.",
            )
        }
        if (!file(releaseKeystorePath).isFile) {
            throw GradleException("Configured release keystore file does not exist.")
        }
    }
}

tasks.register<Exec>("generateDesignTokens") {
    group = "design"
    description = "Regenerate Compose design token Kotlin files from design/tokens"
    workingDir = repoRootDir
    commandLine("python3", "design/tokens/tools/build_android_tokens.py")
}

tasks.register<Exec>("verifyDesignTokens") {
    group = "verification"
    description = "Check that generated Compose design token files match design/tokens"
    workingDir = repoRootDir
    commandLine("python3", "design/tokens/tools/build_android_tokens.py", "--check")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.maplibre.android.sdk)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.health.connect.client)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    robolectricSdk(libs.robolectric.android.all)
}

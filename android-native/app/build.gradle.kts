import java.net.URI
import java.util.Locale

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun resolveOption(propName: String, envName: String, fallback: String = ""): String {
    if (project.hasProperty(propName)) {
        val value = project.property(propName)?.toString()?.trim().orEmpty()
        if (value.isNotEmpty()) return value
    }
    val envVal = System.getenv(envName)?.trim().orEmpty()
    if (envVal.isNotEmpty()) return envVal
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

val configuredServerUrl = normalizeServerUrl(resolveOption("runnote.serverUrl", "RUNNOTE_SERVER_URL"))
val debugServerUrl = configuredServerUrl.ifEmpty { "http://10.0.2.2:8000" }
val releaseServerUrl = configuredServerUrl

validateServerUrl(debugServerUrl, allowLoopbackHttp = true)

android {
    namespace = "com.tingchieh.runnote"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tingchieh.runnote"
        minSdk = 29
        targetSdk = 36
        versionCode = 20702999
        versionName = "2.7.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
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
            all {
                it.systemProperty("runnote.repoRoot", rootProject.projectDir.parentFile.absolutePath)
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

gradle.taskGraph.whenReady {
    val buildingRelease = allTasks.any { task ->
        task.path.startsWith(":app:") &&
            task.name.lowercase(Locale.ROOT).contains("release") &&
            !task.name.lowercase(Locale.ROOT).contains("test")
    }
    if (buildingRelease) {
        validateServerUrl(releaseServerUrl, allowLoopbackHttp = false)
    }
}

val repoRootDir = rootProject.projectDir.parentFile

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

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}

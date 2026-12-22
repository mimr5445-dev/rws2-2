import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// ---------------------------------------------------------------------------
// App version — injected by CI (-PappVersionName / -PappVersionCode) so every
// build carries a unique, monotonically increasing version for in-app updates.
// ---------------------------------------------------------------------------
val defaultVersionName = "1.0.0"
val defaultVersionCode = 1_000_000 // 1.0.0  == major*1_000_000 + minor*1_000 + patch
val appVersionName = (findProperty("appVersionName") as String?) ?: defaultVersionName
val appVersionCode = (findProperty("appVersionCode") as String?)?.toIntOrNull() ?: defaultVersionCode

// ---------------------------------------------------------------------------
// Update center endpoints (overridable with -PupdateManifestUrl=...)
// ---------------------------------------------------------------------------
val repoSlug = (findProperty("rakanRepo") as String?) ?: "mimr5445-dev/rws2-2"
val updateManifestUrl = (findProperty("updateManifestUrl") as String?)
    ?: "https://github.com/$repoSlug/releases/latest/download/update.json"
val updateReleasesPage = "https://github.com/$repoSlug/releases"

// ---------------------------------------------------------------------------
// Release signing — the permanent key lives in the repository secrets and is
// materialised by CI as a keystore file + env vars. For local builds you can
// also drop a `keystore.properties` in the repo root (never commit it).
// ---------------------------------------------------------------------------
val keystoreProperties = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun secret(key: String, env: String): String? =
    (findProperty(key) as String?)
        ?: System.getenv(env)
        ?: keystoreProperties.getProperty(key)
        ?: keystoreProperties.getProperty(env)
        ?: null

val releaseStorePath = secret("rakan.storeFile", "RAKAN_KEYSTORE_FILE")
val releaseStorePassword = secret("rakan.storePassword", "RAKAN_KEYSTORE_PASSWORD")
val releaseKeyAlias = secret("rakan.keyAlias", "RAKAN_KEY_ALIAS")
val releaseKeyPassword = secret("rakan.keyPassword", "RAKAN_KEY_PASSWORD")
val releaseKeystoreFile = releaseStorePath?.let { file(it) }?.takeIf { it.exists() }
val hasReleaseSigning = releaseKeystoreFile != null &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "com.aistudio.rakanstudio"
    compileSdk = 36
    ndkVersion = "27.3.13750724"

    defaultConfig {
        applicationId = "com.aistudio.applet.czuiyy"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        vectorDrawables {
            useSupportLibrary = true
        }

        // ---- المحرك الأصلي C++ (OpenGL ES 3 + JNI) ----
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
                cppFlags += listOf("-std=c++17")
            }
        }

        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"$updateManifestUrl\"")
        buildConfigField("String", "RAKAN_REPO", "\"$repoSlug\"")
        buildConfigField("String", "UPDATE_RELEASES_PAGE", "\"$updateReleasesPage\"")
        buildConfigField("String", "APP_CHANNEL", "\"stable\"")
        buildConfigField("boolean", "SIGNED_WITH_RELEASE_KEY", hasReleaseSigning.toString())
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasReleaseSigning) {
            create("releaseConfig") {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debugConfig")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("releaseConfig")
                ?: signingConfigs.getByName("debugConfig")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.webkit)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
}

// Helpful one-liner for CI logs: which key will sign the release build.
tasks.register("printSigningInfo") {
    doLast {
        println("appVersionName=$appVersionName")
        println("appVersionCode=$appVersionCode")
        println("hasReleaseSigning=$hasReleaseSigning")
        println("keystore=${releaseKeystoreFile?.absolutePath ?: "none"}")
        println("keyAlias=${releaseKeyAlias ?: "none"}")
    }
}

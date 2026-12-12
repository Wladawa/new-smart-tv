import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

val localPropsFile = rootProject.file("local.properties")
val localProps = Properties().apply {
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { load(it) }
    }
}
fun cleanSecretProp(raw: String?, propName: String): String {
    val line = (raw ?: "").replace("\r", "").lines().lastOrNull { it.isNotBlank() }?.trim().orEmpty()
    val stripped = if (line.startsWith("$propName=", ignoreCase = true)) {
        line.substringAfter("=").trim()
    } else {
        line
    }
    return stripped.replace("\\", "\\\\").replace("\"", "\\\"")
}

val defaultGeminiApiKey = cleanSecretProp(
    localProps.getProperty("DEFAULT_GEMINI_API_KEY") ?: System.getenv("DEFAULT_GEMINI_API_KEY"),
    "DEFAULT_GEMINI_API_KEY"
)

val diagnosticsEndpointUrl = cleanSecretProp(
    localProps.getProperty("DIAGNOSTICS_ENDPOINT_URL") ?: System.getenv("DIAGNOSTICS_ENDPOINT_URL"),
    "DIAGNOSTICS_ENDPOINT_URL"
)

val diagnosticsAppSecret = cleanSecretProp(
    localProps.getProperty("DIAGNOSTICS_APP_SECRET") ?: System.getenv("DIAGNOSTICS_APP_SECRET"),
    "DIAGNOSTICS_APP_SECRET"
)

android {
    namespace = "com.example.smarttvtuner"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.smarttvtuner"
        minSdk = 23
        targetSdk = 34
        versionCode = 19
        versionName = "1.8.4"

        buildConfigField("String", "DEFAULT_GEMINI_API_KEY", "\"$defaultGeminiApiKey\"")
        buildConfigField("String", "DIAGNOSTICS_ENDPOINT_URL", "\"$diagnosticsEndpointUrl\"")
        buildConfigField("String", "DIAGNOSTICS_APP_SECRET", "\"$diagnosticsAppSecret\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                val storePath = keystoreProps.getProperty("storeFile", "")
                if (storePath.isNotBlank()) {
                    storeFile = rootProject.file(storePath)
                    storePassword = keystoreProps.getProperty("storePassword", "")
                    keyAlias = keystoreProps.getProperty("keyAlias", "")
                    keyPassword = keystoreProps.getProperty("keyPassword", "")
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/LICENSE*"
            excludes += "META-INF/NOTICE*"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.constraintlayout)

    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.tv.material)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.coil)
    implementation(libs.coil.compose)

    // AndroidX Media3 (ExoPlayer + HLS) для встроенного IPTV-плеера
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)

    // Встроенный микро-вебсервер для панели управления на телефоне
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    // Генератор QR-кода для быстрого входа с телефона
    implementation("com.google.zxing:core:3.5.3")
    // Чистый Kotlin ADB-клиент для подключения к ТВ (127.0.0.1:5555)
    implementation("dev.mobile:dadb:1.2.7")

    // JVM unit-тесты (проверяются облачным ИИ-агентом перед автовыпуском OTA)
    testImplementation("junit:junit:4.13.2")
}

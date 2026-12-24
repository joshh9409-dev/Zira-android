plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

android {
    namespace = "com.zira.assistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zira.assistant"
        minSdk = 26
        targetSdk = 35
        versionCode = 8
        versionName = "0.7-dev"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    val signingFile = System.getenv("ZIRA_SIGNING_FILE")
    val signingPassword = System.getenv("ZIRA_SIGNING_PASSWORD")
    val signingAlias = System.getenv("ZIRA_SIGNING_ALIAS")
    val signingKeyPassword = System.getenv("ZIRA_SIGNING_KEY_PASSWORD")
    if (listOf(signingFile, signingPassword, signingAlias, signingKeyPassword).all { !it.isNullOrBlank() }) {
        signingConfigs.create("ziraStable") {
            storeFile = file(signingFile!!)
            storePassword = signingPassword
            keyAlias = signingAlias
            keyPassword = signingKeyPassword
        }
        buildTypes.getByName("debug").signingConfig = signingConfigs.getByName("ziraStable")
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))

    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    implementation("com.google.android.filament:filament-android:1.57.1")
    implementation("com.google.android.filament:filament-utils-android:1.57.1")
    implementation("com.google.android.filament:gltfio-android:1.57.1")

    implementation("com.google.mediapipe:tasks-genai:0.10.25")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.google.mlkit:image-labeling:17.0.9")

    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

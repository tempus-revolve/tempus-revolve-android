import java.util.Properties

plugins {
    id("com.android.application") version "9.4.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.10"
}

val mapsApiKey = Properties().apply {
    val localProperties = rootProject.file("local.properties")
    if (localProperties.isFile) localProperties.inputStream().use { load(it) }
}.getProperty("MAPS_API_KEY").orEmpty().trim()

android {
    namespace = "com.tempusrevolve.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.tempusrevolve.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 21
        versionName = "0.1.20"
        manifestPlaceholders["mapsApiKey"] = mapsApiKey
        buildConfigField("boolean", "HAS_MAPS_API_KEY", mapsApiKey.isNotEmpty().toString())
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        noCompress += listOf("glb", "filamat", "ktx")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.02.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.maps.android:maps-compose:8.4.0")
    implementation("io.github.sceneview:arsceneview:4.76.0")
    constraints {
        implementation("androidx.fragment:fragment:1.9.1") {
            because("The Maps SDK brings in an older Fragment version incompatible with Activity Result APIs.")
        }
    }
    testImplementation("junit:junit:4.13.2")
}

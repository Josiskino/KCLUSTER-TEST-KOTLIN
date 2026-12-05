plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services") apply false
}

if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
}

val syncServerUrl = providers.gradleProperty("fieldOps.serverUrl").orElse("").get()
require(syncServerUrl.matches(Regex("[A-Za-z0-9:/._-]*"))) { "Invalid FieldOps server URL" }

val demoInstance = providers.gradleProperty("fieldOps.demoInstance").orElse("").get()
require(demoInstance.matches(Regex("([a-z][a-z0-9_]*)?"))) { "Invalid FieldOps demo instance" }

val mapsApiKey = providers.fileContents(rootProject.layout.projectDirectory.file(".env")).asText
    .map { contents ->
        contents.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.substringBefore('=').trim() == "GOOGLE_MAPS_API_KEY" }
            ?.substringAfter('=')
            ?.trim()
            ?.trim('"', '\'')
            .orEmpty()
    }
    .orElse("")
    .get()
require(mapsApiKey.isEmpty() || mapsApiKey.matches(Regex("AIza[A-Za-z0-9_-]{35}"))) {
    "Invalid Google Maps Android SDK key in .env"
}

android {
    namespace = "com.josiskino.fieldops"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.josiskino.fieldops"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        manifestPlaceholders["googleMapsApiKey"] = mapsApiKey
        buildConfigField("boolean", "GOOGLE_MAPS_CONFIGURED", mapsApiKey.isNotEmpty().toString())
        buildConfigField("String", "SYNC_SERVER_URL", "\"$syncServerUrl\"")
    }
    buildTypes {
        debug {
            applicationIdSuffix = when {
                demoInstance.isNotEmpty() -> "." + demoInstance
                syncServerUrl.isNotEmpty() -> ".shared"
                else -> null
            }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.ui:ui:1.10.6")
    implementation("androidx.compose.foundation:foundation:1.10.6")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("io.insert-koin:koin-android:4.1.1")
    implementation("com.google.maps.android:maps-compose:6.12.0")
    implementation("androidx.camera:camera-camera2:1.5.3")
    implementation("androidx.camera:camera-lifecycle:1.5.3")
    implementation("androidx.camera:camera-view:1.5.3")
    implementation("com.google.firebase:firebase-messaging:25.1.3")
    testImplementation(kotlin("test-junit"))
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    buildFeatures { buildConfig = true }
    namespace = "com.forkedlab.skysurf"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.forkedlab.skysurf"
        minSdk = 30
        targetSdk = 35
        versionCode = 2
        versionName = "0.2"
        // The built-in voice ships arm64 native libraries. Other phones use the Android voice.
        ndk { abiFilters += "arm64-v8a" }
    }
    buildTypes {
        getByName("debug") { buildConfigField("boolean", "TESTS", "true") }
        getByName("release") { buildConfigField("boolean", "TESTS", "false") }
        // The test build at full speed: Android runs a debuggable app without optimizing it.
        create("demo") { initWith(getByName("debug")); isDebuggable = false; buildConfigField("boolean", "TESTS", "true"); matchingFallbacks += "debug" }
    }
    sourceSets { getByName("demo") { java.srcDir("src/debug/java"); manifest.srcFile("src/debug/AndroidManifest.xml") } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { checkReleaseBuilds = false }
}
dependencies {
    implementation("com.github.k2-fsa.sherpa-onnx:sherpa-onnx:v1.13.8")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

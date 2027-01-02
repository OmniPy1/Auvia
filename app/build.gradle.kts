plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val candidateBuild = providers.gradleProperty("auviaCandidate").orNull == "true"
val personalBuild = providers.gradleProperty("auviaPersonal").orNull == "true"
require(!(candidateBuild && personalBuild)) { "Candidate and personal identities are mutually exclusive" }
// Each CI attempt uses a fresh test signer. Keep prior installations intact.
val testRun = providers.environmentVariable("GITHUB_RUN_ID").orNull
val testAttempt = providers.environmentVariable("GITHUB_RUN_ATTEMPT").orNull
val testIdentity = if (candidateBuild && (testRun != null || testAttempt != null)) {
    require(testRun != null && testRun.matches(Regex("[1-9][0-9]*")))
    require(testAttempt != null && testAttempt.matches(Regex("[1-9][0-9]{0,5}")))
    requireNotNull(testRun) + requireNotNull(testAttempt).padStart(6, '0')
} else "262"
val ownerStore = System.getenv("AUVIA_RELEASE_STORE")
android {
    // Compose layout tests launch an empty activity in the target process.
    if (candidateBuild) sourceSets.getByName("release").manifest.srcFile("src/candidate/AndroidManifest.xml")
    sourceSets.getByName("main").assets.srcDir("build/personal-voice/assets")
    androidResources { noCompress += "onnx" }
    namespace = "dev.auvia"
    ndkVersion = "28.2.13676358"
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.auvia"
        minSdk = 26
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_static"; targets += "auvia_local" } }
        if (candidateBuild) testInstrumentationRunnerArguments["auviaVoicePack"] = "1"
        testInstrumentationRunner = "dev.auvia.AuviaTestRunner"
        targetSdk = 35
        versionCode = 59
        versionName = "0.28.0"
        manifestPlaceholders["auviaLabel"] = when {
            candidateBuild -> "Auvia Test ${testRun?.takeLast(6) ?: "local"}-${testAttempt ?: "1"}"
            personalBuild -> "Auvia Personal"
            else -> "@string/app_name"
        }
    }
    if (candidateBuild) {
        signingConfigs.create("privateCandidate") {
            storeFile = file(requireNotNull(System.getenv("AUVIA_TEST_STORE")))
            storePassword = requireNotNull(System.getenv("AUVIA_TEST_PASSWORD"))
            keyAlias = "auvia-candidate"
            keyPassword = storePassword
        }
        testBuildType = "release"
    } else if (!ownerStore.isNullOrBlank()) {
        signingConfigs.create("owner") {
            storeFile = file(requireNotNull(ownerStore))
            storePassword = requireNotNull(System.getenv("AUVIA_RELEASE_STORE_PASSWORD"))
            keyAlias = requireNotNull(System.getenv("AUVIA_RELEASE_ALIAS"))
            keyPassword = requireNotNull(System.getenv("AUVIA_RELEASE_KEY_PASSWORD"))
        }
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        getByName("release") {
            isDebuggable = false
            if (candidateBuild) {
                applicationIdSuffix = ".candidate$testIdentity"
                signingConfig = signingConfigs.getByName("privateCandidate")
            } else {
                if (personalBuild) applicationIdSuffix = ".personal"
                if (!ownerStore.isNullOrBlank()) signingConfig = signingConfigs.getByName("owner")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(files("build/personal-voice/speech.aar"))
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.05.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    implementation(project(":core"))
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.24.3")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

apply(from = rootProject.file("gradle/inventory.gradle"))

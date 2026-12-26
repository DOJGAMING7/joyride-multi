plugins { id("com.android.application") }

android {
    namespace = "inc.fun.joyride"
    compileSdk = 37
    // F-Droid requires the APK signature block to omit Play dependency metadata.
    dependenciesInfo { includeInApk = false }
    // Package native libraries unchanged so builds match with or without the NDK.
    packaging.jniLibs.keepDebugSymbols += "**/*.so"
    packaging.jniLibs.pickFirsts += "**/libc++_shared.so"
    // The on-phone engine only runs on ARM phones. Leave its large x86 copy out of the APK.
    packaging.jniLibs.excludes += listOf("**/x86_64/liblitert*.so", "**/x86_64/libLiteRt*.so")
    defaultConfig {
        // A separate ID installs next to the original app, which has a different signature.
        applicationId = "inc.fun.joyride.multi"
        minSdk = 26
        targetSdk = 37
        versionCode = 31
        versionName = "0.3.1"
        // x86_64 covers emulators and Chromebooks.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    sourceSets.named("main") {
        java.directories.add("../kernel/service/src")
        kotlin.directories.add("../kernel/service/src")
        assets.directories.add("../kernel/runtime")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    val releaseStore = providers.environmentVariable("SKYDROID_STORE").orNull
    if (releaseStore != null) {
        signingConfigs.create("prototype") {
            storeFile = file(releaseStore)
            storePassword = providers.environmentVariable("SKYDROID_PASSWORD").get()
            keyAlias = "skydroid"
            keyPassword = storePassword
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a key, sign with the local debug key so the APK can still be installed.
            signingConfig = signingConfigs.getByName(if (releaseStore != null) "prototype" else "debug")
        }
        debug { applicationIdSuffix = ".debug" }
    }
    // CI runs lint in its own job. It must not stop an APK that compiles.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.activity:activity:1.13.0")
    implementation("androidx.browser:browser:1.10.0")
    // Runs Gemma inside the app. Same version as Google's AI Edge Gallery.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    implementation("io.github.dokar3:quickjs-kt-android:1.0.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("io.github.webrtc-sdk:android:150.7871.10")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}

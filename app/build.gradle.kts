plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.guberdev.codexusage"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.kjt7942.codexusage"
        minSdk = 26
        targetSdk = 36
        versionCode = 31
        versionName = "0.1.30"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val keystorePath = providers.environmentVariable("CODEX_USAGE_KEYSTORE_PATH").orNull
    val stableSigning = if (!keystorePath.isNullOrBlank()) {
        signingConfigs.create("stable") {
            storeFile = file(keystorePath)
            storePassword = providers.environmentVariable("CODEX_USAGE_KEYSTORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("CODEX_USAGE_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("CODEX_USAGE_KEY_PASSWORD").get()
        }
    } else {
        null
    }

    buildTypes {
        debug {
            // Sign debug APKs with the same stable key as releases so they install as updates.
            if (stableSigning != null) signingConfig = stableSigning
        }
        release {
            isMinifyEnabled = true
            if (stableSigning != null) signingConfig = stableSigning
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260719")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

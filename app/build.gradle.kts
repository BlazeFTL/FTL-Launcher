import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val versionProps = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}
val optimize = !providers.gradleProperty("optimize").orNull.equals("false", ignoreCase = true)

android {
    namespace = "com.spark.clone"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.blazeftl.launcher3"
        minSdk = 26
        targetSdk = 34
        versionCode = versionProps.getProperty("VERSION_CODE").trim().toInt()
        versionName = versionProps.getProperty("VERSION_NAME").trim()
    }

    signingConfigs {
        create("release") {
            storeFile = file("spark.jks")
            storePassword = "sparkclone"
            keyAlias = "spark"
            keyPassword = "sparkclone"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = optimize
            isShrinkResources = optimize
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }

    dependenciesInfo {
        includeInApk = !optimize
        includeInBundle = !optimize
    }

    packaging {
        resources {
            if (optimize) {
                excludes += setOf(
                    "DebugProbesKt.bin",
                    "kotlin-tooling-metadata.json",
                    "kotlin/**",
                    "META-INF/*.kotlin_module",
                    "META-INF/*.version"
                )
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

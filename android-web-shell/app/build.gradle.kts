import java.util.Properties

plugins {
    id("com.android.application")
}

val releaseSigning = Properties()
val signingFile = rootProject.file("signing.properties")
if (signingFile.isFile) signingFile.inputStream().use { releaseSigning.load(it) }

android {
    namespace = "dev.gtnh.webshell"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.gtnh.webshell"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.1"
        testInstrumentationRunner = "dev.gtnh.webshell.ShellSmokeInstrumentation"
    }

    if (signingFile.isFile) {
        signingConfigs {
            create("distribution") {
                storeFile = rootProject.file(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (signingFile.isFile) signingConfig = signingConfigs.getByName("distribution")
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        buildConfig = true
    }
    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}

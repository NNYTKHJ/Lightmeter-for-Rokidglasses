import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// The release key lives in a properties file outside the repository, so it never
// travels with the source. Point ROKIDEV_KEYSTORE_PROPERTIES at that file to build a
// signed release; without it the release APK comes out unsigned.
val keystoreProperties = Properties().apply {
    val path = System.getenv("ROKIDEV_KEYSTORE_PROPERTIES")
        ?: File(System.getProperty("user.home"), "Documents/rokidev-backup/rokidev-signing/keystore.properties").path
    val file = File(path)
    if (file.isFile) file.inputStream().use { load(it) } else logger.warn("No keystore properties at $path; the release APK will be unsigned.")
}

android {
    namespace = "com.example.rokidev"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.rokidev"
        minSdk = 23
        targetSdk = 36
        versionCode = 9
        versionName = "1.8.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (keystoreProperties.getProperty("storeFile") != null) {
                storeFile = File(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
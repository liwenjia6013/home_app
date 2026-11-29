import java.util.Properties

plugins {
    id("com.android.application")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.home.assistant"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.home.assistant"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "2.4.1"
    }

    signingConfigs {
        create("release") {
            val store = localProps.getProperty("release.storeFile")
            if (store != null) {
                storeFile = rootProject.file(store)
                storePassword = localProps.getProperty("release.storePassword")
                keyAlias = localProps.getProperty("release.keyAlias")
                keyPassword = localProps.getProperty("release.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (localProps.getProperty("release.storeFile") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    lint {
        
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

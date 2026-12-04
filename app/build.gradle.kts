import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Signing details live in keystore.properties at the project root:
//   storeFile, storePassword, keyAlias, keyPassword
// Both build types are signed with this key: the device only accepts an update that is
// signed like the installed version.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.gkid.gkidshow"
    compileSdk = 35

    defaultConfig {
        // The application id is deliberate: the launcher's "英语绘本" tile starts
        // whatever package is called com.gkid.gkidshow (see README.md).
        applicationId = "com.gkid.gkidshow"
        minSdk = 26
        targetSdk = 27
        // Maximal on purpose: the launcher only starts the package while its installed
        // versionCode is not below the version in the launcher's app-store list.
        versionCode = Int.MAX_VALUE
        versionName = "1.4"
    }

    signingConfigs {
        // "project" is the key both build types share, see the comment on keystoreProperties above.
        register("project") {
            if (keystoreProperties.getProperty("storeFile") != null) {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("project")
        }
        debug {
            // Same package and same key as release on purpose: "Run" from Android Studio
            // then simply replaces the app on the speaker. That only works once install.sh
            // has put the release build in place; before that the package name is still held
            // by the vendor app, which has another signature.
            signingConfig = signingConfigs.getByName("project")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    lint {
        // Sideloaded onto an Android 8.1 speaker and never published: targetSdk stays at 27,
        // so the "Google Play requires API level 33+" check does not apply here.
        disable += "ExpiredTargetSdkVersion"
    }
}

afterEvaluate {
    listOf("packageRelease", "packageDebug").forEach { task ->
        tasks.named(task) {
            doFirst {
                if (keystoreProperties.getProperty("storeFile") == null) {
                    throw GradleException("keystore.properties is missing, cannot sign $task (see README.md)")
                }
            }
        }
    }
}

dependencies {
}

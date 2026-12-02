plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tarek.casioboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tarek.casioboard"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.3-floating"
    }

    // The release key never lives in this repository. GitHub Actions writes it from the repository
    // Secrets into a temporary file and passes its path and password here as environment variables.
    val keystorePath: String? = System.getenv("SIGNING_KEYSTORE_FILE")
    val keystorePassword: String? = System.getenv("SIGNING_PASSWORD")
    val canSign = !keystorePath.isNullOrBlank() && !keystorePassword.isNullOrBlank()

    signingConfigs {
        create("release") {
            if (canSign) {
                storeFile = file(keystorePath!!)
                storeType = "pkcs12"
                storePassword = keystorePassword
                keyAlias = "casioboard"
                keyPassword = keystorePassword
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (canSign) signingConfigs.getByName("release") else null
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets["main"].java.srcDirs("src/main/kotlin")

    // Compatibility check: fails the build if any code calls an Android API newer than minSdk (Android 8).
    lint {
        checkOnly += setOf("NewApi", "InlinedApi")
        checkDependencies = true
        abortOnError = true
        warningsAsErrors = true
        textReport = true
        textOutput = file("stdout")
    }
}

dependencies {
    implementation(project(":engine"))
    testImplementation("junit:junit:4.13.2")
}

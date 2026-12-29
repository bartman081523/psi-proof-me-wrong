import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val versionPropsFile = rootProject.file("version.properties")
val versionProps = Properties()
if (versionPropsFile.exists()) {
    versionPropsFile.inputStream().use { versionProps.load(it) }
}
val resolvedVersionName = (project.findProperty("versionName")
    ?: versionProps.getProperty("versionName")
    ?: "0.1.0").toString()
val resolvedVersionCode = (project.findProperty("versionCode")
    ?: versionProps.getProperty("versionCode")
    ?: "100").toString().toInt()

android {
    namespace = "com.psi.proofmewrong"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.psi.proofmewrong"
        minSdk = 28
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val envKeystoreFile = System.getenv("RELEASE_KEYSTORE_FILE")
    val hasEnvKeystore = !envKeystoreFile.isNullOrBlank()
    val hasKeystoreProps = keystorePropsFile.exists()

    signingConfigs {
        if (hasKeystoreProps || hasEnvKeystore) {
            create("release") {
                val props = Properties()
                if (hasKeystoreProps) {
                    keystorePropsFile.inputStream().use { props.load(it) }
                }
                storeFile = file(if (hasEnvKeystore) envKeystoreFile!! else props.getProperty("storeFile"))
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD") ?: props.getProperty("storePassword")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: props.getProperty("keyAlias")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasKeystoreProps || hasEnvKeystore) {
                signingConfig = signingConfigs.getByName("release")
            } else if (System.getenv("ALLOW_DEBUG_SIGNING") == "true") {
                signingConfig = signingConfigs.getByName("debug")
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
}

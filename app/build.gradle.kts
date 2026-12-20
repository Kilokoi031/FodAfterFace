plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.kilokoi.fodafterface"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.kilokoi.fodafterface"
        minSdk = 35
        targetSdk = 37
        versionCode = 11
        versionName = "1.3.6"
    }

    signingConfigs {
        // The release keystore is deliberately NOT committed (see .gitignore) — a private
        // signing key must never live in a public repo. When it is absent, fall back to
        // the debug key so a fresh clone still builds an installable APK.
        if (file("fodafterface.jks").exists()) {
            create("release") {
                storeFile = file("fodafterface.jks")
                storePassword = "fodafterface"
                keyAlias = "fodafterface"
                keyPassword = "fodafterface"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += setOf("META-INF/*.version", "META-INF/*.kotlin_module")
        }
    }
}

dependencies {
    // Modern Xposed API (LSPosed). Provided by the framework at runtime; never bundled.
    compileOnly("io.github.libxposed:api:102.0.0")

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.core.ktx)

    implementation(libs.miuix.core)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.material)
    implementation(libs.miuix.icons.symbol)
    implementation(libs.miuix.preference)
}

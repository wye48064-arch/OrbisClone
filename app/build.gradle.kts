plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.wye.orbis"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.wye.orbis"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        create("orbis") {
            storeFile = rootProject.file("keystore/orbis-debug.jks")
            storePassword = "orbis-debug-2026"
            keyAlias = "orbis"
            keyPassword = "orbis-debug-2026"
        }
    }

    buildTypes {
        debug {
            // 固定调试签名，CI 每次打出来的包签名一致，可直接覆盖安装
            signingConfig = signingConfigs.getByName("orbis")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("orbis")
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kyant.backdrop)
    implementation(libs.kyant.shapes)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
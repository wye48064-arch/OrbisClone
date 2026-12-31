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
        manifestPlaceholders["appAuthRedirectScheme"] = "com.wye.orbis.music"
        applicationId = "com.wye.orbis"
        // Glasmio（MeiloX 同款液态玻璃框架）要求 API 31+，安卓 12 起可装
        minSdk = 31
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        ndk {
            // 只保留 arm64-v8a，其他架构的原生库（Glasmio 的 .so 等）不打进包
            abiFilters += "arm64-v8a"
        }
    }

    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }

    packaging {
        jniLibs.useLegacyPackaging = true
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
            // CI 出包用 release：R8 压缩代码 + 剔除未用资源，签名仍用 orbis，可直接覆盖旧包安装
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("orbis")
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { testTask ->
            testTask.maxHeapSize = "4g"
            // JDK 17/21 模块强封装下 Robolectric ShadowVMRuntime 访问 DirectByteBuffer.address() 需要打开 java.nio 等包
            testTask.jvmArgs(
                "--add-opens=java.base/java.lang=ALL-UNNAMED",
                "--add-opens=java.base/java.nio=ALL-UNNAMED",
                "--add-opens=java.base/java.util=ALL-UNNAMED",
            )
            // 本地可选代理：设置环境变量 ORBIS_TEST_PROXY=127.0.0.1:7890 时透传给测试 JVM（含 Robolectric 下载 android-all）。
            // CI 环境不设置该变量，测试 JVM 直连 Maven Central，绝不写死本地代理。
            val proxy = System.getenv("ORBIS_TEST_PROXY").orEmpty()
            if (proxy.isNotBlank() && proxy.contains(":")) {
                val host = proxy.substringBefore(":")
                val port = proxy.substringAfter(":")
                testTask.jvmArgs(
                    "-Dhttp.proxyHost=$host",
                    "-Dhttp.proxyPort=$port",
                    "-Dhttps.proxyHost=$host",
                    "-Dhttps.proxyPort=$port",
                )
            }
        }
    }
}

dependencies {
    implementation(project(":source-netease"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.glasmio.scaffold)
    implementation("net.openid:appauth:0.11.1")
    implementation("com.google.zxing:core:3.5.3")
    // 影库：TMDB 接口 / 图片 / 本地存储 / 播放器
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.logging)
    implementation(libs.coil.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
    // 音库后台播放：MediaSessionService 通知栏 / 锁屏控制
    implementation(libs.androidx.media3.session)
    // MeiloX .meisource 插件体系：QuickJS 隔离沙箱 / WebKit MultiProfile / 网易云原生 SDK / URS SM4
    implementation("io.github.dokar3:quickjs-kt:1.1.4")
    implementation("androidx.media3:media3-datasource-okhttp:1.8.0")
    implementation("com.github.luben:zstd-jni:1.6.0-3")
    implementation("com.jakewharton.timber:timber:5.0.1")
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.11.0") {
        exclude(group = "com.google.guava", module = "guava")
    }
    implementation("com.google.guava:guava:33.4.0-android")
    debugImplementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

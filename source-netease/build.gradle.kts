plugins { id("com.android.library") }

android {
    namespace = "com.wye.netease"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 31 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.okhttp.core)
    implementation(libs.retrofit.gson)
}

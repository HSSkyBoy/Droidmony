// Shizuku-API 13.1.6 from HSSkyBoy/Shizuku-API (commit c2bc39243b7aa60704658aa452ab30bd40bea8d4),
// based on RikkaApps/Shizuku-API (MIT; BridgeConstants.java GPL-3.0-or-later).
// Built from source because 13.1.6 has not been published to Maven Central (which stops at 13.1.5).
plugins { id("com.android.library") }
android {
    namespace = "rikka.shizuku.provider"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        minSdk = 31
        consumerProguardFiles("consumer-rules.pro")
    }
    buildFeatures { aidl = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("androidx.annotation:annotation:1.10.0")
    implementation("androidx.core:core:1.19.0")
}

// Upstream RikkaApps/Shizuku-API 13.1.6 (commit 5ab1d6f844ca6d24fff691bdaa3bc44c308ce1ca), MIT-licensed.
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
}

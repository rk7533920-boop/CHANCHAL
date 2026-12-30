plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "app.safety"
    compileSdk = 34
    defaultConfig { applicationId = "app.safety"; minSdk = 30; targetSdk = 34; versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0); versionName = "3.0" }
    // same key every build, so updates keep the saved setup
    signingConfigs { getByName("debug") { storeFile = file("love.keystore"); storeType = "PKCS12"
        storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

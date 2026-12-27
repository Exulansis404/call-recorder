plugins { id("com.android.application") }
android {
    namespace = "sim"
    compileSdk = 36
    defaultConfig { applicationId = "com.whatsapp"; minSdk = 26; targetSdk = 34; versionCode = 1; versionName = "1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.mustafadroid.saat"
    compileSdk = 36
    defaultConfig {
        // Telefondakiyle aynı kimlik: ileride Google'ın saat haberleşmesi eklenirse gerekir.
        applicationId = "com.mustafadroid.app"
        minSdk = 30
        targetSdk = 34
        versionCode = 10
        versionName = "0.10.0"
    }
    sourceSets["main"].kotlin.directories.add("../ortak")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { disable += setOf("SetTextI18n", "UseKtx") }
}

dependencies { implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0") }

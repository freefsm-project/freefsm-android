plugins {
    id("com.android.application") version "9.5.3"
}

android {
    namespace = "org.freefsm.proof.g3"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"
    defaultConfig {
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "1"
    }
}

dependencies {
    implementation("androidx.work:work-runtime:2.12.0")
}

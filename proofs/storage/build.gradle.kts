plugins {
    id("com.android.application") version "9.5.3"
    id("com.google.devtools.ksp") version "2.3.16"
}

android {
    namespace = "org.freefsm.proof.storage"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"
    defaultConfig {
        minSdk = 31
        targetSdk = 37
    }
    flavorDimensions += "generation"
    productFlavors {
        create("baseline") {
            dimension = "generation"
            versionCode = 1
        }
        create("upgrade") {
            dimension = "generation"
            versionCode = 2
        }
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.enable = false }
}

dependencies {
    implementation("androidx.room:room-runtime:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("net.zetetic:sqlcipher-android:4.22.0")
}

plugins {
    id("com.android.application") version "9.5.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("com.google.devtools.ksp") version "2.3.16"
}

ksp { arg("room.schemaLocation", file("schemas").absolutePath) }

android {
    namespace = "org.freefsm.android"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "org.freefsm.android"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["appClass"] = ".FreeFsmApplication"
    }

    buildTypes {
        debug {
            applicationIdSuffix = if (providers.gradleProperty("schedulingCheck").isPresent) {
                manifestPlaceholders["appClass"] = ".SchedulingFixture"
                ".debug.scheduling"
            } else if (providers.gradleProperty("recordsCheck").isPresent) {
                ".debug.records"
            } else {
                ".debug"
            }
        }
    }

    if (providers.gradleProperty("schedulingCheck").isPresent) {
        sourceSets["debug"].kotlin.srcDir("src/schedulingCheck/java")
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("androidx.room:room-runtime:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("net.zetetic:sqlcipher-android:4.22.0")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

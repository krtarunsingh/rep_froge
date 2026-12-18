plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val releaseKeystore = providers.environmentVariable("REPFORGE_SIGNING_STORE")
val releasePassphrase = providers.environmentVariable("REPFORGE_SIGNING_PASSWORD")

android {
    namespace = "com.tarunsingh.repforge"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tarunsingh.repforge"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    signingConfigs {
        if (releaseKeystore.isPresent || releasePassphrase.isPresent) {
            require(releaseKeystore.isPresent && releasePassphrase.isPresent) {
                "Set both REPFORGE_SIGNING_STORE and REPFORGE_SIGNING_PASSWORD."
            }
            create("personalRelease") {
                storeFile = file(releaseKeystore.get())
                storeType = "PKCS12"
                storePassword = releasePassphrase.get()
                keyAlias = "repforge"
                keyPassword = releasePassphrase.get()
            }
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("personalRelease")
            optimization { enable = true }
            proguardFiles("proguard-rules.pro")
        }
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("com.google.code.gson:gson:2.15.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

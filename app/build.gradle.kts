plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "world.dmc.worker"
    compileSdk = 35
    defaultConfig {
        applicationId = "world.dmc.worker"
        minSdk = 28
        targetSdk = 35
        versionCode = 5
        versionName = "0.3.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}
dependencies {\n    implementation("androidx.work:work-runtime-ktx:2.10.0")\n    testImplementation("junit:junit:4.13.2")\n}

plugins {
    id("com.android.application")
}

android {
    namespace = "ai.openskydive.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "ai.openskydive.android"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.5-android-preview"
    }
}

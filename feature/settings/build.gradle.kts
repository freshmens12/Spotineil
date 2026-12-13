plugins {
    alias(libs.plugins.spotineil.android.feature)
}

android {
    namespace = "com.spotineil.feature.settings"
}

dependencies {
    implementation(libs.reorderable)
}

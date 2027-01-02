plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
}

android {
    namespace = "id.azavern.backupcenter"
    compileSdk = 37
    defaultConfig {
        applicationId = namespace
        minSdk = 31
        targetSdk = 37
        versionCode = 12
        versionName = "0.8.0-beta.1"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        forEach {
            it.isMinifyEnabled = true
            it.isShrinkResources = true
            it.proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    androidResources { localeFilters += "in" }
    packaging.dex.useLegacyPackaging = true
}

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.outputs.forEach { it.versionName.set("0.8.0-debug") }
    }
}

dependencies {
    implementation(libs.activity)
    implementation(libs.ui)
    implementation(libs.foundation)
    implementation(libs.material)
    implementation(libs.runtime)
    implementation(libs.viewmodel)
    implementation(libs.coroutines)
    implementation(libs.googleAuth)
    testImplementation(libs.junit)
    testImplementation(libs.json)
}

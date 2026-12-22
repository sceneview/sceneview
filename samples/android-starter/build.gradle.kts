// The smallest SceneView app: one screen, one glTF model, orbit camera.
//
// Inside this repository it builds against the SDK sources (`project(":sceneview")`), so CI
// compiles it on every SDK change. In your own project, depend on the published artifact
// instead, at the version shown in the repository README:
//
//     implementation("io.github.sceneview:sceneview:<version>")
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.sceneview.sample.starter"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.sceneview.sample.starter"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21
    }
}

dependencies {
    implementation(project(":sceneview"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
}

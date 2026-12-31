plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.sceneview.sample.print"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.github.sceneview.sample.print"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures { compose = true }
    sourceSets.getByName("test").resources.srcDir("src/main/assets")
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21
    }
}

val sv: String by project
val bom: String by project
val activity: String by project

dependencies {
    implementation("io.github.sceneview:arsceneview:$sv")
    implementation(platform("androidx.compose:compose-bom:$bom"))
    implementation("androidx.activity:activity-compose:$activity")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}

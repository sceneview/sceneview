plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

// Stamp the reader with the same release as the viewer, even on a host that ignores ?v=.
version = providers.gradleProperty("VERSION_NAME").get()

// A separate executable lets the Kotlin linker drop the mesh readers from the viewer.
kotlin {
    js(IR) {
        outputModuleName.set("sceneview-mesh")
        browser {
            commonWebpackConfig {
                outputFileName = "sceneview-mesh.mjs"
            }
        }
        binaries.executable()
    }
    sourceSets {
        jsMain.dependencies {
            implementation(project(":sceneview-core"))
        }
    }
}

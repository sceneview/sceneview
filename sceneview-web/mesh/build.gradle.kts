plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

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

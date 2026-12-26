import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    // AGP 9: a KMP module's Android target comes from this plugin, not
    // `com.android.library` (which AGP 9 refuses to apply next to the KMP plugin).
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.publish)
}

// ── sceneview-compose ────────────────────────────────────────────────────────
// A thin Compose Multiplatform façade over the per-platform renderers. One API,
// several renderers: Android delegates to the Filament `SceneView { }`, iOS to
// RealityKit through SceneViewSwift, desktop to filament-kmp on Maven (JNI, JDK 21+;
// see docs/docs/desktop-filament.md).
//
// Scope is the VIEWER SUBSET only — see docs/docs/compose-multiplatform.md and
// this module's README. AR, materials and post-processing stay platform-native.
//
// Guardrail: no renderer type may appear in the public API. `explicitApi()` plus
// the committed `.api` dump (binary-compatibility-validator, configured in the
// root build) make a violation a reviewable diff rather than a silent leak.
kotlin {
    explicitApi()
    // JDK 21 for both JVM targets. Android emits JVM 21 bytecode because it inlines from
    // `:sceneview`, built for JVM 21. Desktop could go lower as far as filament-kmp is
    // concerned (its JNI binding, 0.7.0+, is JDK 17 bytecode — #4423), but this module
    // exposes `dev.romainguy:kotlin-math` as `api`, and kotlin-math 1.7.0+ ships JDK 21
    // bytecode: a JDK 17 runtime throws UnsupportedClassVersionError on `Float3`. So 21
    // is the real desktop floor until kotlin-math ships a lower JVM target.
    jvmToolchain(21)

    // Replaces `androidTarget()` and the separate `android { }` block; publishes one release AAR.
    androidLibrary {
        namespace = "io.github.sceneview.compose"
        compileSdk = 37
        minSdk = 24
        withHostTest {}

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    // No `iosX64` (Intel simulator): Compose Multiplatform publishes no such variant, so declaring
    // it fails dependency resolution. `sceneview-core` has no Compose dependency and keeps it.
    iosArm64()
    iosSimulatorArm64()

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            // `api`, because these ARE the public surface: `SceneViewer` takes an
            // `androidx.compose.ui.Modifier` and, being @Composable, carries an
            // `androidx.compose.runtime.Composer` in its compiled signature. Declaring
            // them `implementation` would publish them at `runtime` scope only, so the
            // POM would understate what a consumer needs to compile against. (This is
            // the mirror image of the `api` hazard documented for `:sceneview` below —
            // there the type is an implementation detail, here it is the contract.)
            api(compose.runtime)
            api(compose.ui)

            // Gestures and the iOS notice; never in a public signature.
            implementation(compose.foundation)

            // Portable math (Position / Rotation / Direction) shared with the
            // Android and Apple APIs, so a value written against one reads the
            // same here.
            api(libs.kotlin.math)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        getByName("androidHostTest").dependencies {
            implementation(libs.robolectric)
            implementation(libs.kotlin.coroutines.test)
        }

        // JVM family only: `HttpURLConnection` and the orbit math. iOS cannot see this set.
        val androidAndDesktopMain = create("androidAndDesktopMain") {
            dependsOn(commonMain.get())
        }

        getByName("desktopMain") {
            dependsOn(androidAndDesktopMain)
            dependencies {
                // filament-compose already exports gltfio. Keep a single renderer dependency
                // off consumer compile classpaths and let the consuming JVM select its JNI
                // runtime. Pinning the publisher's OS/CPU would break other hosts (#5815).
                implementation(libs.filament.kmp.compose)
            }
        }

        getByName("androidMain") {
            dependsOn(androidAndDesktopMain)
            dependencies {
                // The Android actual delegates to the existing Filament renderer.
                // Nothing in `sceneview` changes: this module only consumes it.
                //
                // `implementation`, NEVER `api`: an `api` dependency puts the whole
                // io.github.sceneview.* + com.google.android.filament.* surface on every
                // Android consumer's compile classpath at `compile` scope in the POM. That
                // is exactly the renderer leak this module's guardrail forbids, through a
                // channel binary-compatibility-validator cannot see — it dumps declarations,
                // not dependency scopes. It is also a one-way door: narrowing `api` to
                // `implementation` after publishing is a source-breaking change.
                implementation(project(":sceneview"))
            }
        }
    }
}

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

    // AGP 9's KMP Android target. It replaces `androidTarget()` + the separate
    // `android { }` block: namespace / compileSdk / minSdk are declared here, and
    // the target publishes a single release AAR (so the old
    // `publishLibraryVariants("release")` is both unnecessary and unavailable).
    androidLibrary {
        namespace = "io.github.sceneview.compose"
        compileSdk = 37
        minSdk = 24

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    // Desktop/JVM. Filament via filament-kmp's JNI binding — JDK 21+ at compile and run
    // (see the toolchain note above for why 21 and not 17).
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    // Device + Apple-silicon simulator only. `iosX64` (the Intel simulator) is
    // deliberately absent: Compose Multiplatform publishes no iosX64 variant, so
    // declaring it fails dependency resolution for every Compose artifact. Still
    // true at 1.12.0 — `org.jetbrains.compose.ui:ui:1.12.0`'s Gradle module
    // metadata lists iosArm64 and iosSimulatorArm64 only. `sceneview-core` still
    // targets iosX64 because it has no Compose dependency — not inconsistent.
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

            // Stays `implementation`: used only by the internal placeholder composable,
            // never in a public signature.
            implementation(compose.foundation)

            // Portable math (Position / Rotation / Direction) shared with the
            // Android and Apple APIs, so a value written against one reads the
            // same here.
            api(libs.kotlin.math)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        // JVM family only — model downloads and the shared orbit math. iOS cannot
        // see this set. Both androidMain and desktopMain compile it into their target.
        // `create` / `getByName` rather than the `by creating` / `by getting`
        // delegates: Gradle 9.6 deprecated those Kotlin-DSL property delegates.
        val androidAndDesktopMain = create("androidAndDesktopMain") {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.okhttp)
            }
        }

        getByName("desktopMain") {
            dependsOn(androidAndDesktopMain)
            dependencies {
                implementation(libs.kotlinx.serialization.json)
                // Renderer only — never `api`. Same guardrail as androidMain.
                implementation(libs.filament.kmp.compose)
                implementation(libs.filament.kmp.gltfio)
            }
        }

        getByName("androidMain") {
            dependsOn(androidAndDesktopMain)
        }

        androidMain.dependencies {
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

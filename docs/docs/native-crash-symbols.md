---
title: Native crash symbols on Android — why Play Console shows bare addresses
description: "Why native crashes in libfilament-jni.so and libarcore_sdk_c.so stay unsymbolicated in Play Console, what debugSymbolLevel can and cannot do, and what to keep from a crash report."
---

# Native crash symbols on Android

Play Console shows native crashes in `libfilament-jni.so` or `libarcore_sdk_c.so`
as bare addresses, and may warn that your bundle has no native debug symbols. The
libraries are published without them, by Filament, ARCore and AndroidX, so no setting
in your app brings them back. The warning does not block a release.

What you can still do is [below](#what-app-developers-can-do-today). The request is
tracked in [issue #4839](https://github.com/sceneview/sceneview/issues/4839).

## What SceneView 4.82.1 ships

The published `sceneview` (4,406,182 bytes) and `arsceneview` (1,953,632 bytes)
AARs contain zero shared libraries. SceneView declares Filament and ARCore as
transitive Maven dependencies. It compiles Kotlin/Java and Filament materials,
and does not build the Android Filament JNI libraries.

The following inventory accounts for the 24 binaries in a typical four-ABI
AR application. The first 20 are direct native dependencies of SceneView.
AndroidX graphics is another possible native dependency of the application.

| Artifact | Shared library (one per ABI) | Version |
| --- | --- | --- |
| `com.google.android.filament:filament-android` | `libfilament-jni.so` | 1.77.3 |
| `com.google.android.filament:gltfio-android` | `libgltfio-jni.so` | 1.77.3 |
| `com.google.android.filament:filament-utils-android` | `libfilament-utils-jni.so` | 1.77.3 |
| `com.google.ar:core` | `libarcore_sdk_c.so` | 1.57.0 |
| `com.google.ar:core` | `libarcore_sdk_jni.so` | 1.57.0 |
| `androidx.graphics:graphics-path` | `libandroidx.graphics.path.so` | 1.0.1 (inspected artifact) |

Inspection of the published Filament AARs and cached ARCore and graphics-path
AARs found neither `.symtab` nor DWARF sections in **all 24 ELF files** (arm64-v8a,
armeabi-v7a, x86, x86_64). An application's actual resolved versions, ABI filters
and other dependencies may vary.

## Availability of Filament symbols

The three [Filament 1.77.3 release AARs](https://github.com/google/filament/releases/tag/v1.77.3)
are byte-for-byte identical to their corresponding [Maven Central AARs](https://repo.maven.apache.org/maven2/com/google/android/filament/).
No debug-symbol classifier is listed for any of the three Maven artifacts.
The release's Android native tarball contains static archives and headers,
with zero shared libraries. The [release workflow](https://github.com/google/filament/blob/v1.77.3/.github/workflows/release.yml)
publishes AARs, a sample APK and the native tarball for Android. No matching
public debug-symbol package was found.

For example, the GNU build IDs of the shipped arm64-v8a Filament binaries
are identical in the Maven and GitHub release AARs:

| Library | GNU build ID |
| --- | --- |
| `libfilament-jni.so` | `fc2d7f424052f88b44e43eff8e0e292df566e2ca` |
| `libgltfio-jni.so` | `7dc6d4abbb24c9e2c5dbd2cb0a69bc1c5194cfed` |
| `libfilament-utils-jni.so` | `ca1a2c32aff11797411d6196ebc23d058add73f2` |

These IDs identify the stripped binaries. Static archives or a fresh build of
the same release tag cannot be assumed to have the linked JNI binaries' addresses
or build IDs.

## What app developers can do today

Enable symbol extraction in the **application** module for release builds
(Kotlin DSL):

```kotlin
android {
    buildTypes {
        release {
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
        }
    }
}
```

Use `FULL` for source locations when the native libraries actually include
DWARF. AGP automatically includes available symbols in an Android App Bundle.
Already-stripped dependencies cannot benefit from this setting.
See [Android's native symbol documentation](https://developer.android.com/build/include-native-symbols).

When reporting a Filament crash, keep the full native stack with relative PCs,
ABI, library build IDs, resolved Filament version, GPU and driver details.
The remaining dynamic symbols may help locate exported functions locally.

## What would enable automatic symbolication

Ask Filament to retain symbol tables in its release AARs or publish separate
symbols from the same link step. ARCore and AndroidX need equivalent support
from their respective publishers. If Filament cannot provide them, a future
SceneView distribution could build and ship its own symbol-bearing Filament JNI
libraries, with a matching Java API and material compiler. Those symbols would
apply to applications shipping those specific binaries.

Before adopting either route, build a release AAB using the symbol-bearing
dependencies. Inspect `BUNDLE-METADATA/com.android.tools.build.debugsymbols/`
and compare the symbol and packaged ELF build IDs for every ABI with
`llvm-readelf -n`. Verify function resolution for a real relative PC and measure
the dependency AAR, release APK and AAB sizes before and after the change.
This verification has not been performed for a replacement distribution.

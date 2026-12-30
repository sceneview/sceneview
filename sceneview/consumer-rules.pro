# Rules that every app using SceneView inherits. Keep only what is found by name at run time: a
# package-wide rule stops R8 from shrinking, optimizing and renaming that package in all these apps.
# tools/consumer-floor is the minified app that tries them (the `minified` part of nightly-ci.yml).

# ── Filament ─────────────────────────────────────────────────────────────────
# Filament's own rules keep the members it annotates with @UsedByNative. Its native code and
# Platform.java look up more than that, listed here from the sources of v1.77.3: every FindClass,
# GetMethodID, GetFieldID and Class.forName under android/.
#
# When Filament moves, the `consumer` check reads the new .so files and stops on a class, a field or a
# method that they name and R8 removed. It cannot see what native code reaches through an object it is
# given: look for new GetObjectClass() calls in the sources, and run the `minified` part of the nightly.

-keepclasseswithmembernames class com.google.android.filament.** {
    native <methods>;
}

# Platform.java: Class.forName(...).newInstance(). Without it, every surface is refused as invalid.
-keep class com.google.android.filament.AndroidPlatform { <init>(); }

# RenderableManager.cpp, LightManager.cpp, Renderer.cpp: read and written field by field.
-keep class com.google.android.filament.Box { <fields>; }
-keep class com.google.android.filament.LightManager$ShadowOptions { <fields>; }
-keep class com.google.android.filament.Renderer$FrameInfo { <fields>; }

# Material.cpp, Material.getParameters(): created in native code, enums read through values().
-keep class com.google.android.filament.Material$ParameterInfo { <init>(); <fields>; }
-keep class com.google.android.filament.Material$ParameterType { static **[] values(); }
-keep class com.google.android.filament.Material$SamplerType { static **[] values(); }
-keep class com.google.android.filament.Material$SubpassType { static **[] values(); }
-keep class com.google.android.filament.Material$Precision { static **[] values(); }

# AssetLoader.cpp calls the material provider back. The interface is annotated, its methods are not.
-keepclassmembers class com.google.android.filament.gltfio.MaterialProvider {
    *** createMaterialInstance(...);
    *** getMaterial(...);
    *** getMaterials();
    *** needsDummyData(int);
    *** destroyMaterials();
}
-keepclassmembers class * implements com.google.android.filament.gltfio.MaterialProvider {
    *** createMaterialInstance(...);
    *** getMaterial(...);
    *** getMaterials();
    *** needsDummyData(int);
    *** destroyMaterials();
}

# Scene.cpp, StreamHelper.cpp: looked up on the object that the app passes.
-keepclassmembers class com.google.android.filament.Scene$ForEachCallback { void accept(int); }
-keepclassmembers class * implements com.google.android.filament.Scene$ForEachCallback { void accept(int); }
-keepclassmembers class com.google.android.filament.Stream$Builder { long mNativeBuilder; }

# filament-utils: ImageDiff.cpp and AutomationEngine.cpp. SceneView does not use them, an app may.
-keep class com.google.android.filament.utils.ImageDiff$Result { <init>(); <fields>; }
-keep class com.google.android.filament.utils.ImageDiff$Result$Status { <fields>; }
-keepclassmembers class com.google.android.filament.utils.AutomationEngine$ViewerOptions { <fields>; }
-keepclassmembers class com.google.android.filament.utils.AutomationEngine$CameraSettings { <fields>; }

# ── SceneView ────────────────────────────────────────────────────────────────
# NodeAnimator animates the properties "x", "y", "z" and "w": Android's PropertyValuesHolder finds
# their accessors by name, and only logs a warning when they are gone. The node then stays still.
-keepclassmembers class dev.romainguy.kotlin.math.Float3 {
    float getX(); float getY(); float getZ();
    void setX(float); void setY(float); void setZ(float);
}
-keepclassmembers class dev.romainguy.kotlin.math.Quaternion {
    float getX(); float getY(); float getZ(); float getW();
    void setX(float); void setY(float); void setZ(float); void setW(float);
}

# Render-on-demand reads, once per Node class, whether the class overrides `isFrameActive`
# (#3724). Renaming the getter does not break anything — the lookup then falls back to asking
# every node of that class in full — but keeping the name keeps the fast path.
-keepclassmembernames class io.github.sceneview.node.Node { boolean isFrameActive(); }
-keepclassmembernames class * extends io.github.sceneview.node.Node { boolean isFrameActive(); }

# The render loop reads, once per Node class, whether the class overrides `onFrame(long)`
# (#4451): a class that does is called on every frame, the others only when they have per-frame
# work. The lookup is by name, so the name must survive shrinking. A failed lookup is safe — the
# node is then ticked the old way — but slower.
-keepclassmembernames class io.github.sceneview.node.Node { void onFrame(long); }
-keepclassmembernames class * extends io.github.sceneview.node.Node { void onFrame(long); }

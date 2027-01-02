# Print preview in Android AR

[Download the Android Studio project](https://sceneview.dev/claude-3d-builds/print-in-ar.zip).
SceneView made the included desk tray in Python. It is a stand-in, not a Claude export.

1. Unzip and open `PrintInAR` in Android Studio with JDK 21 and Android SDK 37.
   Connect an ARCore phone and run **app**. From the project folder you can also run
   `./gradlew :app:installDebug` and open **SceneView Print Preview**.
2. In [Claude 3D Builds](https://support.claude.com/en/articles/19151300-get-started-with-claude-3d-builds),
   use **Share → Export → 3MF** on a single part. Save it on the phone.
   Select **Open a 3MF** in the sample and choose it in Files. Or select **Try the sample tray**.
3. Allow camera access and slowly sweep across a well-lit, textured table. The model
   appears when ARCore finds a surface. Drag to move it or twist to turn it. Pinching
   leaves its size unchanged. **Back** returns to the picker.

Compare the displayed width × depth × height with the part in your slicer.
For the tray expect **120 × 60 × 24 mm**, open side up. Put a ruler beside it
to check placement visually. The readout comes from the model. AR tracking can drift.
For a multi-part print the bounds can include gaps between parts on the print bed.
STL has no declared units and defaults to millimeters.

## In your own Compose app

Add the `arsceneview` dependency shown on the [Android walkthrough](https://sceneview.dev/claude-3d-builds/#android).
Copy `PrintInRoom.kt` into your package. Call `PrintInRoom(uri.toString())` while the
app can read the selected document. A bundled asset path works too. `MainActivity.kt`
shows how to read the dimensions from the same placement state. The library handles
camera permission, ARCore availability, mesh loading and grounding.

Run `./gradlew :app:testDebugUnitTest` in the unzipped project to check the tray's
size and orientation after conversion, without a phone.

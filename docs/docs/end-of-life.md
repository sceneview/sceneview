# End of life

SceneViewSwift (iOS, macOS and visionOS), `flutter_sceneview` and
`@sceneview-sdk/react-native` are frozen at **4.68.0 (November 2026)**.
They receive no new releases and are not recommended for new projects.
Published versions remain available; the source remains under the Apache 2.0 licence.

The Apple demo app separately ended at 4.69.7. Existing installations keep working.

For an existing integration, keep the frozen package or fork its source. For new Apple
apps, use RealityKit and ARKit, or Quick Look for a single USDZ model. Flutter and React
Native apps can host the maintained Android SDK in a native platform view.

See the [deprecation policy](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md)
for the timeline and package support policy, or the [Android quickstart](quickstart.md)
and [Web quickstart](quickstart-web.md) for maintained targets.

## Historical SwiftUI codelabs

- [3D with SwiftUI at the last SDK release](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/codelabs/codelab-3d-swiftui.md)
- [AR with SwiftUI at the last SDK release](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/codelabs/codelab-ar-swiftui.md)

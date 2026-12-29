<!-- category: Fixed -->
- **Embedded glTF cameras keep their lens and clipping planes on Android ([#6295](https://github.com/sceneview/sceneview/pull/6295)).** A wide shot used to switch to 28 mm and an orthographic view gained perspective. Both keep the file's projection until your app changes it. Switching back to the app camera also keeps meshes attached to the file camera visible.

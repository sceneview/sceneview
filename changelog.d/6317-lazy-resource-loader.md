<!-- category: Performance -->
- **An Android 3D screen no longer sets up the texture loader before its first model.** That work used to run in the frame that opens the screen, even for a scene without a model.

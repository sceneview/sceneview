<!-- category: Fixed -->
- **`ARRecorder` records at the resolution you ask for, and gives the camera back ([#5970](https://github.com/sceneview/sceneview/pull/5970)).** The camera configuration is changed while the ARCore session is paused, as ARCore requires, and restored however the recording ends. A recording error stays visible until the next successful start or `clearError()`.

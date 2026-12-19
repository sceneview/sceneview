<!-- category: Tests -->
- **The nightly run tells a broken build from a missing machine ([#5328](https://github.com/sceneview/sceneview/issues/5328)).** When GitHub has no macOS runner, the legs that never started are requested again, and the report says they were not tested. A test that ran and failed is never rerun.
- **The web demo tests no longer depend on how fast the runner is ([#5328](https://github.com/sceneview/sceneview/issues/5328)).** The tab test reads every tab and panel at once and covers Spatial audio and Credits.
- **The iOS demo screenshots wait for the model and reject an empty viewport ([#5328](https://github.com/sceneview/sceneview/issues/5328)).** Model Viewer was captured with its loading spinner, and passed.

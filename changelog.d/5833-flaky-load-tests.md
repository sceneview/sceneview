<!-- category: Tests -->
- **Android loading and teardown tests ([#5832](https://github.com/sceneview/sceneview/issues/5832)).** Model loading tests now track ownership across cancellation and flush queued texture uploads to limit emulator memory use. Light estimator readers now coordinate with teardown and verify that the destruction flag stays set.

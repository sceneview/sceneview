<!-- category: Tests -->
- **CI reruns a test job whose only failure is Robolectric's own download ([#5685](https://github.com/sceneview/sceneview/pull/5685)).** It cost the Flutter job of the 4.81.0 release; a job with any other failed test still stops on the first run.
- **MCP: a test run no longer fails at random on an empty generated file ([#5685](https://github.com/sceneview/sceneview/pull/5685)).** One test packs the package, which runs every generator again while other tests import their output. The generators now leave an unchanged file alone and replace a changed one in one step.

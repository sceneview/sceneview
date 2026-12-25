<!-- category: Changed -->
- **One GLB writer for the Android sample's scans ([#6049](https://github.com/sceneview/sceneview/pull/6049)).** The sample's scan models and its glTF export write their `.glb` container in one place, the surfel sampler is shared, and the session, replay and capture helpers lose what no screen reads. Same files, no behaviour change.

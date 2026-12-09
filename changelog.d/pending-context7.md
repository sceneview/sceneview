<!-- category: Changed -->
- **Context7 indexes less noise ([#PR](https://github.com/sceneview/sceneview/pull/PR)).** The root `llms.txt` (a duplicate of the docs, about 165k tokens), the contributor guide and the demo's store and test notes are excluded, so the library stays under Context7's 1M-token automatic refresh limit and agents get the 4.x docs, not an October snapshot.

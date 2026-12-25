<!-- category: Changed -->
- **Simpler AR session close and recorder ([#6023](https://github.com/sceneview/sceneview/pull/6023)).** The steps that close a session stand in one place, `ARRecorder` keeps less state, and three per-frame pollers became one. The public API and the behaviour are unchanged.

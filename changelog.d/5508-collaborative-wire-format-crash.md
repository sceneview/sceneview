<!-- category: Fixed -->
- **Collaborative AR: a malformed message no longer crashes the app ([#5508](https://github.com/sceneview/sceneview/pull/5508)).** A connected peer could end the app with one line carrying a bad `\uXXXX` escape. `CollaborativeWireFormat.parse` now returns `null` for it, and `CollaborativeSession` logs and drops any inbound message that fails to merge instead of losing the session.
- **Collaborative AR: non-finite transforms are refused.** A pose or node message whose translation, rotation or scale holds `NaN` or `Infinity` is dropped whole.

<!-- category: Added -->
<!-- breaking -->
- **`ModelNode.stopAnimation()` compiles without an import ([#5644](https://github.com/sceneview/sceneview/issues/5644)).** The no-argument call that AI assistants commonly write is now a deprecated member of `ModelNode`, so no import is needed, and its warning points to `playingAnimations.clear()`. A subclass that already declares its own `stopAnimation()` no longer compiles and must remove or rename it, because the new member is final.

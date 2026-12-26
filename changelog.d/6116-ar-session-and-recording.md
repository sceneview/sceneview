<!-- category: Fixed -->
- **Android demo ([#6116](https://github.com/sceneview/sceneview/issues/6116)).** If you cancel an ARCore installation or update, you can tap Install or Update again without leaving the demo.
- **Android AR.** An `ARSceneView` in a `Dialog` now uses the host activity’s camera permission and ARCore checks. Pass `permissionHandler = null` to skip both.
- **Custom permission handlers.** SceneView calls `requestARCoreInstall(false)` on each return from the installer. Return `false` when ARCore is ready so the session can start.
- **Placement and collaboration.** Changing the placement reticle tint keeps its materials alive. Throttled hit tests use elapsed time. Peers exchange display names even when a session starts or restarts on an existing connection.
- **AR recording and Rerun.** Repeated updates to one plane count once. Planes and anchors keep their Rerun identities across ARCore wrappers. Android queues each frame as a unit. Android and Swift recognise Save & Share replies from the Python sidecar. Android matches replies in order and reports a failure for each save requested before connection or left unanswered when the connection closes.

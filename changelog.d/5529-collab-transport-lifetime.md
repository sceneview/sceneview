<!-- category: Fixed -->
- **`rememberCollaborativeSession` no longer closes the transport when `displayName` or `poseRateHz` changes.** The replaced session closed the transport its successor was about to use, which cut every Nearby connection. The transport is now closed only when the composable leaves the tree or when another transport is passed, after the session has stopped.

<!-- category: Fixed -->
- Fixed #5313, #5314, and #5316: collaborative-session restarts no longer leak shared anchors, forget per-node counters, or accept stale node mutations.
- `CollaborativeSession.stop()` is main-thread-only and releases the shared anchor node and its children.

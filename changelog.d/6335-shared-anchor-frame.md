<!-- category: Fixed -->
- **A shared AR scene keeps its working frame until the next one is ready.** When another phone announces a new anchor, or when resolving it fails, `CollaborativeSession.sharedAnchorNode` stays in place with its children. Two phones hosting at the same time no longer both lose their frame.

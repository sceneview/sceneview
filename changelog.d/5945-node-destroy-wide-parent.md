<!-- category: Fixed -->
- **Removing a node with thousands of children could freeze the app ([#5945](https://github.com/sceneview/sceneview/pull/5945)).** `Node.destroy()` copied the list of remaining children each time one of them left. The cost now grows with the number of children, not with its square.

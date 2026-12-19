<!-- category: Fixed -->
- **Removing a node with thousands of children could freeze the app.** `Node.destroy()` copied the list of remaining children each time one of them left. The cost now grows with the number of children, not with its square.

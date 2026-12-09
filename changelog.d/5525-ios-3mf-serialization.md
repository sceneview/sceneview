<!-- category: Fixed -->
- **iOS: a large 3MF opens in a moment, and same-named nodes restore each to its own place.** The 3MF parser copied an object's whole vertex and triangle list for every element it read, so one big object could take minutes; and `SceneState.apply(to:)` gave every entity sharing a name the first one's saved transform and enabled state.

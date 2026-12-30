<!-- category: Fixed -->
- **Android picks the part under your finger between frames.** `onPartTap` uses the displayed camera and model poses, even if a frame is skipped or triangles load later. Removing a model beside the tap no longer cancels it. If the removed model could have covered the part, the tap is cancelled.

<!-- category: Fixed -->
- **Android picks the part under your finger between frames.** `onPartTap` uses the camera and model poses from the same image, even when a frame is skipped or the triangles finish loading after the tap.

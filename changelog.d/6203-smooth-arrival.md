<!-- category: Fixed -->
- **Small models resize smoothly on Android and the web.** Before 4.85, `smoothTransform` could double a model's size in one frame at scale `0.01` or `0.001`. Glides also land more gently. At the default speed and 60 Hz, the last step of a one-meter move is now under 1 mm, down from 12 mm.

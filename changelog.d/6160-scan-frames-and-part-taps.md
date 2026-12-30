<!-- category: Fixed -->
- **Android keeps scans sharp during a drag.** When a scan adjusts its own detail, `RenderQuality.Adaptive` keeps full resolution even if a parent overrides `onFrame`.
- **The first tap respects changes to touch controls.** `onPartTap` uses the positions on screen and checks `isTouchable` and `isHittable` when the finger lands. Enabling an object in front of a model immediately stops taps from reaching the part behind it.

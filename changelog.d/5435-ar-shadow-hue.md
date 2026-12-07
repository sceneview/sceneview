<!-- category: Fixed -->
<!-- breaking -->
- **AR shadows darken the camera background without an orange halo.** `createARView` now uses Filmic with Filament luminance scaling (EVILS), paired with its exact Rec.2020 inverse, including Filament's D65 adaptation, in all nine camera, video, view-texture, semantics-overlay and splat materials. Shadow materials and intensities are unchanged.
- **Migration:** bright saturated models in AR retain more colour instead of fading towards white. To restore the old rendering, supply a custom Filmic `ColorGrading` without `luminanceScaling` and matching materials with the old per-channel inverse; orange shadow halos return with that rendering.

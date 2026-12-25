<!-- category: Fixed -->
- AR ground shadows follow the surface under a dragged object, including on walls. Overlapping readings of a floor or table share one shadow as tracking changes. A real step keeps its height, and a rotated reading inside a table no longer extends the shadow past its edges ([#6002](https://github.com/sceneview/sceneview/pull/6002)).
- When an AR placement anchor resumes tracking, earlier failed replacement attempts no longer delay recovery from a new loss.

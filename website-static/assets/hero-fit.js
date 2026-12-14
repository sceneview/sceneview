/* A centred, orbit-safe camera fit for the union of all animated poses.
 * The eye stays level with the envelope centre: the swept horizontal cylinder
 * then has exact tangent bounds, independent of yaw. No rest-pose assumptions,
 * sampled camera angles, CSS cropping, or minimum aspect-ratio clamp.
 */
(function (root) {
  'use strict';
  function fit(bounds, aspect, fov = 32, fill = 0.88) {
    if (!(aspect > 0) || !(fov > 0 && fov < 180) || !(fill > 0 && fill < 1)) throw new RangeError('Invalid camera fit');
    const min = bounds.min, max = bounds.max;
    const target = min.map((value, axis) => (value + max[axis]) / 2);
    const width = max[0] - min[0], height = max[1] - min[1], depth = max[2] - min[2];
    const sweep = Math.hypot(width, depth) / 2;
    const tangent = Math.tan(fov * Math.PI / 360) * fill;
    const horizontal = tangent * aspect;
    const radius = Math.max(sweep + height / (2 * tangent), sweep * Math.sqrt(1 + 1 / (horizontal * horizontal)), 0.01);
    return { target, radius, height: target[1], fov };
  }
  root.SVHeroFit = { fit };
})(typeof window === 'undefined' ? globalThis : window);

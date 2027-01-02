// Axis-aligned extents of the standing GLBs in meters, before turning them toward the camera.
// Keep the layout independent of network order, including when a model never arrives.
export const objects = [
  { id: 'netsuke', name: 'Snake & turtle', line: 'A Japanese netsuke. Both animals fit in your palm.',
    size: [.04809, .0349, .04231], yaw: 53, paper: '#A6DA72' },
  { id: 'thoth', name: 'Thoth', line: 'This little baboon once wore the moon on his head.',
    size: [.07115, .1588, .0822], yaw: 20, paper: '#FF9466' },
  { id: 'kingfisher', name: 'Kingfisher', line: 'From the foot of the perch to the crown of the bird.',
    size: [.15363, .274, .08942], yaw: 25, paper: '#C9BBF7' },
  { id: 'fox', name: 'Red fox', line: 'Those ears would barely reach your knee.',
    size: [.29742, .47247, .79999], yaw: 38, paper: '#8FD3C3' },
  { id: 'armchair', name: 'Armchair', line: 'A fox could curl up on the seat.',
    size: [.84839, 1.06506, .76575], yaw: 28, paper: '#FF7A5C' },
  { id: 'penny-farthing', name: 'Penny-farthing', line: 'Imagine climbing all the way up to that saddle.',
    size: [1.68152, 1.47998, .62671], yaw: 26, paper: '#FFD23F' },
  { id: 'apollo-11', name: 'Apollo 11', line: 'This capsule brought three people back from the Moon.',
    size: [3.86377, 2.71802, 3.88965], yaw: 20, paper: '#8FA6FF' },
  { id: 't-rex', name: 'Tyrannosaurus rex', line: 'Seven people could lie head to toe beneath it.',
    size: [2.48828, 4.23096, 12], yaw: 88, paper: '#D8EC4C', long: true },
  { id: 'blue-whale', name: 'Blue whale', line: 'Longer than two T. rexes, nose to tail.',
    size: [12.38867, 5.5127, 24.5], yaw: 68, paper: '#69C8F5', long: true, lift: .9 },
]

export const last = objects.length - 1
export const clamp = (x, low, high) => Math.min(high, Math.max(low, x))
export const mix = (a, b, t) => a + (b - a) * t
export const smooth = t => t * t * (3 - 2 * t)
const ramp = (a, b, x) => smooth(clamp((x - a) / (b - a), 0, 1))

export function measurement(m, fixed = false) {
  // Keep the decimal places on the moving counter, including at a trailing zero.
  const cm = m < .995
  const digits = cm ? (100 * m).toFixed(m < .2995 ? 1 : 0) : m.toFixed(m < 9.995 ? 2 : 1)
  return [fixed ? digits : String(+digits), cm ? 'cm' : 'm']
}

// Monotone cubic interpolation, in log space. Each stop has a common tangent on
// both sides, so the lens never lurches or overshoots a close pair of objects.
function tangent(values, i) {
  if (i === 0 || i === last) return 0
  const a = values[i] - values[i - 1], b = values[i + 1] - values[i]
  return a * b <= 0 ? 0 : 2 * a * b / (a + b)
}

function curve(values, i, t) {
  return mix(values[i], values[i + 1], smooth(t)) +
    t * (1 - t) * ((1 - t) * tangent(values, i) - t * tangent(values, i + 1))
}

for (const item of objects) {
  const [w, h, d] = item.size
  const angle = item.yaw * Math.PI / 180
  const c = Math.abs(Math.cos(angle)), s = Math.abs(Math.sin(angle))
  item.width = w * c + d * s
  item.depth = w * s + d * c
  item.value = item.long ? d : h
  item.rgb = item.paper.slice(1).match(/../g).map(hex => parseInt(hex, 16))
}

const values = objects.map(o => Math.log(o.value))
export const tick = meters => (Math.log(meters) - values[0]) / (values[last] - values[0])

// Invert the same curve as the readout, so the thumb stays under the finger.
export function positionAt(fraction) {
  const target = mix(values[0], values[last], fraction)
  let a = 0, b = last
  for (let j = 0; j < 17; j++) {
    const mid = (a + b) / 2, i = Math.floor(mid)
    if (curve(values, i, mid - i) < target) a = mid
    else b = mid
  }
  return (a + b) / 2
}

export function layout(width, height) {
  const aspect = width / height
  const wide = aspect > 1
  const fill = wide ? (height < 540 ? .35 : .38) : clamp(.32 + (height - 640) * .00034, .31, .383)
  const frames = objects.map(item => Math.log(Math.max(
    (item.size[1] + (item.lift || 0)) / fill,
    item.width / (aspect * (wide ? .62 : item.long ? .98 : .88))
  )))
  // Give much taller neighbors room to enter from the right on wide displays.
  const centers = []
  for (const [i, item] of objects.entries()) {
    let distance = .55 * item.width
    if (i) {
      distance += .63 * objects[i - 1].width
      const span = Math.exp(frames[i - 1])
      if (item.size[1] > .55 * span) {
        distance = Math.max(distance, span * aspect * .5 + item.width * .53)
      }
    }
    centers.push((centers[i - 1] || 0) + distance)
  }
  const logCenters = centers.map(Math.log)
  return position => {
    const i = Math.min(last - 1, Math.floor(position)), t = position - i
    const a = objects[i], b = objects[i + 1]
    const span = Math.exp(curve(frames, i, t))
    const coin = 1 - ramp(1, 1.5, position)
    const x = Math.exp(curve(logCenters, i, t)) + (1 - ramp(0, 1, position)) * span * aspect * (wide ? 0 : .055)
    const base = wide ? .676 : .69 - .065 * ramp(4, 8, position)
    const value = Math.exp(curve(values, i, t))
    const color = a.rgb.map((v, j) => Math.round(mix(v, b.rgb[j], smooth(t))))
    // Project the figure directly at the ruler's scale. Only the foot travels
    // with depth as it passes from behind the objects into the foreground.
    const front = ramp(Math.log(3.4), Math.log(7), Math.log(span))
    const depth = mix(a.depth, b.depth, smooth(t))
    const z = mix(-depth * .5 - span * .10, depth * .5 + span * .02, front)
    const pixels = height / span
    const figure = {
      height: 1.7 * pixels,
      x: width * (wide ? .244 : .18),
      foot: height * base + pixels * z * .145,
      opacity: mix(.15, .62, front) * ramp(.36, .51, span),
      front,
    }
    return { position, width, height, base, span, centers, x, pixels, value, color, figure, coin }
  }
}

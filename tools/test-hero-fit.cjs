// Mathematical regression for the animated hero, independent of a WebGL driver.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {createHash} = require('node:crypto');
const {runInNewContext} = require('node:vm');
const envelope = JSON.parse(readFileSync('website-static/assets/dragon-bounds.json'));
const context = {};
runInNewContext(readFileSync('website-static/assets/hero-fit.js', 'utf8'), context);
const fit = context.SVHeroFit.fit;

// The box was baked from the deployed GLB and covers every clip of it.
function assertBaked(box) {
  const bytes = readFileSync(box.source);
  assert.equal(createHash('sha256').update(bytes).digest('hex'), box.sha256);
  const gltf = JSON.parse(bytes.subarray(20, 20 + bytes.readUInt32LE(12)).toString());
  assert.equal(box.clips.length, gltf.animations.length);
  assert.equal(box.sampleRate, 120);
  return bytes;
}
// Each corner of the box stays inside 88% of the frame, at every orbit angle.
function assertFits(box, aspect) {
  const {fov, radius, target} = fit(box, aspect), tangent = Math.tan(fov * Math.PI / 360);
  for (let yaw = 0; yaw < 360; yaw++) {
    const angle = yaw * Math.PI / 180, sin = Math.sin(angle), cos = Math.cos(angle);
    for (let corner = 0; corner < 8; corner++) {
      const [x, y, z] = [0, 1, 2].map(i => (corner & 1 << i ? box.max : box.min)[i] - target[i]);
      const depth = radius - sin * x - cos * z;
      assert.ok(depth > 0);
      assert.ok(Math.abs((cos * x - sin * z) / (depth * tangent * aspect)) <= 0.880001, `horizontal crop at yaw ${yaw}`);
      assert.ok(Math.abs(y / (depth * tangent)) <= 0.880001, `vertical crop at yaw ${yaw}`);
    }
  }
}

test('the baked animation envelope matches the actual deployed GLB', () => {
  assertBaked(envelope);
  assert.ok(envelope.clips.every(clip => clip.samples >= Math.ceil(clip.duration * 120)));
  // Regression: the flight rises above y=4.9; the old rest-pose fit missed it.
  assert.ok(envelope.max[1] > 4.9);
});

for (const aspect of [0.01, 0.1, 390/844, 390/350, 390/440, 342/440, 775/420, 960/460, 1440/900, 2, 10, 100]) {
  test(`the full animated envelope stays inside the lens at aspect ${aspect}`, () => {
    assertFits(envelope, aspect);
    const camera = fit(envelope, aspect);
    assert.equal(camera.height, camera.target[1]);
  });
}

test('resizing recomputes distance and keeps the animated centre fixed', () => {
  const wide = fit(envelope, 2), narrow = fit(envelope, 0.3);
  assert.ok(narrow.radius > wide.radius);
  assert.deepEqual(narrow.target, wide.target);
  assert.deepEqual(fit(envelope, 2), wide);
});

test('the default occupancy is 0.88 and brings the camera closer than the previous fit', () => {
  for (const aspect of [390/440, 775/420, 2]) {
    const camera = fit(envelope, aspect);
    assert.deepEqual(camera, fit(envelope, aspect, 32, 0.88));
    assert.ok(camera.radius < fit(envelope, aspect, 32, 0.8).radius);
  }
});

test('invalid viewports cannot produce a broken camera', () => {
  for (const aspect of [0, -1, NaN]) assert.throws(() => fit(envelope, aspect));
});

const roverEnvelope = JSON.parse(readFileSync('website-static/assets/rover-bounds.json'));
test('rover framing envelope belongs to the deployed model and covers every animation clip', () => {
  assertBaked(roverEnvelope);
  assert.equal(roverEnvelope.conservativeRigid, true);
});
test('the rover animation envelope fits at every orbit angle on phone and desktop', () => {
  for (const aspect of [375/440, 1440/900]) assertFits(roverEnvelope, aspect);
});

// The playground opens on the phoenix: its flight is framed on every pose it reaches.
const phoenixEnvelope = JSON.parse(readFileSync('website-static/assets/phoenix-bounds.json'));
test('phoenix framing envelope belongs to the deployed model and covers every animation clip', () => {
  const bytes = assertBaked(phoenixEnvelope);
  assert.ok(phoenixEnvelope.clips.every(clip => clip.samples >= Math.ceil(clip.duration * 120)));
  // The default model stays light: the page opened on an 8 MB dragon before.
  assert.ok(bytes.length < 2 * 1024 * 1024, `${bytes.length} bytes`);
});
test('the phoenix animation envelope fits at every orbit angle on phone and desktop', () => {
  for (const aspect of [342/440, 390/440, 908/436, 1440/900]) assertFits(phoenixEnvelope, aspect);
});

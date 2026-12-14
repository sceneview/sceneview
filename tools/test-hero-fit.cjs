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

test('the baked animation envelope matches the actual deployed GLB', () => {
  const bytes = readFileSync(require('node:path').join(process.env.SITE_ASSET_ROOT || '.', envelope.source));
  assert.equal(createHash('sha256').update(bytes).digest('hex'), envelope.sha256);
  const gltf = JSON.parse(bytes.subarray(20, 20 + bytes.readUInt32LE(12)).toString());
  assert.equal(envelope.clips.length, gltf.animations.length);
  assert.ok(envelope.clips.every(clip => clip.samples >= Math.ceil(clip.duration * 120)));
  assert.equal(envelope.sampleRate, 120);
  // Regression: the flight rises above y=4.9; the old rest-pose fit missed it.
  assert.ok(envelope.max[1] > 4.9);
});

for (const aspect of [0.01, 0.1, 390/844, 390/350, 390/440, 342/440, 775/420, 960/460, 1440/900, 2, 10, 100]) {
  test(`the full animated envelope stays inside the lens at aspect ${aspect}`, () => {
    const camera = fit(envelope, aspect);
    const tangent = Math.tan(camera.fov * Math.PI / 360);
    assert.equal(camera.height, camera.target[1]);
    for (let yaw = 0; yaw < 360; yaw++) {
      const angle = yaw * Math.PI / 180, sin = Math.sin(angle), cos = Math.cos(angle);
      for (let corner = 0; corner < 8; corner++) {
        const x = (corner & 1 ? envelope.max[0] : envelope.min[0]) - camera.target[0];
        const y = (corner & 2 ? envelope.max[1] : envelope.min[1]) - camera.target[1];
        const z = (corner & 4 ? envelope.max[2] : envelope.min[2]) - camera.target[2];
        const depth = camera.radius - sin * x - cos * z;
        const ndcX = (cos * x - sin * z) / (depth * tangent * aspect);
        const ndcY = y / (depth * tangent);
        assert.ok(depth > 0);
        assert.ok(Math.abs(ndcX) <= 0.880001, `horizontal crop at yaw ${yaw}`);
        assert.ok(Math.abs(ndcY) <= 0.880001, `vertical crop at yaw ${yaw}`);
      }
    }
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
  const bytes = readFileSync(require('node:path').join(process.env.SITE_ASSET_ROOT || '.', roverEnvelope.source));
  assert.equal(createHash('sha256').update(bytes).digest('hex'), roverEnvelope.sha256);
  const gltf = JSON.parse(bytes.subarray(20, 20 + bytes.readUInt32LE(12)).toString());
  assert.equal(roverEnvelope.clips.length, gltf.animations.length);
  assert.equal(roverEnvelope.sampleRate, 120);
  assert.equal(roverEnvelope.conservativeRigid, true);
});
test('the rover animation envelope fits at every orbit angle on phone and desktop', () => {
  for (const aspect of [375/440, 1440/900]) {
    const camera = fit(roverEnvelope, aspect);
    const tangent = Math.tan(camera.fov * Math.PI / 360);
    for (let yaw = 0; yaw < 360; yaw++) {
      const a = yaw * Math.PI / 180;
      for (let corner=0; corner<8; corner++) {
        const x=(corner&1 ? roverEnvelope.max[0] : roverEnvelope.min[0])-camera.target[0];
        const y=(corner&2 ? roverEnvelope.max[1] : roverEnvelope.min[1])-camera.target[1];
        const z=(corner&4 ? roverEnvelope.max[2] : roverEnvelope.min[2])-camera.target[2];
        const depth=camera.radius-Math.sin(a)*x-Math.cos(a)*z;
        assert.ok(Math.abs((Math.cos(a)*x-Math.sin(a)*z)/(depth*tangent*aspect))<=.880001);
        assert.ok(Math.abs(y/(depth*tangent))<=.880001);
      }
    }
  }
});

// The playground opens on the phoenix: its flight is framed on every pose it reaches.
const phoenixEnvelope = JSON.parse(readFileSync('website-static/assets/phoenix-bounds.json'));
test('phoenix framing envelope belongs to the deployed model and covers every animation clip', () => {
  const bytes = readFileSync(require('node:path').join(process.env.SITE_ASSET_ROOT || '.', phoenixEnvelope.source));
  assert.equal(createHash('sha256').update(bytes).digest('hex'), phoenixEnvelope.sha256);
  const gltf = JSON.parse(bytes.subarray(20, 20 + bytes.readUInt32LE(12)).toString());
  assert.equal(phoenixEnvelope.clips.length, gltf.animations.length);
  assert.ok(phoenixEnvelope.clips.every(clip => clip.samples >= Math.ceil(clip.duration * 120)));
  assert.equal(phoenixEnvelope.sampleRate, 120);
  // The default model stays light: the page opened on an 8 MB dragon before.
  assert.ok(bytes.length < 2 * 1024 * 1024, `${bytes.length} bytes`);
});
test('the phoenix animation envelope fits at every orbit angle on phone and desktop', () => {
  for (const aspect of [342/440, 390/440, 908/436, 1440/900]) {
    const camera = fit(phoenixEnvelope, aspect);
    const tangent = Math.tan(camera.fov * Math.PI / 360);
    for (let yaw = 0; yaw < 360; yaw++) {
      const a = yaw * Math.PI / 180;
      for (let corner=0; corner<8; corner++) {
        const x=(corner&1 ? phoenixEnvelope.max[0] : phoenixEnvelope.min[0])-camera.target[0];
        const y=(corner&2 ? phoenixEnvelope.max[1] : phoenixEnvelope.min[1])-camera.target[1];
        const z=(corner&4 ? phoenixEnvelope.max[2] : phoenixEnvelope.min[2])-camera.target[2];
        const depth=camera.radius-Math.sin(a)*x-Math.cos(a)*z;
        assert.ok(Math.abs((Math.cos(a)*x-Math.sin(a)*z)/(depth*tangent*aspect))<=.880001);
        assert.ok(Math.abs(y/(depth*tangent))<=.880001);
      }
    }
  }
});

/** Bake the hero's skinned animation envelope; Three is a development-only reader.
 * Usage: node tools/generate-hero-bounds.mjs /absolute/path/to/node_modules/three
 * Optional arguments: source GLB, destination JSON, sample rate, --rigid-boxes.
 * --rigid-boxes measures conservative world boxes for rigid meshes; skinned
 * meshes still use every vertex. Default dragon generation stays unchanged.
 * No Three code is shipped to the site; Filament remains the renderer.
 */
import { readFile, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { pathToFileURL } from 'node:url';
import { resolve } from 'node:path';
const dependency = resolve(process.argv[2] || 'node_modules/three');
const THREE = await import(pathToFileURL(`${dependency}/build/three.module.js`));
const { GLTFLoader } = await import(pathToFileURL(`${dependency}/examples/jsm/loaders/GLTFLoader.js`));
const source = process.argv[3] || 'samples/web-demo/site/models/animated_dragon.glb';
const destination = process.argv[4] || 'website-static/assets/dragon-bounds.json';
const sampleRate = Number(process.argv[5] || 120);
if (!(sampleRate > 0)) throw new Error('Sample rate must be positive');
const bytes = await readFile(source);
const jsonLength = bytes.readUInt32LE(12);
const json = JSON.parse(bytes.subarray(20, 20 + jsonLength).toString());
const binOffset = 28 + jsonLength;
// Skip textures: this is geometry QA and must also work in Node without a DOM.
delete json.images; delete json.textures; delete json.materials;
for (const mesh of json.meshes) for (const p of mesh.primitives) delete p.material;
json.buffers = [{ byteLength: bytes.readUInt32LE(20 + jsonLength), uri: 'data:application/octet-stream;base64,' + bytes.subarray(binOffset).toString('base64') }];
globalThis.ProgressEvent ||= class ProgressEvent {};
const gltf = await new GLTFLoader().parseAsync(JSON.stringify(json), '');
const conservativeRigid = process.argv[6] === '--rigid-boxes';
const box = new THREE.Box3(), point = new THREE.Vector3(), rigidBox = new THREE.Box3();
const meshes = [];
gltf.scene.traverse(o => { if (o.isMesh) meshes.push(o); });
function measure() {
  gltf.scene.updateMatrixWorld(true);
  for (const mesh of meshes) {
    if (conservativeRigid && !mesh.isSkinnedMesh) {
      if (!mesh.geometry.boundingBox) mesh.geometry.computeBoundingBox();
      rigidBox.copy(mesh.geometry.boundingBox).applyMatrix4(mesh.matrixWorld);
      box.union(rigidBox);
      continue;
    }
    if (mesh.isSkinnedMesh) mesh.skeleton.update();
    for (let i = 0; i < mesh.geometry.attributes.position.count; i++) {
      mesh.getVertexPosition(i, point).applyMatrix4(mesh.matrixWorld);
      box.expandByPoint(point);
    }
  }
}
measure();
const clips = [];
for (const clip of gltf.animations) {
  const mixer = new THREE.AnimationMixer(gltf.scene);
  const action = mixer.clipAction(clip).setLoop(THREE.LoopOnce, 1);
  action.clampWhenFinished = true; action.play();
  const times = new Set([0, clip.duration]);
  for (let frame = 0; frame <= Math.ceil(clip.duration * sampleRate); frame++) times.add(Math.min(frame / sampleRate, clip.duration));
  for (const track of clip.tracks) for (const t of track.times) times.add(t);
  for (const time of [...times].sort((a,b) => a-b)) { mixer.setTime(time); measure(); }
  clips.push({ name: clip.name, duration: clip.duration, samples: times.size });
  mixer.stopAllAction(); mixer.uncacheRoot(gltf.scene);
}
// Guard interpolation between the samples and renderer floating-point differences.
const padding = box.getSize(new THREE.Vector3()).multiplyScalar(0.025);
box.min.sub(padding); box.max.add(padding);
const result = { source, sha256: createHash('sha256').update(bytes).digest('hex'), sampleRate, ...(conservativeRigid ? {conservativeRigid: true} : {}), paddingPerSide: 0.025, clips, min: box.min.toArray(), max: box.max.toArray() };
await writeFile(destination, JSON.stringify(result, null, 2) + '\n');
console.log(JSON.stringify(result, null, 2));

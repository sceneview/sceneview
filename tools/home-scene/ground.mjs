// Bakes the home page floors (website-static/assets/home/scene/ground-<set>.glb): a real
// CC0 floor texture (Poly Haven) darkened by contact shadows rasterised from the set's
// own models, on a disc that fades out at its edge (vertex alpha, alphaMode BLEND).
//   node ground.mjs ground.json ../../website-static/models/platforms <texDir> <outDir> [setId]
// <texDir> holds the 2k diffuse JPGs named in ground.json, from https://polyhaven.com/a/<name>.
// Model positions and rotations must match SETS in website-static/assets/world.js.
import { Document, NodeIO } from '@gltf-transform/core';
import { ALL_EXTENSIONS } from '@gltf-transform/extensions';
import { MeshoptDecoder } from 'meshoptimizer';
import sharp from 'sharp';
import fs from 'fs';
const [cfgPath, modelsDir, texDir, outDir] = process.argv.slice(2);
const cfg = JSON.parse(fs.readFileSync(cfgPath, 'utf8'));
await MeshoptDecoder.ready;
const io = new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({ 'meshopt.decoder': MeshoptDecoder });
const only = process.argv[6];

function mul(m, p) { return [m[0]*p[0]+m[4]*p[1]+m[8]*p[2]+m[12], m[1]*p[0]+m[5]*p[1]+m[9]*p[2]+m[13], m[2]*p[0]+m[6]*p[1]+m[10]*p[2]+m[14]]; }

async function triangles(model) {
  const doc = await io.read(`${modelsDir}/${model.src}`);
  const ry = (model.rotation || 0) * Math.PI / 180, c = Math.cos(ry), s = Math.sin(ry);
  const sc = model.scale || 1;
  const tris = [];
  for (const node of doc.getRoot().listNodes()) {
    const mesh = node.getMesh(); if (!mesh) continue;
    const wm = node.getWorldMatrix();
    for (const prim of mesh.listPrimitives()) {
      const mat = prim.getMaterial();
      if (mat && mat.getAlphaMode() === 'BLEND' && mat.getBaseColorFactor()[3] < 0.5) continue; // glass casts little
      const pos = prim.getAttribute('POSITION'); const idx = prim.getIndices();
      const n = idx ? idx.getCount() : pos.getCount();
      const P = new Array(pos.getCount());
      const tmp = [0, 0, 0];
      for (let i = 0; i < pos.getCount(); i++) {
        const w = mul(wm, pos.getElement(i, tmp));
        // set placement: scale, rotate about Y, translate
        const x = w[0]*sc, y = w[1]*sc, z = w[2]*sc;
        P[i] = [c*x + s*z + model.position[0], y + model.position[1], -s*x + c*z + model.position[2]];
      }
      for (let t = 0; t < n; t += 3) {
        const a = idx ? idx.getScalar(t) : t, b = idx ? idx.getScalar(t+1) : t+1, d = idx ? idx.getScalar(t+2) : t+2;
        tris.push(P[a], P[b], P[d]);
      }
    }
  }
  return tris;
}

function raster(tris, N, cx, cz, R, falloff, floorY) {
  const g = new Float32Array(N * N);
  const px = x => (x - (cx - R)) / (2 * R) * N, pz = z => (z - (cz - R)) / (2 * R) * N;
  for (let t = 0; t < tris.length; t += 3) {
    const A = tris[t], B = tris[t+1], C = tris[t+2];
    const ymin = Math.min(A[1], B[1], C[1]) - floorY;
    if (ymin > falloff * 6) continue;
    const ax = px(A[0]), az = pz(A[2]), bx = px(B[0]), bz = pz(B[2]), qx = px(C[0]), qz = pz(C[2]);
    const x0 = Math.max(0, Math.floor(Math.min(ax, bx, qx))), x1 = Math.min(N - 1, Math.ceil(Math.max(ax, bx, qx)));
    const z0 = Math.max(0, Math.floor(Math.min(az, bz, qz))), z1 = Math.min(N - 1, Math.ceil(Math.max(az, bz, qz)));
    if (x1 < x0 || z1 < z0) continue;
    const den = (bz - qz) * (ax - qx) + (qx - bx) * (az - qz);
    if (Math.abs(den) < 1e-9) { // edge-on: splat its vertices
      for (const [X, Z, Y] of [[ax, az, A[1]], [bx, bz, B[1]], [qx, qz, C[1]]]) { const i = Math.round(X), j = Math.round(Z); if (i >= 0 && j >= 0 && i < N && j < N) g[j*N+i] = Math.max(g[j*N+i], Math.exp(-(Y - floorY) / falloff)); }
      continue;
    }
    for (let j = z0; j <= z1; j++) for (let i = x0; i <= x1; i++) {
      const X = i + 0.5, Z = j + 0.5;
      const l1 = ((bz - qz) * (X - qx) + (qx - bx) * (Z - qz)) / den;
      const l2 = ((qz - az) * (X - qx) + (ax - qx) * (Z - qz)) / den;
      const l3 = 1 - l1 - l2;
      if (l1 < -0.02 || l2 < -0.02 || l3 < -0.02) continue;
      const y = l1 * A[1] + l2 * B[1] + l3 * C[1] - floorY;
      const v = Math.exp(-Math.max(0, y) / falloff);
      if (v > g[j*N+i]) g[j*N+i] = v;
    }
  }
  return g;
}

async function blur(g, N, sigmaPx) {
  const buf = Buffer.alloc(N * N); for (let i = 0; i < N*N; i++) buf[i] = Math.round(Math.min(1, g[i]) * 255);
  if (sigmaPx < 0.3) return g;
  const out = await sharp(buf, { raw: { width: N, height: N, channels: 1 } }).blur(Math.max(0.3, sigmaPx)).extractChannel(0).raw().toBuffer();
  const r = new Float32Array(N * N); for (let i = 0; i < N*N; i++) r[i] = out[i] / 255; return r;
}

for (const set of cfg.sets) {
  if (only && set.id !== only) continue;
  const { N, R } = set; const [cx, cz] = set.center; const floorY = set.floorY || 0;
  let tris = [];
  for (const m of set.models) tris = tris.concat(await triangles(m));
  const mpp = 2 * R / N; // metres per pixel
  const amb = await blur(raster(tris, N, cx, cz, R, set.ambientFalloff || 0.35, floorY), N, (set.ambientBlur || 0.12) / mpp);
  const con = await blur(raster(tris, N, cx, cz, R, set.contactFalloff || 0.03, floorY), N, (set.contactBlur || 0.012) / mpp);
  // floor colour: tiled texture at its real size, or a flat colour
  let floor = null, fw = 0;
  if (set.floor.file) {
    fw = 1024;
    floor = await sharp(`${texDir}/${set.floor.file}`).resize(fw, fw).removeAlpha().raw().toBuffer();
  }
  const rgb = Buffer.alloc(N * N * 3);
  const tint = set.floor.tint || [1, 1, 1];
  const ka = set.ambientStrength ?? 0.55, kc = set.contactStrength ?? 0.6;
  for (let j = 0; j < N; j++) for (let i = 0; i < N; i++) {
    const x = cx - R + (i + 0.5) * mpp, z = cz - R + (j + 0.5) * mpp;
    let col = set.floor.color || [200, 200, 200];
    if (floor) {
      const rot = set.floor.rotate ? [z, x] : [x, z];
      const u = (((rot[0] / set.floor.tile) % 1) + 1) % 1, v = (((rot[1] / set.floor.tile) % 1) + 1) % 1;
      const k = (Math.floor(v * fw) * fw + Math.floor(u * fw)) * 3;
      col = [floor[k], floor[k+1], floor[k+2]];
    }
    const shade = 1 - Math.min(0.9, ka * amb[j*N+i] + kc * con[j*N+i]);
    const o = (j * N + i) * 3;
    for (let c = 0; c < 3; c++) rgb[o + c] = Math.max(0, Math.min(255, Math.round(col[c] * tint[c] * shade)));
  }
  const jpg = await sharp(rgb, { raw: { width: N, height: N, channels: 3 } }).jpeg({ quality: set.quality || 80, mozjpeg: true }).toBuffer();
  fs.writeFileSync(`${outDir}/ground-${set.id}.preview.jpg`, jpg);

  // the disc: rings fading out at the edge (vertex alpha), UVs over the baked square
  const doc = new Document(); const buffer = doc.createBuffer();
  const rings = [0, 0.12, 0.24, 0.36, 0.48, 0.58, 0.68, 0.77, 0.85, 0.92, 1], seg = 96;
  const fadeFrom = set.fadeFrom ?? 0.5;
  const pos = [], uv = [], col = [], nor = [], ind = [];
  rings.forEach((f, r) => {
    const count = r === 0 ? 1 : seg;
    for (let k = 0; k < count; k++) {
      const a = k / seg * Math.PI * 2, x = Math.cos(a) * f * R, z = Math.sin(a) * f * R;
      pos.push(x, 0, z); nor.push(0, 1, 0); uv.push((x + R) / (2 * R), (z + R) / (2 * R));
      const t = Math.min(1, Math.max(0, (f - fadeFrom) / (1 - fadeFrom)));
      const alpha = 1 - t * t * (3 - 2 * t);
      col.push(1, 1, 1, alpha);
    }
  });
  for (let k = 0; k < seg; k++) ind.push(0, 1 + (k + 1) % seg, 1 + k);
  for (let r = 1; r < rings.length - 1; r++) {
    const a0 = 1 + (r - 1) * seg, b0 = 1 + r * seg;
    for (let k = 0; k < seg; k++) { const k1 = (k + 1) % seg; ind.push(a0 + k, a0 + k1, b0 + k, a0 + k1, b0 + k1, b0 + k); }
  }
  const acc = (type, arr, T) => doc.createAccessor().setType(type).setArray(new T(arr)).setBuffer(buffer);
  const tex = doc.createTexture('floor').setImage(jpg).setMimeType('image/jpeg');
  const mat = doc.createMaterial(`floor-${set.id}`).setBaseColorTexture(tex).setRoughnessFactor(set.floor.roughness ?? 0.8).setMetallicFactor(0).setAlphaMode('BLEND');
  mat.getBaseColorTextureInfo().setWrapS(33071).setWrapT(33071);
  const prim = doc.createPrimitive().setMaterial(mat)
    .setAttribute('POSITION', acc('VEC3', pos, Float32Array)).setAttribute('NORMAL', acc('VEC3', nor, Float32Array))
    .setAttribute('TEXCOORD_0', acc('VEC2', uv, Float32Array)).setAttribute('COLOR_0', acc('VEC4', col, Float32Array))
    .setIndices(acc('SCALAR', ind, Uint16Array));
  const node = doc.createNode(`ground-${set.id}`).setMesh(doc.createMesh('ground').addPrimitive(prim));
  doc.createScene('ground').addChild(node);
  await io.write(`${outDir}/ground-${set.id}.glb`, doc);
  console.log(set.id, (fs.statSync(`${outDir}/ground-${set.id}.glb`).size / 1024).toFixed(0), 'KB', tris.length / 3, 'tris rasterised');
}

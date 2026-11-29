// Builds the continuous 3D European loft-atelier house, cabin suitcase, and 3D gesture
// overlays for sceneview.dev v3 using CC0 ambientCG PBR textures and baked contact shadows.
//
// Outputs in website-static/assets/home/scene/:
//   house_interior_v3.glb  — Salon, Kitchen Island, Entryway + Verrière steel partition (loaded first)
//   house_exterior_v3.glb  — Glazed Garage + Sunlit Cobblestone Courtyard (streamed next)
//   house_roof_v3.glb      — Architectural steel roof beams / soffit (hides in Ch.6 cutaway)
//   suitcase_v3.glb        — Procedural hard-shell 55x40x20 cm cabin suitcase (replaces Canon AT-1)
//   overlay_dims_v3.glb    — 3D dimension bars for Kitchen Island (Ch.2)
//   overlay_sizer_v3.glb   — 3D airline cabin sizer wireframe cage (Ch.3)
//   overlay_reticle_v3.glb — 3D AR ground anchor reticle (Ch.1 armchair & Ch.5 Vespa)
//
// Usage:
//   node tools/home-scene/build-house-v3.mjs /tmp/v3-pbr
import { Document, NodeIO } from '@gltf-transform/core';
import { ALL_EXTENSIONS } from '@gltf-transform/extensions';
import { dedup, prune, reorder, meshopt } from '@gltf-transform/functions';
import { MeshoptEncoder, MeshoptDecoder } from 'meshoptimizer';
import sharp from 'sharp';
import fs from 'node:fs';
import path from 'node:path';

const REPO = path.resolve(import.meta.dirname, '../..');
const SCENE_DIR = path.join(REPO, 'website-static/assets/home/scene');
const PBR_DIR = process.argv[2] || '/tmp/v3-pbr';

await Promise.all([MeshoptEncoder.ready, MeshoptDecoder.ready]);
const io = new NodeIO()
  .registerExtensions(ALL_EXTENSIONS)
  .registerDependencies({ 'meshopt.encoder': MeshoptEncoder, 'meshopt.decoder': MeshoptDecoder });

// Exact hero placements (MUST match website-static/assets/world.js!)
export const PLACEMENTS = {
  sofa:     { src: 'sofa_v3_meshopt.glb',       pos: [-0.25, 0, -0.55],     rotY: 0 },
  armchair: { src: 'armchair_v3_meshopt.glb',   pos: [-2.05, 0, 0.85],      rotY: 36 },
  lamp:     { src: 'lamp_v3_meshopt.glb',       pos: [1.45, 0, -0.82],      rotY: -102 },
  mixer:    { src: 'kitchenaid_v3_meshopt.glb', pos: [4.95, 0.90, -0.32],   rotY: -56 },
  toaster:  { src: 'smeg_v3_meshopt.glb',       pos: [5.78, 0.90, -0.26],   rotY: -18 },
  jordan:   { src: 'jordan_v3_meshopt.glb',     pos: [9.95, 0.45, -1.08],   rotY: 28 },
  suitcase: { src: 'suitcase_v3.glb',           pos: [11.08, 0, -0.82],     rotY: -22 },
  peugeot:  { src: 'peugeot_v3_meshopt.glb',    pos: [16.45, 0, -0.15],     rotY: -28 },
  vespa:    { src: 'vespa_v3_meshopt.glb',      pos: [24.05, -0.02, -0.20], rotY: -46 },
};

/* ==================== Geometry Builder Helpers ==================== */
class MeshBuilder {
  constructor() {
    this.pos = [];
    this.nor = [];
    this.uv = [];
    this.col = [];
    this.ind = [];
  }
  addQuad(p0, p1, p2, p3, n, uvs, cols = null) {
    const base = this.pos.length / 3;
    const pts = [p0, p1, p2, p3];
    for (let i = 0; i < 4; i++) {
      this.pos.push(pts[i][0], pts[i][1], pts[i][2]);
      this.nor.push(n[0], n[1], n[2]);
      this.uv.push(uvs[i][0], uvs[i][1]);
      const c = cols ? cols[i] : [1, 1, 1, 1];
      this.col.push(c[0], c[1], c[2], c[3] ?? 1);
    }
    this.ind.push(base, base + 1, base + 2, base, base + 2, base + 3);
  }
  addBox(x0, y0, z0, x1, y1, z1, { uvScale = 1, bottomAO = 1, topAO = 1, skip = {} } = {}) {
    const dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
    const b = [bottomAO, bottomAO, bottomAO, 1], t = [topAO, topAO, topAO, 1];
    // +Y top
    if (!skip.top) this.addQuad(
      [x0, y1, z1], [x1, y1, z1], [x1, y1, z0], [x0, y1, z0],
      [0, 1, 0], [[0, 0], [dx / uvScale, 0], [dx / uvScale, dz / uvScale], [0, dz / uvScale]], [t, t, t, t]
    );
    // -Y bottom
    if (!skip.bottom) this.addQuad(
      [x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1],
      [0, -1, 0], [[0, 0], [dx / uvScale, 0], [dx / uvScale, dz / uvScale], [0, dz / uvScale]], [b, b, b, b]
    );
    // +Z front
    if (!skip.front) this.addQuad(
      [x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1],
      [0, 0, 1], [[0, 0], [dx / uvScale, 0], [dx / uvScale, dy / uvScale], [0, dy / uvScale]], [b, b, t, t]
    );
    // -Z back
    if (!skip.back) this.addQuad(
      [x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0],
      [0, 0, -1], [[0, 0], [dx / uvScale, 0], [dx / uvScale, dy / uvScale], [0, dy / uvScale]], [b, b, t, t]
    );
    // +X right
    if (!skip.right) this.addQuad(
      [x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1],
      [1, 0, 0], [[0, 0], [dz / uvScale, 0], [dz / uvScale, dy / uvScale], [0, dy / uvScale]], [b, b, t, t]
    );
    // -X left
    if (!skip.left) this.addQuad(
      [x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0],
      [-1, 0, 0], [[0, 0], [dz / uvScale, 0], [dz / uvScale, dy / uvScale], [0, dy / uvScale]], [b, b, t, t]
    );
  }
  addCylinder(cx, y0, y1, cz, rTop, rBot, segs = 16, { capTop = true, capBot = true, bottomAO = 1, topAO = 1 } = {}) {
    const b = [bottomAO, bottomAO, bottomAO, 1], t = [topAO, topAO, topAO, 1];
    for (let i = 0; i < segs; i++) {
      const a0 = (i / segs) * Math.PI * 2;
      const a1 = ((i + 1) / segs) * Math.PI * 2;
      const c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
      const nx = Math.cos((a0 + a1) / 2), nz = Math.sin((a0 + a1) / 2);
      this.addQuad(
        [cx + c0 * rBot, y0, cz + s0 * rBot],
        [cx + c1 * rBot, y0, cz + s1 * rBot],
        [cx + c1 * rTop, y1, cz + s1 * rTop],
        [cx + c0 * rTop, y1, cz + s0 * rTop],
        [nx, 0, nz],
        [[i / segs, 0], [(i + 1) / segs, 0], [(i + 1) / segs, 1], [i / segs, 1]],
        [b, b, t, t]
      );
      if (capTop) {
        const base = this.pos.length / 3;
        this.pos.push(cx, y1, cz, cx + c1 * rTop, y1, cz + s1 * rTop, cx + c0 * rTop, y1, cz + s0 * rTop);
        this.nor.push(0, 1, 0, 0, 1, 0, 0, 1, 0);
        this.uv.push(0.5, 0.5, 0.5 + c1 * 0.5, 0.5 + s1 * 0.5, 0.5 + c0 * 0.5, 0.5 + s0 * 0.5);
        this.col.push(...t, ...t, ...t);
        this.ind.push(base, base + 1, base + 2);
      }
      if (capBot) {
        const base = this.pos.length / 3;
        this.pos.push(cx, y0, cz, cx + c0 * rBot, y0, cz + s0 * rBot, cx + c1 * rBot, y0, cz + s1 * rBot);
        this.nor.push(0, -1, 0, 0, -1, 0, 0, -1, 0);
        this.uv.push(0.5, 0.5, 0.5 + c0 * 0.5, 0.5 + s0 * 0.5, 0.5 + c1 * 0.5, 0.5 + s1 * 0.5);
        this.col.push(...b, ...b, ...b);
        this.ind.push(base, base + 1, base + 2);
      }
    }
  }
  addFloorPlane(x0, z0, x1, z1, y) {
    this.addQuad(
      [x0, y, z1], [x1, y, z1], [x1, y, z0], [x0, y, z0],
      [0, 1, 0],
      [[0, 1], [1, 1], [1, 0], [0, 0]]
    );
  }
  toPrimitive(doc, buffer, material) {
    const acc = (type, arr, T) => doc.createAccessor().setType(type).setArray(new T(arr)).setBuffer(buffer);
    const prim = doc.createPrimitive()
      .setMaterial(material)
      .setAttribute('POSITION', acc('VEC3', this.pos, Float32Array))
      .setAttribute('NORMAL', acc('VEC3', this.nor, Float32Array))
      .setAttribute('TEXCOORD_0', acc('VEC2', this.uv, Float32Array))
      .setAttribute('COLOR_0', acc('VEC4', this.col, Float32Array));
    const IndexType = this.pos.length / 3 > 65535 ? Uint32Array : Uint16Array;
    prim.setIndices(acc('SCALAR', this.ind, IndexType));
    return prim;
  }
}

/* ==================== Contact Shadow Baker ==================== */
function mulMat(m, p) {
  return [
    m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12],
    m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13],
    m[2] * p[0] + m[6] * p[1] + m[10] * p[2] + m[14],
  ];
}

async function readModelTriangles(glbPath, pos, rotYDeg) {
  const doc = await io.read(glbPath);
  const ry = (rotYDeg || 0) * Math.PI / 180;
  const c = Math.cos(ry), s = Math.sin(ry);
  const tris = [];
  for (const node of doc.getRoot().listNodes()) {
    const mesh = node.getMesh();
    if (!mesh) continue;
    const wm = node.getWorldMatrix();
    for (const prim of mesh.listPrimitives()) {
      const mat = prim.getMaterial();
      if (mat && mat.getAlphaMode() === 'BLEND' && mat.getBaseColorFactor()[3] < 0.45) continue;
      const pAttr = prim.getAttribute('POSITION');
      const idx = prim.getIndices();
      const n = idx ? idx.getCount() : pAttr.getCount();
      const P = new Array(pAttr.getCount());
      const tmp = [0, 0, 0];
      for (let i = 0; i < pAttr.getCount(); i++) {
        const w = mulMat(wm, pAttr.getElement(i, tmp));
        P[i] = [c * w[0] + s * w[2] + pos[0], w[1] + pos[1], -s * w[0] + c * w[2] + pos[2]];
      }
      for (let t = 0; t < n; t += 3) {
        const a = idx ? idx.getScalar(t) : t;
        const b = idx ? idx.getScalar(t + 1) : t + 1;
        const d = idx ? idx.getScalar(t + 2) : t + 2;
        tris.push(P[a], P[b], P[d]);
      }
    }
  }
  return tris;
}

function rasterRectShadow(tris, W, H, x0, z0, x1, z1, falloff, floorY, sunShift = [0, 0]) {
  const g = new Float32Array(W * H);
  const px = x => ((x - x0) / (x1 - x0)) * W;
  const pz = z => ((z - z0) / (z1 - z0)) * H;
  for (let t = 0; t < tris.length; t += 3) {
    const A = tris[t], B = tris[t + 1], C = tris[t + 2];
    const ymin = Math.min(A[1], B[1], C[1]) - floorY;
    if (ymin > falloff * 5.5 || Math.max(A[1], B[1], C[1]) < floorY - 0.05) continue;
    const ax = px(A[0] + Math.max(0, A[1] - floorY) * sunShift[0]);
    const az = pz(A[2] + Math.max(0, A[1] - floorY) * sunShift[1]);
    const bx = px(B[0] + Math.max(0, B[1] - floorY) * sunShift[0]);
    const bz = pz(B[2] + Math.max(0, B[1] - floorY) * sunShift[1]);
    const qx = px(C[0] + Math.max(0, C[1] - floorY) * sunShift[0]);
    const qz = pz(C[2] + Math.max(0, C[1] - floorY) * sunShift[1]);
    const ix0 = Math.max(0, Math.floor(Math.min(ax, bx, qx)));
    const ix1 = Math.min(W - 1, Math.ceil(Math.max(ax, bx, qx)));
    const iz0 = Math.max(0, Math.floor(Math.min(az, bz, qz)));
    const iz1 = Math.min(H - 1, Math.ceil(Math.max(az, bz, qz)));
    if (ix1 < ix0 || iz1 < iz0) continue;
    const den = (bz - qz) * (ax - qx) + (qx - bx) * (az - qz);
    if (Math.abs(den) < 1e-9) continue;
    for (let j = iz0; j <= iz1; j++) {
      for (let i = ix0; i <= ix1; i++) {
        const X = i + 0.5, Z = j + 0.5;
        const l1 = ((bz - qz) * (X - qx) + (qx - bx) * (Z - qz)) / den;
        const l2 = ((qz - az) * (X - qx) + (ax - qx) * (Z - qz)) / den;
        const l3 = 1 - l1 - l2;
        if (l1 < -0.02 || l2 < -0.02 || l3 < -0.02) continue;
        const y = l1 * A[1] + l2 * B[1] + l3 * C[1] - floorY;
        const v = Math.exp(-Math.max(0, y) / falloff);
        if (v > g[j * W + i]) g[j * W + i] = v;
      }
    }
  }
  return g;
}

async function blurField(g, W, H, sigmaPx) {
  if (sigmaPx < 0.35) return g;
  const buf = Buffer.alloc(W * H);
  for (let i = 0; i < W * H; i++) buf[i] = Math.round(Math.min(1, g[i]) * 255);
  const out = await sharp(buf, { raw: { width: W, height: H, channels: 1 } })
    .blur(Math.max(0.35, sigmaPx))
    .extractChannel(0)
    .raw()
    .toBuffer();
  const r = new Float32Array(W * H);
  for (let i = 0; i < W * H; i++) r[i] = out[i] / 255;
  return r;
}

async function bakeFloorTexture({
  pbrColorFile, tileSize, tint = [1, 1, 1], W, H, x0, z0, x1, z1, floorY = 0,
  tris = [], boxAO = [], wallEdges = [],
  ambFalloff = 0.42, ambBlurM = 0.18, ambStrength = 0.56,
  conFalloff = 0.04, conBlurM = 0.022, conStrength = 0.68,
  sunShift = [0, 0], sunStrength = 0, sunFalloff = 0.9, sunBlurM = 0.05,
  quality = 82,
}) {
  const fw = 512;
  const tile = await sharp(pbrColorFile).resize(fw, fw).removeAlpha().raw().toBuffer();
  const mpp = ((x1 - x0) / W + (z1 - z0) / H) * 0.5;
  const amb = tris.length ? await blurField(rasterRectShadow(tris, W, H, x0, z0, x1, z1, ambFalloff, floorY), W, H, ambBlurM / mpp) : new Float32Array(W * H);
  const con = tris.length ? await blurField(rasterRectShadow(tris, W, H, x0, z0, x1, z1, conFalloff, floorY), W, H, conBlurM / mpp) : new Float32Array(W * H);
  const sun = (tris.length && sunStrength > 0) ? await blurField(rasterRectShadow(tris, W, H, x0, z0, x1, z1, sunFalloff, floorY, sunShift), W, H, sunBlurM / mpp) : null;

  const rgb = Buffer.alloc(W * H * 3);
  for (let j = 0; j < H; j++) {
    const z = z0 + ((j + 0.5) / H) * (z1 - z0);
    for (let i = 0; i < W; i++) {
      const x = x0 + ((i + 0.5) / W) * (x1 - x0);
      const u = (((x / tileSize) % 1) + 1) % 1;
      const v = (((z / tileSize) % 1) + 1) % 1;
      const k = (Math.floor(v * fw) * fw + Math.floor(u * fw)) * 3;
      let occ = ambStrength * amb[j * W + i] + conStrength * con[j * W + i];
      if (sun) occ = Math.max(occ, sunStrength * sun[j * W + i]);
      // Soft architectural AO under built-in boxes (island, bench, stools, curbs)
      for (const b of boxAO) {
        const dx = Math.max(b.x0 - x, 0, x - b.x1);
        const dz = Math.max(b.z0 - z, 0, z - b.z1);
        const dist = Math.hypot(dx, dz);
        if (dist < b.radius) {
          const s = (1 - dist / b.radius);
          occ = Math.max(occ, b.strength * s * s);
        }
      }
      // Subtle ambient occlusion along interior walls
      for (const w of wallEdges) {
        const d = w.axis === 'z' ? Math.abs(z - w.val) : Math.abs(x - w.val);
        if (d < w.radius && x >= (w.minX ?? -999) && x <= (w.maxX ?? 999) && z >= (w.minZ ?? -999) && z <= (w.maxZ ?? 999)) {
          const s = 1 - d / w.radius;
          occ = Math.max(occ, w.strength * s * s);
        }
      }
      const shade = 1 - Math.min(0.88, occ);
      const o = (j * W + i) * 3;
      rgb[o]     = Math.max(0, Math.min(255, Math.round(tile[k]     * tint[0] * shade)));
      rgb[o + 1] = Math.max(0, Math.min(255, Math.round(tile[k + 1] * tint[1] * shade)));
      rgb[o + 2] = Math.max(0, Math.min(255, Math.round(tile[k + 2] * tint[2] * shade)));
    }
  }
  return sharp(rgb, { raw: { width: W, height: H, channels: 3 } }).jpeg({ quality, mozjpeg: true }).toBuffer();
}

async function makeTiledPbrMat(doc, name, { colorFile, normalFile, roughFile, size = 512, tint = [1, 1, 1], roughness = 0.8, metallic = 0, quality = 78 }) {
  const mat = doc.createMaterial(name).setRoughnessFactor(roughness).setMetallicFactor(metallic);
  if (colorFile) {
    const { data, info } = await sharp(colorFile).resize(size, size).removeAlpha().raw().toBuffer({ resolveWithObject: true });
    if (tint[0] !== 1 || tint[1] !== 1 || tint[2] !== 1) {
      for (let i = 0; i < data.length; i += 3) {
        data[i] = Math.min(255, Math.round(data[i] * tint[0]));
        data[i + 1] = Math.min(255, Math.round(data[i + 1] * tint[1]));
        data[i + 2] = Math.min(255, Math.round(data[i + 2] * tint[2]));
      }
    }
    const buf = await sharp(data, { raw: info }).jpeg({ quality, mozjpeg: true }).toBuffer();
    const tex = doc.createTexture(`${name}-col`).setImage(buf).setMimeType('image/jpeg');
    mat.setBaseColorTexture(tex);
  }
  if (normalFile) {
    const buf = await sharp(normalFile).resize(size, size).removeAlpha().jpeg({ quality: quality + 2, mozjpeg: true }).toBuffer();
    const tex = doc.createTexture(`${name}-nor`).setImage(buf).setMimeType('image/jpeg');
    mat.setNormalTexture(tex).setNormalScale(0.65);
  }
  if (roughFile) {
    // glTF metallicRoughness reads Roughness from G channel and Metallic from B channel
    const { data, info } = await sharp(roughFile).resize(size, size).grayscale().raw().toBuffer({ resolveWithObject: true });
    const mr = Buffer.alloc(info.width * info.height * 3);
    for (let i = 0; i < data.length; i++) {
      mr[3 * i] = 255;
      mr[3 * i + 1] = data[i];
      mr[3 * i + 2] = 0;
    }
    const buf = await sharp(mr, { raw: { width: info.width, height: info.height, channels: 3 } }).jpeg({ quality: quality - 4, mozjpeg: true }).toBuffer();
    const tex = doc.createTexture(`${name}-mr`).setImage(buf).setMimeType('image/jpeg');
    mat.setMetallicRoughnessTexture(tex).setRoughnessFactor(roughness).setMetallicFactor(metallic);
  }
  return mat;
}

async function writeGlb(doc, outName) {
  await doc.transform(prune(), dedup(), reorder({ encoder: MeshoptEncoder }), meshopt({ encoder: MeshoptEncoder, level: 'medium' }));
  const outPath = path.join(SCENE_DIR, outName);
  await io.write(outPath, doc);
  let tris = 0;
  for (const m of doc.getRoot().listMeshes()) for (const p of m.listPrimitives()) tris += (p.getIndices()?.getCount() ?? 0) / 3;
  console.log(`${outName.padEnd(32)} ${(fs.statSync(outPath).size / 1024).toFixed(0).padStart(5)} KB  ${String(Math.round(tris)).padStart(6)} tris`);
}

/* ==================== 1. Procedural Cabin Suitcase (55 x 40 x 20 cm) ==================== */
async function buildSuitcase() {
  const doc = new Document();
  const buf = doc.createBuffer();
  const scene = doc.createScene('suitcase');

  const matShell = doc.createMaterial('Suitcase_Shell').setBaseColorFactor([0.22, 0.25, 0.29, 1]).setMetallicFactor(0.42).setRoughnessFactor(0.32);
  const matAlum  = doc.createMaterial('Suitcase_Aluminum').setBaseColorFactor([0.78, 0.80, 0.83, 1]).setMetallicFactor(0.92).setRoughnessFactor(0.22);
  const matTrim  = doc.createMaterial('Suitcase_Rubber').setBaseColorFactor([0.05, 0.05, 0.055, 1]).setMetallicFactor(0.05).setRoughnessFactor(0.62);
  const matGrip  = doc.createMaterial('Suitcase_Leather').setBaseColorFactor([0.16, 0.11, 0.08, 1]).setMetallicFactor(0.0, 0).setRoughnessFactor(0.55);

  const bShell = new MeshBuilder();
  const bAlum  = new MeshBuilder();
  const bTrim  = new MeshBuilder();
  const bGrip  = new MeshBuilder();

  // Exact IATA cabin dimensions: width 0.39m, depth 0.20m, height 0.55m (wheels 0..0.055, body 0.055..0.545)
  const W = 0.195, D = 0.10, yBot = 0.055, yTop = 0.545;
  // Main hardshell core
  bShell.addBox(-W, yBot, -D, W, yTop, D, { bottomAO: 0.78, topAO: 1 });
  // Signature vertical ribbed polycarbonate grooves (front & back)
  for (let i = -4; i <= 4; i++) {
    const x = i * 0.038;
    bShell.addBox(x - 0.008, yBot + 0.03, D, x + 0.008, yTop - 0.03, D + 0.006, { bottomAO: 0.85 });
    bShell.addBox(x - 0.008, yBot + 0.03, -D - 0.006, x + 0.008, yTop - 0.03, -D, { bottomAO: 0.85 });
  }
  // Center anodized aluminum frame & clasp strip
  bAlum.addBox(-W - 0.004, yBot - 0.002, -0.011, W + 0.004, yTop + 0.002, 0.011);
  // 8 Riveted aluminum corner bumper guards
  for (const sx of [-1, 1]) for (const sy of [yBot, yTop]) for (const sz of [-1, 1]) {
    const x0 = sx < 0 ? -W - 0.006 : W - 0.034;
    const x1 = sx < 0 ? -W + 0.034 : W + 0.006;
    const y0 = sy === yBot ? yBot - 0.005 : yTop - 0.035;
    const y1 = sy === yBot ? yBot + 0.035 : yTop + 0.005;
    const z0 = sz < 0 ? -D - 0.006 : D - 0.030;
    const z1 = sz < 0 ? -D + 0.030 : D + 0.006;
    bAlum.addBox(x0, y0, z0, x1, y1, z1);
  }
  // Dual TSA locks on the right edge
  for (const ly of [0.20, 0.40]) {
    bTrim.addBox(W, ly - 0.028, -0.018, W + 0.010, ly + 0.028, 0.018);
    bAlum.addBox(W + 0.006, ly - 0.016, -0.010, W + 0.012, ly + 0.016, 0.010);
  }
  // Top stitched leather carry handle
  bGrip.addBox(-0.072, yTop + 0.012, -0.013, 0.072, yTop + 0.030, 0.013);
  bAlum.addBox(-0.082, yTop, -0.015, -0.064, yTop + 0.028, 0.015);
  bAlum.addBox(0.064, yTop, -0.015, 0.082, yTop + 0.028, 0.015);
  // Side carry handle
  bGrip.addBox(W + 0.010, 0.25, -0.012, W + 0.026, 0.35, 0.012);
  // Extended dual-rod telescopic aluminum handle (iconic travel silhouette!)
  const tH = 0.78;
  bAlum.addCylinder(-0.068, yTop, tH, -0.055, 0.0075, 0.0085, 12);
  bAlum.addCylinder(0.068, yTop, tH, -0.055, 0.0075, 0.0085, 12);
  bTrim.addBox(-0.084, tH - 0.012, -0.069, 0.084, tH + 0.016, -0.041);
  bAlum.addBox(-0.032, tH + 0.014, -0.062, 0.032, tH + 0.019, -0.048); // release button
  // 4 Dual-wheel 360° spinners resting flush on y = 0.000
  for (const wx of [-W + 0.036, W - 0.036]) {
    for (const wz of [-D + 0.032, D - 0.032]) {
      bTrim.addCylinder(wx, 0.024, yBot + 0.005, wz, 0.016, 0.014, 12, { bottomAO: 0.5 });
      bTrim.addBox(wx - 0.018, 0.0, wz - 0.018, wx - 0.004, 0.036, wz + 0.018, { bottomAO: 0.4 });
      bTrim.addBox(wx + 0.004, 0.0, wz - 0.018, wx + 0.018, 0.036, wz + 0.018, { bottomAO: 0.4 });
      bAlum.addCylinder(wx, 0.012, 0.024, wz, 0.007, 0.007, 10);
    }
  }

  const mesh = doc.createMesh('Suitcase')
    .addPrimitive(bShell.toPrimitive(doc, buf, matShell))
    .addPrimitive(bAlum.toPrimitive(doc, buf, matAlum))
    .addPrimitive(bTrim.toPrimitive(doc, buf, matTrim))
    .addPrimitive(bGrip.toPrimitive(doc, buf, matGrip));
  scene.addChild(doc.createNode('Suitcase').setMesh(mesh));
  await writeGlb(doc, 'suitcase_v3.glb');
}

/* ==================== 2. Interior House (Salon + Kitchen Island + Entryway + Verrière) ==================== */
async function buildInterior() {
  const doc = new Document();
  const buf = doc.createBuffer();
  const scene = doc.createScene('house-interior');

  // Load hero triangles for surgical floor / island / bench contact shadows
  const trisFloor = [
    ...(await readModelTriangles(path.join(SCENE_DIR, PLACEMENTS.sofa.src), PLACEMENTS.sofa.pos, PLACEMENTS.sofa.rotY)),
    ...(await readModelTriangles(path.join(SCENE_DIR, PLACEMENTS.armchair.src), PLACEMENTS.armchair.pos, PLACEMENTS.armchair.rotY)),
    ...(await readModelTriangles(path.join(SCENE_DIR, PLACEMENTS.lamp.src), PLACEMENTS.lamp.pos, PLACEMENTS.lamp.rotY)),
    ...(await readModelTriangles(path.join(SCENE_DIR, PLACEMENTS.suitcase.src), PLACEMENTS.suitcase.pos, PLACEMENTS.suitcase.rotY)),
  ];
  const trisIsland = [
    ...(await readModelTriangles(path.join(SCENE_DIR, PLACEMENTS.mixer.src), PLACEMENTS.mixer.pos, PLACEMENTS.mixer.rotY)),
    ...(await readModelTriangles(path.join(SCENE_DIR, PLACEMENTS.toaster.src), PLACEMENTS.toaster.pos, PLACEMENTS.toaster.rotY)),
  ];
  const trisBench = await readModelTriangles(path.join(SCENE_DIR, PLACEMENTS.jordan.src), PLACEMENTS.jordan.pos, PLACEMENTS.jordan.rotY);

  // Baked continuous oak floor (x: -4.6 .. 12.5, z: -3.8 .. 4.4)
  const floorJpg = await bakeFloorTexture({
    pbrColorFile: path.join(PBR_DIR, 'WoodFloor043/WoodFloor043_1K-JPG_Color.jpg'),
    tileSize: 1.85,
    tint: [0.88, 0.84, 0.79],
    W: 1536, H: 768,
    x0: -4.6, z0: -3.8, x1: 12.5, z1: 4.4, floorY: 0,
    tris: trisFloor,
    boxAO: [
      { x0: 4.30, z0: -0.74, x1: 6.50, z1: 0.14, radius: 0.36, strength: 0.62 }, // Kitchen island base
      { x0: 4.65, z0: -1.16, x1: 5.05, z1: -0.86, radius: 0.22, strength: 0.48 }, // Stool 1
      { x0: 5.75, z0: -1.16, x1: 6.15, z1: -0.86, radius: 0.22, strength: 0.48 }, // Stool 2
      { x0: 9.38, z0: -1.30, x1: 10.82, z1: -0.88, radius: 0.26, strength: 0.50 }, // Entryway bench
    ],
    wallEdges: [
      { axis: 'z', val: -3.8, radius: 0.55, strength: 0.38 },
      { axis: 'x', val: -4.6, radius: 0.55, strength: 0.38 },
      { axis: 'x', val: 12.5, radius: 0.42, strength: 0.34, minZ: -3.8, maxZ: 1.6 },
    ],
    ambFalloff: 0.44, ambBlurM: 0.18, ambStrength: 0.54,
    conFalloff: 0.045, conBlurM: 0.025, conStrength: 0.72,
    quality: 82,
  });
  const matFloor = doc.createMaterial('Oak_Floor_Baked')
    .setBaseColorTexture(doc.createTexture('oak-floor-baked').setImage(floorJpg).setMimeType('image/jpeg'))
    .setRoughnessFactor(0.62).setMetallicFactor(0);
  matFloor.getBaseColorTextureInfo().setWrapS(33071).setWrapT(33071);

  // Baked woven wool area rug under Salon sofa + armchair (x: -2.75 .. 1.90, z: -1.35 .. 1.85, y: 0.008)
  const rugJpg = await bakeFloorTexture({
    pbrColorFile: path.join(PBR_DIR, 'Plaster001/Plaster001_1K-JPG_Color.jpg'),
    tileSize: 0.65,
    tint: [0.79, 0.75, 0.69],
    W: 768, H: 512,
    x0: -2.75, z0: -1.35, x1: 1.90, z1: 1.85, floorY: 0.008,
    tris: trisFloor,
    ambFalloff: 0.40, ambBlurM: 0.16, ambStrength: 0.54,
    conFalloff: 0.04, conBlurM: 0.022, conStrength: 0.74,
    quality: 80,
  });
  const matRug = doc.createMaterial('Salon_Rug')
    .setBaseColorTexture(doc.createTexture('salon-rug-baked').setImage(rugJpg).setMimeType('image/jpeg'))
    .setRoughnessFactor(0.94).setMetallicFactor(0);
  matRug.getBaseColorTextureInfo().setWrapS(33071).setWrapT(33071);

  // Baked honed travertine kitchen island top (x: 4.25 .. 6.55, z: -0.78 .. 0.18, y: 0.90)
  const islandTopJpg = await bakeFloorTexture({
    pbrColorFile: path.join(PBR_DIR, 'Marble006/Marble006_1K-JPG_Color.jpg'),
    tileSize: 1.4,
    tint: [0.91, 0.88, 0.83],
    W: 768, H: 384,
    x0: 4.25, z0: -0.78, x1: 6.55, z1: 0.18, floorY: 0.90,
    tris: trisIsland,
    ambFalloff: 0.18, ambBlurM: 0.06, ambStrength: 0.50,
    conFalloff: 0.018, conBlurM: 0.010, conStrength: 0.72,
    quality: 84,
  });
  const matIslandTop = doc.createMaterial('Travertine_Top_Baked')
    .setBaseColorTexture(doc.createTexture('travertine-top-baked').setImage(islandTopJpg).setMimeType('image/jpeg'))
    .setRoughnessFactor(0.42).setMetallicFactor(0);
  matIslandTop.getBaseColorTextureInfo().setWrapS(33071).setWrapT(33071);

  // Baked oak entryway bench top (x: 9.38 .. 10.82, z: -1.30 .. -0.86, y: 0.45)
  const benchTopJpg = await bakeFloorTexture({
    pbrColorFile: path.join(PBR_DIR, 'WoodFloor043/WoodFloor043_1K-JPG_Color.jpg'),
    tileSize: 1.2,
    tint: [0.85, 0.78, 0.70],
    W: 512, H: 256,
    x0: 9.38, z0: -1.30, x1: 10.82, z1: -0.86, floorY: 0.45,
    tris: trisBench,
    ambFalloff: 0.12, ambBlurM: 0.04, ambStrength: 0.48,
    conFalloff: 0.014, conBlurM: 0.008, conStrength: 0.72,
    quality: 84,
  });
  const matBenchTop = doc.createMaterial('Bench_Top_Baked')
    .setBaseColorTexture(doc.createTexture('bench-top-baked').setImage(benchTopJpg).setMimeType('image/jpeg'))
    .setRoughnessFactor(0.58).setMetallicFactor(0);
  matBenchTop.getBaseColorTextureInfo().setWrapS(33071).setWrapT(33071);

  // Shared ambientCG tiled PBR materials
  const matWall = await makeTiledPbrMat(doc, 'Loft_Plaster', {
    colorFile: path.join(PBR_DIR, 'Plaster001/Plaster001_1K-JPG_Color.jpg'),
    normalFile: path.join(PBR_DIR, 'Plaster001/Plaster001_1K-JPG_NormalGL.jpg'),
    roughFile: path.join(PBR_DIR, 'Plaster001/Plaster001_1K-JPG_Roughness.jpg'),
    size: 512, tint: [0.86, 0.83, 0.78], roughness: 0.90,
  });
  const matMarbleSide = await makeTiledPbrMat(doc, 'Travertine_Side', {
    colorFile: path.join(PBR_DIR, 'Marble006/Marble006_1K-JPG_Color.jpg'),
    normalFile: path.join(PBR_DIR, 'Marble006/Marble006_1K-JPG_NormalGL.jpg'),
    size: 512, tint: [0.88, 0.85, 0.80], roughness: 0.45,
  });
  const matOakTimber = await makeTiledPbrMat(doc, 'Oak_Timber', {
    colorFile: path.join(PBR_DIR, 'WoodFloor043/WoodFloor043_1K-JPG_Color.jpg'),
    size: 512, tint: [0.76, 0.68, 0.59], roughness: 0.62,
  });
  const matSteel = doc.createMaterial('Black_Steel').setBaseColorFactor([0.045, 0.048, 0.054, 1]).setMetallicFactor(0.82).setRoughnessFactor(0.36);
  const matGlass = doc.createMaterial('Verriere_Glass').setBaseColorFactor([0.78, 0.86, 0.90, 0.14]).setMetallicFactor(0.05).setRoughnessFactor(0.06).setAlphaMode('BLEND');
  const matBoucle = doc.createMaterial('Stool_Boucle').setBaseColorFactor([0.84, 0.80, 0.74, 1]).setMetallicFactor(0).setRoughnessFactor(0.92);
  const matBrass = doc.createMaterial('Warm_Brass').setBaseColorFactor([0.78, 0.64, 0.36, 1]).setMetallicFactor(0.90).setRoughnessFactor(0.28);

  const bFloor = new MeshBuilder();
  const bRug = new MeshBuilder();
  const bWall = new MeshBuilder();
  const bSteel = new MeshBuilder();
  const bGlass = new MeshBuilder();
  const bIslandTop = new MeshBuilder();
  const bMarbleSide = new MeshBuilder();
  const bOak = new MeshBuilder();
  const bBenchTop = new MeshBuilder();
  const bBoucle = new MeshBuilder();
  const bBrass = new MeshBuilder();

  // --- Interior Floor Slab ---
  bFloor.addFloorPlane(-4.6, -3.8, 12.5, 4.4, 0);
  // Underside thickness skirt for Chapter 6 isometric maquette cutaway!
  bSteel.addBox(-4.62, -0.18, -3.92, 12.5, -0.002, 4.42, { bottomAO: 0.6 });

  // --- Salon Woven Rug ---
  bRug.addFloorPlane(-2.75, -1.35, 1.90, 1.85, 0.008);
  bBoucle.addBox(-2.75, 0.0, -1.35, 1.90, 0.0075, 1.85, { skip: { top: true, bottom: true } });

  // --- Architectural Walls (H = 3.25m, thickness = 0.22m) ---
  const H = 3.25;
  // West wall (x = -4.6)
  bWall.addBox(-4.82, 0, -4.02, -4.6, H, 4.4, { uvScale: 2.4, bottomAO: 0.68, topAO: 0.96 });
  // Baseboard west
  bSteel.addBox(-4.60, 0, -3.80, -4.58, 0.11, 4.40, { bottomAO: 0.6 });
  // Framed minimalist gallery print on west wall (gives architectural polish behind armchair)
  bOak.addBox(-4.60, 1.32, -0.95, -4.54, 2.28, 0.45);
  bBoucle.addBox(-4.54, 1.38, -0.89, -4.53, 2.22, 0.39);

  // North back wall (z = -3.8) with tall industrial picture window at x ∈ [-1.6, 2.6], y ∈ [0.62, 2.90]
  bWall.addBox(-4.6, 0, -4.02, -1.6, H, -3.8, { uvScale: 2.4, bottomAO: 0.68 });
  bWall.addBox(-1.6, 0, -4.02, 2.6, 0.62, -3.8, { uvScale: 2.4, bottomAO: 0.68 }); // below window
  bWall.addBox(-1.6, 2.90, -4.02, 2.6, H, -3.8, { uvScale: 2.4, bottomAO: 0.88 }); // header above window
  bWall.addBox(2.6, 0, -4.02, 12.5, H, -3.8, { uvScale: 2.4, bottomAO: 0.68 }); // kitchen + entryway back wall
  // Window sill & black-steel mullions for loft picture window
  bOak.addBox(-1.62, 0.60, -4.06, 2.62, 0.64, -3.72);
  bSteel.addBox(-1.62, 0.62, -3.96, -1.56, 2.90, -3.86);
  bSteel.addBox(2.56, 0.62, -3.96, 2.62, 2.90, -3.86);
  bSteel.addBox(-1.62, 2.86, -3.96, 2.62, 2.92, -3.86);
  for (const mx of [-0.55, 0.50, 1.55]) bSteel.addBox(mx - 0.022, 0.62, -3.95, mx + 0.022, 2.90, -3.87);
  bSteel.addBox(-1.60, 1.78, -3.95, 2.60, 1.82, -3.87);
  bGlass.addBox(-1.58, 0.64, -3.92, 2.58, 2.88, -3.90);

  // Baseboards along north wall
  bSteel.addBox(-4.6, 0, -3.80, 12.5, 0.11, -3.78, { bottomAO: 0.6 });

  // Kitchen subtle architectural backdrop: honed travertine backsplash ledge + floating oak shelf on north wall
  bMarbleSide.addBox(4.05, 0.90, -3.80, 7.55, 1.50, -3.75, { uvScale: 1.4, bottomAO: 0.84 });
  bOak.addBox(4.05, 1.62, -3.80, 7.55, 1.68, -3.54, { bottomAO: 0.78 });
  // Subtle culinary architectural props on back shelf (clean ceramic bowls/cylinders — NOT Khronos vases!)
  bBoucle.addCylinder(4.55, 1.68, 1.88, -3.66, 0.08, 0.07, 14);
  bBoucle.addCylinder(6.80, 1.68, 1.80, -3.66, 0.11, 0.09, 14);

  // Entryway vertical oak acoustic slat accent wall behind the bench (x: 9.05 .. 11.45)
  bSteel.addBox(9.02, 0.11, -3.80, 11.48, 2.85, -3.785); // dark felt backing
  for (let x = 9.08; x <= 11.42; x += 0.11) {
    bOak.addBox(x, 0.11, -3.785, x + 0.052, 2.85, -3.745, { uvScale: 1.5, bottomAO: 0.72 });
  }
  // Minimalist brass coat pegs on slat wall
  for (const px of [9.52, 9.85, 10.18, 10.51]) {
    bBrass.addCylinder(px, 1.68, 1.73, -3.71, 0.018, 0.014, 10);
  }

  // --- Verrière Industrial Steel & Glass Partition (x = 12.5, dividing Entryway & Garage) ---
  // Solid lower wainscoting + steel frame from z = -3.8 to z = +1.55 (leaving open doorway z = 1.55..3.05)
  bSteel.addBox(12.44, 0, -3.80, 12.56, 0.72, 1.55, { bottomAO: 0.65 });
  bSteel.addBox(12.44, 2.90, -3.80, 12.56, H, 4.40, { bottomAO: 0.85 }); // full header beam
  bSteel.addBox(12.44, 0, 3.05, 12.56, H, 4.40, { bottomAO: 0.65 }); // south jamb pier
  // Mullions
  for (const mz of [-3.76, -2.44, -1.12, 0.20, 1.52]) {
    bSteel.addBox(12.45, 0.72, mz - 0.03, 12.55, 2.90, mz + 0.03);
  }
  for (const my of [1.45, 2.18]) {
    bSteel.addBox(12.46, my - 0.02, -3.80, 12.54, my + 0.02, 1.55);
  }
  bGlass.addBox(12.49, 0.72, -3.76, 12.51, 2.90, 1.52);

  // --- CHAPTER 2: Honed Travertine & Fluted-Oak Kitchen Island (x: 4.25..6.55, z: -0.78..0.18, top y=0.90) ---
  // Recessed dark toe-kick
  bSteel.addBox(4.36, 0, -0.68, 6.44, 0.085, 0.08, { bottomAO: 0.45 });
  // Oak cabinet body
  bOak.addBox(4.31, 0.085, -0.73, 6.49, 0.84, 0.13, { uvScale: 1.4, bottomAO: 0.76, topAO: 0.94 });
  // Vertical fluted oak slats on front & back of island
  for (let fx = 4.35; fx <= 6.45; fx += 0.075) {
    bOak.addBox(fx, 0.095, 0.13, fx + 0.038, 0.835, 0.148, { uvScale: 1.0, bottomAO: 0.75 });
    bOak.addBox(fx, 0.095, -0.748, fx + 0.038, 0.835, -0.73, { uvScale: 1.0, bottomAO: 0.75 });
  }
  // Honed travertine countertop slab (with baked KitchenAid + SMEG contact shadows on top!)
  bIslandTop.addFloorPlane(4.25, -0.78, 6.55, 0.18, 0.90);
  bMarbleSide.addBox(4.25, 0.84, -0.78, 6.55, 0.899, 0.18, { uvScale: 1.2, skip: { top: true }, bottomAO: 0.82 });
  // Subtle waterfall travertine end caps
  bMarbleSide.addBox(4.25, 0, -0.78, 4.31, 0.84, 0.18, { uvScale: 1.2, bottomAO: 0.65 });
  bMarbleSide.addBox(6.49, 0, -0.78, 6.55, 0.84, 0.18, { uvScale: 1.2, bottomAO: 0.65 });

  // Two sculptural architectural bar stools tucked behind the island (z = -1.02)
  for (const sx of [4.85, 5.95]) {
    const sz = -1.02;
    // Matte-black steel 4-leg sled frame + footrest
    for (const lx of [-0.15, 0.15]) for (const lz of [-0.15, 0.15]) {
      bSteel.addCylinder(sx + lx, 0, 0.63, sz + lz, 0.012, 0.014, 10, { bottomAO: 0.5 });
    }
    bSteel.addBox(sx - 0.15, 0.22, sz - 0.16, sx + 0.15, 0.24, sz - 0.14);
    bSteel.addBox(sx - 0.15, 0.22, sz + 0.14, sx + 0.15, 0.24, sz + 0.16);
    bSteel.addBox(sx - 0.16, 0.22, sz - 0.15, sx - 0.14, 0.24, sz + 0.15);
    bSteel.addBox(sx + 0.14, 0.22, sz - 0.15, sx + 0.16, 0.24, sz + 0.15);
    // Warm bouclé upholstered round seat cushion + low backrest
    bBoucle.addCylinder(sx, 0.62, 0.68, sz, 0.185, 0.18, 18, { bottomAO: 0.8 });
    bOak.addBox(sx - 0.17, 0.68, sz - 0.19, sx + 0.17, 0.80, sz - 0.155, { uvScale: 0.8 });
  }

  // --- CHAPTER 3: Solid Oak Entryway Bench (x: 9.38..10.82, z: -1.30..-0.86, top y=0.45) ---
  bBenchTop.addFloorPlane(9.38, -1.30, 10.82, -0.86, 0.45);
  bOak.addBox(9.38, 0.405, -1.30, 10.82, 0.449, -0.86, { uvScale: 1.1, skip: { top: true }, bottomAO: 0.82 });
  // Solid slab legs & lower slatted shoe rail
  bOak.addBox(9.46, 0, -1.26, 9.52, 0.405, -0.90, { uvScale: 1.0, bottomAO: 0.58 });
  bOak.addBox(10.68, 0, -1.26, 10.74, 0.405, -0.90, { uvScale: 1.0, bottomAO: 0.58 });
  bOak.addBox(9.52, 0.13, -1.18, 10.68, 0.16, -0.98, { uvScale: 1.0, bottomAO: 0.72 });

  const mesh = doc.createMesh('House_Interior')
    .addPrimitive(bFloor.toPrimitive(doc, buf, matFloor))
    .addPrimitive(bRug.toPrimitive(doc, buf, matRug))
    .addPrimitive(bWall.toPrimitive(doc, buf, matWall))
    .addPrimitive(bSteel.toPrimitive(doc, buf, matSteel))
    .addPrimitive(bGlass.toPrimitive(doc, buf, matGlass))
    .addPrimitive(bIslandTop.toPrimitive(doc, buf, matIslandTop))
    .addPrimitive(bMarbleSide.toPrimitive(doc, buf, matMarbleSide))
    .addPrimitive(bOak.toPrimitive(doc, buf, matOakTimber))
    .addPrimitive(bBenchTop.toPrimitive(doc, buf, matBenchTop))
    .addPrimitive(bBoucle.toPrimitive(doc, buf, matBoucle))
    .addPrimitive(bBrass.toPrimitive(doc, buf, matBrass));

  scene.addChild(doc.createNode('House_Interior').setMesh(mesh));
  await writeGlb(doc, 'house_interior_v3.glb');
}

/* ==================== 3. Exterior Wing (Glazed Garage + Sunlit Paved Courtyard) ==================== */
async function buildExterior() {
  const doc = new Document();
  const buf = doc.createBuffer();
  const scene = doc.createScene('house-exterior');

  const trisPeugeot = await readModelTriangles(path.join(SCENE_DIR, PLACEMENTS.peugeot.src), PLACEMENTS.peugeot.pos, PLACEMENTS.peugeot.rotY);
  const trisVespa = await readModelTriangles(path.join(SCENE_DIR, PLACEMENTS.vespa.src), PLACEMENTS.vespa.pos, PLACEMENTS.vespa.rotY);

  // Polished concrete garage floor (x: 12.5 .. 20.5, z: -3.8 .. 4.4, y: 0) with deep under-chassis + 4-tire contact shadow!
  const garageFloorJpg = await bakeFloorTexture({
    pbrColorFile: path.join(PBR_DIR, 'Concrete034/Concrete034_1K-JPG_Color.jpg'),
    tileSize: 2.2,
    tint: [0.74, 0.73, 0.70],
    W: 1024, H: 1024,
    x0: 12.5, z0: -3.8, x1: 20.5, z1: 4.4, floorY: 0,
    tris: trisPeugeot,
    wallEdges: [
      { axis: 'z', val: -3.8, radius: 0.65, strength: 0.42 },
      { axis: 'x', val: 12.5, radius: 0.45, strength: 0.36, minZ: -3.8, maxZ: 1.6 },
    ],
    ambFalloff: 0.58, ambBlurM: 0.24, ambStrength: 0.64,
    conFalloff: 0.075, conBlurM: 0.032, conStrength: 0.80,
    quality: 84,
  });
  const matGarageFloor = doc.createMaterial('Garage_Concrete_Baked')
    .setBaseColorTexture(doc.createTexture('garage-floor-baked').setImage(garageFloorJpg).setMimeType('image/jpeg'))
    .setRoughnessFactor(0.36).setMetallicFactor(0.04);
  matGarageFloor.getBaseColorTextureInfo().setWrapS(33071).setWrapT(33071);

  // Sunlit cobblestone courtyard floor (x: 20.5 .. 29.0, z: -4.2 .. 5.2, y: -0.02) with crisp solar + contact shadow under Vespa!
  const courtFloorJpg = await bakeFloorTexture({
    pbrColorFile: path.join(PBR_DIR, 'PavingStones131/PavingStones131_1K-JPG_Color.jpg'),
    tileSize: 2.0,
    tint: [0.88, 0.85, 0.80],
    W: 1024, H: 1024,
    x0: 20.5, z0: -4.2, x1: 29.0, z1: 5.2, floorY: -0.02,
    tris: trisVespa,
    boxAO: [
      { x0: 21.10, z0: -3.65, x1: 22.15, z1: -3.05, radius: 0.30, strength: 0.55 }, // Courtyard planter
    ],
    wallEdges: [
      { axis: 'z', val: -3.8, radius: 0.60, strength: 0.45 },
      { axis: 'x', val: 28.8, radius: 0.60, strength: 0.42, minZ: -3.8, maxZ: 2.8 },
    ],
    ambFalloff: 0.38, ambBlurM: 0.14, ambStrength: 0.46,
    conFalloff: 0.045, conBlurM: 0.018, conStrength: 0.78,
    sunShift: [0.45, -0.32], sunStrength: 0.52, sunFalloff: 1.15, sunBlurM: 0.045,
    quality: 82,
  });
  const matCourtFloor = doc.createMaterial('Courtyard_Cobble_Baked')
    .setBaseColorTexture(doc.createTexture('court-floor-baked').setImage(courtFloorJpg).setMimeType('image/jpeg'))
    .setRoughnessFactor(0.84).setMetallicFactor(0);
  matCourtFloor.getBaseColorTextureInfo().setWrapS(33071).setWrapT(33071);

  const matGarageWall = await makeTiledPbrMat(doc, 'Garage_Concrete_Wall', {
    colorFile: path.join(PBR_DIR, 'Concrete034/Concrete034_1K-JPG_Color.jpg'),
    normalFile: path.join(PBR_DIR, 'Concrete034/Concrete034_1K-JPG_NormalGL.jpg'),
    size: 512, tint: [0.62, 0.64, 0.67], roughness: 0.72,
  });
  const matBrickWall = await makeTiledPbrMat(doc, 'Courtyard_Stone_Wall', {
    colorFile: path.join(PBR_DIR, 'Bricks075A/Bricks075A_1K-JPG_Color.jpg'),
    normalFile: path.join(PBR_DIR, 'Bricks075A/Bricks075A_1K-JPG_NormalGL.jpg'),
    size: 512, tint: [0.90, 0.85, 0.78], roughness: 0.88,
  });
  const matLimestone = await makeTiledPbrMat(doc, 'Limestone_Coping', {
    colorFile: path.join(PBR_DIR, 'Plaster001/Plaster001_1K-JPG_Color.jpg'),
    size: 256, tint: [0.82, 0.79, 0.74], roughness: 0.82,
  });
  const matSteel = doc.createMaterial('Garage_Steel').setBaseColorFactor([0.045, 0.048, 0.054, 1]).setMetallicFactor(0.82).setRoughnessFactor(0.36);
  const matLed = doc.createMaterial('Garage_LED').setBaseColorFactor([1, 0.98, 0.94, 1]).setEmissiveFactor([1.0, 0.96, 0.88]).setRoughnessFactor(0.2);
  const matFoliage = doc.createMaterial('Olive_Foliage').setBaseColorFactor([0.23, 0.34, 0.21, 1]).setRoughnessFactor(0.82);

  const bGarageFloor = new MeshBuilder();
  const bCourtFloor = new MeshBuilder();
  const bGarageWall = new MeshBuilder();
  const bBrick = new MeshBuilder();
  const bLimestone = new MeshBuilder();
  const bSteel = new MeshBuilder();
  const bLed = new MeshBuilder();
  const bFoliage = new MeshBuilder();

  const H = 3.25;
  // Garage floor + maquette base
  bGarageFloor.addFloorPlane(12.5, -3.8, 20.5, 4.4, 0);
  bSteel.addBox(12.5, -0.18, -3.92, 20.5, -0.002, 4.42, { bottomAO: 0.6 });

  // Garage North Back Wall with clerestory window strip (y ∈ [2.25, 2.95]) letting outdoor HDRI spill in!
  bGarageWall.addBox(12.5, 0, -4.02, 20.5, 2.25, -3.8, { uvScale: 2.2, bottomAO: 0.64 });
  bGarageWall.addBox(12.5, 2.95, -4.02, 20.5, H, -3.8, { uvScale: 2.2, bottomAO: 0.85 });
  // Clerestory steel mullions
  for (const mx of [12.6, 14.55, 16.5, 18.45, 20.4]) {
    bSteel.addBox(mx - 0.03, 2.25, -3.95, mx + 0.03, 2.95, -3.87);
  }
  bSteel.addBox(12.5, 2.23, -3.96, 20.5, 2.28, -3.86);
  bSteel.addBox(12.5, 2.92, -3.96, 20.5, 2.97, -3.86);
  // Subtle showroom LED wall-washer accent strip on garage back wall
  bLed.addBox(13.6, 2.16, -3.80, 19.4, 2.20, -3.77);

  // Garage East Portal (x = 20.5): wide open black-steel architectural portal to the courtyard
  bSteel.addBox(20.40, 0, -4.02, 20.56, H, -2.65, { bottomAO: 0.62 }); // north pier
  bSteel.addBox(20.40, 0, 2.95, 20.56, H, 4.40, { bottomAO: 0.62 });   // south pier
  bSteel.addBox(20.40, 2.86, -4.02, 20.56, H, 4.40, { bottomAO: 0.85 }); // lintel beam

  // Sunlit Cobblestone Courtyard + maquette base + limestone curb
  bCourtFloor.addFloorPlane(20.5, -4.2, 29.0, 5.2, -0.02);
  bLimestone.addBox(20.48, -0.02, -4.2, 20.66, 0.004, 4.4, { uvScale: 1.0 }); // threshold step
  bSteel.addBox(20.5, -0.18, -4.22, 29.02, -0.022, 5.22, { bottomAO: 0.55 });

  // Courtyard Stone/Brick Perimeter Wall (north z = -3.8, east x = 28.8) with limestone coping
  bBrick.addBox(20.5, -0.02, -4.08, 29.0, 2.38, -3.80, { uvScale: 1.8, bottomAO: 0.65 });
  bLimestone.addBox(20.46, 2.38, -4.12, 29.04, 2.48, -3.74, { uvScale: 1.4 });
  bBrick.addBox(28.74, -0.02, -3.80, 29.02, 2.15, 2.90, { uvScale: 1.8, bottomAO: 0.65 });
  bLimestone.addBox(28.70, 2.15, -3.82, 29.06, 2.25, 2.94, { uvScale: 1.4 });
  // Low stone garden curb on far east south edge
  bLimestone.addBox(28.74, -0.02, 2.90, 29.02, 0.55, 5.20, { uvScale: 1.4, bottomAO: 0.65 });

  // Clean architectural limestone bench along the north courtyard stone wall (no low-poly shrubs!)
  bLimestone.addBox(21.15, -0.02, -3.65, 22.85, 0.44, -3.12, { uvScale: 1.0, bottomAO: 0.65 });

  const mesh = doc.createMesh('House_Exterior')
    .addPrimitive(bGarageFloor.toPrimitive(doc, buf, matGarageFloor))
    .addPrimitive(bCourtFloor.toPrimitive(doc, buf, matCourtFloor))
    .addPrimitive(bGarageWall.toPrimitive(doc, buf, matGarageWall))
    .addPrimitive(bBrick.toPrimitive(doc, buf, matBrickWall))
    .addPrimitive(bLimestone.toPrimitive(doc, buf, matLimestone))
    .addPrimitive(bSteel.toPrimitive(doc, buf, matSteel))
    .addPrimitive(bLed.toPrimitive(doc, buf, matLed));

  scene.addChild(doc.createNode('House_Exterior').setMesh(mesh));
  await writeGlb(doc, 'house_exterior_v3.glb');
}

/* ==================== 4. Architectural Roof / Ceiling Soffit (hides in Ch.6 Cutaway!) ==================== */
async function buildRoof() {
  const doc = new Document();
  const buf = doc.createBuffer();
  const scene = doc.createScene('house-roof');

  const matPlaster = doc.createMaterial('Ceiling_Plaster').setBaseColorFactor([0.84, 0.81, 0.77, 1]).setRoughnessFactor(0.92);
  const matSteel = doc.createMaterial('Roof_Beam_Steel').setBaseColorFactor([0.05, 0.052, 0.058, 1]).setMetallicFactor(0.80).setRoughnessFactor(0.38);
  const matLed = doc.createMaterial('Garage_Ceiling_LED').setBaseColorFactor([1, 0.99, 0.96, 1]).setEmissiveFactor([1.2, 1.15, 1.05]).setRoughnessFactor(0.2);

  const bCeil = new MeshBuilder();
  const bSteel = new MeshBuilder();
  const bLed = new MeshBuilder();

  // Ceiling slab over Salon + Kitchen + Entryway + Garage (x: -4.82..20.56, z: -4.02..4.40, y: 3.25..3.42)
  bCeil.addBox(-4.82, 3.25, -4.02, 20.56, 3.42, 4.40, { uvScale: 3.0, bottomAO: 0.90 });
  // Exposed architectural black-steel ceiling beams every ~3.2m
  for (const bx of [-4.6, -1.2, 2.2, 5.6, 9.0, 12.5, 16.5, 20.48]) {
    bSteel.addBox(bx - 0.07, 3.12, -3.95, bx + 0.07, 3.25, 4.35);
  }
  // Showroom ceiling linear LED light bars in the Garage
  bLed.addBox(14.0, 3.22, -1.35, 19.0, 3.25, -1.22);
  bLed.addBox(14.0, 3.22, 1.05, 19.0, 3.25, 1.18);

  const mesh = doc.createMesh('House_Roof')
    .addPrimitive(bCeil.toPrimitive(doc, buf, matPlaster))
    .addPrimitive(bSteel.toPrimitive(doc, buf, matSteel))
    .addPrimitive(bLed.toPrimitive(doc, buf, matLed));

  scene.addChild(doc.createNode('House_Roof').setMesh(mesh));
  await writeGlb(doc, 'house_roof_v3.glb');
}

/* ==================== 5. 3D Gesture Overlays (Dims, Cabin Sizer, AR Anchor Reticle) ==================== */
async function buildOverlays() {
  // Helper: add a crisp 3D line bar between two axis-aligned points
  function addBar(b, x0, y0, z0, x1, y1, z1, r = 0.005) {
    b.addBox(Math.min(x0, x1) - r, Math.min(y0, y1) - r, Math.min(z0, z1) - r,
             Math.max(x0, x1) + r, Math.max(y0, y1) + r, Math.max(z0, z1) + r);
  }

  // A. Kitchen Island 3D Dimension Lines (Ch.2 Will It Fit gesture: frames KitchenAid + SMEG on travertine top y=0.905)
  {
    const doc = new Document();
    const buf = doc.createBuffer();
    const mat = doc.createMaterial('Accent_Dims')
      .setBaseColorFactor([0.96, 0.34, 0.14, 1])
      .setEmissiveFactor([0.85, 0.28, 0.10])
      .setRoughnessFactor(0.3);
    const b = new MeshBuilder();
    const y = 0.908;
    // Overall appliance zone width bar (front edge of island)
    addBar(b, 4.72, y, 0.04, 6.02, y, 0.04, 0.0055);
    addBar(b, 4.72, y, -0.02, 4.72, y, 0.09, 0.0055); // left tick
    addBar(b, 6.02, y, -0.02, 6.02, y, 0.09, 0.0055); // right tick
    // KitchenAid bounding footprint + height ruler
    addBar(b, 4.72, y, -0.56, 5.20, y, -0.56, 0.004);
    addBar(b, 4.72, y, -0.56, 4.72, y, -0.08, 0.004);
    addBar(b, 5.20, y, -0.56, 5.20, y, -0.08, 0.004);
    addBar(b, 4.72, y, -0.08, 5.20, y, -0.08, 0.004);
    // Vertical height tick beside KitchenAid (36 cm)
    addBar(b, 4.66, 0.905, -0.32, 4.66, 1.265, -0.32, 0.0045);
    addBar(b, 4.63, 1.265, -0.32, 4.70, 1.265, -0.32, 0.0045);
    addBar(b, 4.63, 0.908, -0.32, 4.70, 0.908, -0.32, 0.0045);
    // SMEG footprint
    addBar(b, 5.56, y, -0.44, 6.02, y, -0.44, 0.004);
    addBar(b, 5.56, y, -0.44, 5.56, y, -0.08, 0.004);
    addBar(b, 6.02, y, -0.44, 6.02, y, -0.08, 0.004);
    addBar(b, 5.56, y, -0.08, 6.02, y, -0.08, 0.004);
    doc.createScene('dims').addChild(doc.createNode('Dims').setMesh(doc.createMesh('Dims').addPrimitive(b.toPrimitive(doc, buf, mat))));
    await writeGlb(doc, 'overlay_dims_v3.glb');
  }

  // B. Airline Cabin Baggage Sizer Wireframe Cage (55 x 40 x 20 cm, local origin at bottom center)
  {
    const doc = new Document();
    const buf = doc.createBuffer();
    const mat = doc.createMaterial('Accent_Sizer')
      .setBaseColorFactor([0.22, 0.85, 0.56, 1])
      .setEmissiveFactor([0.14, 0.62, 0.40])
      .setRoughnessFactor(0.3);
    const b = new MeshBuilder();
    const W = 0.215, D = 0.125, H = 0.565, r = 0.0045;
    // Bottom rectangle
    addBar(b, -W, 0.006, -D, W, 0.006, -D, r);
    addBar(b, -W, 0.006, D, W, 0.006, D, r);
    addBar(b, -W, 0.006, -D, -W, 0.006, D, r);
    addBar(b, W, 0.006, -D, W, 0.006, D, r);
    // Top rectangle
    addBar(b, -W, H, -D, W, H, -D, r);
    addBar(b, -W, H, D, W, H, D, r);
    addBar(b, -W, H, -D, -W, H, D, r);
    addBar(b, W, H, -D, W, H, D, r);
    // 4 vertical corner posts
    for (const sx of [-W, W]) for (const sz of [-D, D]) {
      addBar(b, sx, 0.006, sz, sx, H, sz, r);
    }
    doc.createScene('sizer').addChild(doc.createNode('Sizer').setMesh(doc.createMesh('Sizer').addPrimitive(b.toPrimitive(doc, buf, mat))));
    await writeGlb(doc, 'overlay_sizer_v3.glb');
  }

  // C. AR Ground Anchor Reticle Ring (centered at origin, y = 0.012, radius ~0.62m)
  {
    const doc = new Document();
    const buf = doc.createBuffer();
    const mat = doc.createMaterial('Accent_Reticle')
      .setBaseColorFactor([0.46, 0.58, 1.0, 1])
      .setEmissiveFactor([0.32, 0.44, 0.92])
      .setRoughnessFactor(0.35);
    const b = new MeshBuilder();
    const segs = 48, rIn = 0.58, rOut = 0.608, y = 0.018;
    for (let i = 0; i < segs; i++) {
      // Segmented technical AR ring (4 crisp arcs)
      if (i % 12 === 0 || i % 12 === 11) continue;
      const a0 = (i / segs) * Math.PI * 2;
      const a1 = ((i + 1) / segs) * Math.PI * 2;
      b.addQuad(
        [Math.cos(a0) * rIn, y, Math.sin(a0) * rIn],
        [Math.cos(a0) * rOut, y, Math.sin(a0) * rOut],
        [Math.cos(a1) * rOut, y, Math.sin(a1) * rOut],
        [Math.cos(a1) * rIn, y, Math.sin(a1) * rIn],
        [0, 1, 0], [[0, 0], [1, 0], [1, 1], [0, 1]]
      );
    }
    // 4 cardinal alignment ticks
    for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
      addBar(b, dx * 0.63, y, dz * 0.63, dx * 0.72, y, dz * 0.72, 0.008);
    }
    doc.createScene('reticle').addChild(doc.createNode('Reticle').setMesh(doc.createMesh('Reticle').addPrimitive(b.toPrimitive(doc, buf, mat))));
    await writeGlb(doc, 'overlay_reticle_v3.glb');
  }
}

await buildSuitcase();
await buildInterior();
await buildExterior();
await buildRoof();
await buildOverlays();

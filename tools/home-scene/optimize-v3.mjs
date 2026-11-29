// Builds all fixed and meshopt-compressed hero GLBs for sceneview.dev v3
// into website-static/assets/home/scene/.
// Usage (with @gltf-transform/*, meshoptimizer, sharp in NODE_PATH):
//   NODE_PATH=/tmp/v3-tools/node_modules node tools/home-scene/optimize-v3.mjs
import { Document, NodeIO } from '@gltf-transform/core';
import { ALL_EXTENSIONS, KHRMaterialsClearcoat } from '@gltf-transform/extensions';
import { dedup, prune, flatten, join, weld, simplify, reorder, meshopt, metalRough } from '@gltf-transform/functions';
import { MeshoptEncoder, MeshoptDecoder, MeshoptSimplifier } from 'meshoptimizer';
import sharp from 'sharp';
import fs from 'node:fs';
import path from 'node:path';

const REPO = path.resolve(import.meta.dirname, '../..');
const SRC = path.join(REPO, 'website-static/models/platforms');
const OUT = path.join(REPO, 'website-static/assets/home/scene');
fs.mkdirSync(OUT, { recursive: true });

await Promise.all([MeshoptEncoder.ready, MeshoptDecoder.ready, MeshoptSimplifier.ready]);
const io = new NodeIO()
  .registerExtensions(ALL_EXTENSIONS)
  .registerDependencies({ 'meshopt.encoder': MeshoptEncoder, 'meshopt.decoder': MeshoptDecoder });

function countTris(doc) {
  let tris = 0;
  for (const m of doc.getRoot().listMeshes()) {
    for (const p of m.listPrimitives()) {
      tris += (p.getIndices()?.getCount() ?? p.getAttribute('POSITION').getCount()) / 3;
    }
  }
  return Math.round(tris);
}

async function resizeTextures(doc, maxEdge = 1024, quality = 82, transformFn = null) {
  for (const tex of doc.getRoot().listTextures()) {
    const img = tex.getImage();
    if (!img) continue;
    const meta = await sharp(Buffer.from(img)).metadata();
    const w = meta.width || 1024, h = meta.height || 1024;
    const needsResize = Math.max(w, h) > maxEdge;
    const scale = needsResize ? maxEdge / Math.max(w, h) : 1;
    const tw = Math.max(4, Math.round(w * scale));
    const th = Math.max(4, Math.round(h * scale));
    if (transformFn) {
      const custom = await transformFn(tex, Buffer.from(img), tw, th, meta);
      if (custom) {
        tex.setImage(custom.buf).setMimeType(custom.mime);
        continue;
      }
    }
    const isPngAlpha = meta.hasAlpha && tex.getMimeType() === 'image/png';
    if (isPngAlpha) {
      const buf = await sharp(Buffer.from(img)).resize(tw, th, { fit: 'inside' }).png({ compressionLevel: 9, palette: false }).toBuffer();
      tex.setImage(buf).setMimeType('image/png');
    } else {
      const buf = await sharp(Buffer.from(img)).resize(tw, th, { fit: 'inside' }).removeAlpha().jpeg({ quality, mozjpeg: true }).toBuffer();
      tex.setImage(buf).setMimeType('image/jpeg');
    }
  }
}

async function finishAndWrite(doc, outName, { simplifyRatio = 1, simplifyError = 0.001 } = {}) {
  await doc.transform(dedup(), flatten(), join({ keepNamed: false }), weld({ tolerance: 0.0001 }));
  if (simplifyRatio < 1) {
    await doc.transform(simplify({ simplifier: MeshoptSimplifier, ratio: simplifyRatio, error: simplifyError, lockBorder: false }));
  }
  await doc.transform(prune(), dedup(), reorder({ encoder: MeshoptEncoder }), meshopt({ encoder: MeshoptEncoder, level: 'medium' }));
  const outPath = path.join(OUT, outName);
  await io.write(outPath, doc);
  const kb = (fs.statSync(outPath).size / 1024).toFixed(0);
  console.log(`${outName.padEnd(36)} ${kb.padStart(5)} KB  ${String(countTris(doc)).padStart(7)} tris`);
}

// 1. Rivet Sloane Sofa: meshopt + 1024px mozjpeg textures (~2.95 MB -> ~550 KB)
{
  const doc = await io.read(path.join(SRC, 'rivet_sloane_sofa.glb'));
  await resizeTextures(doc, 1024, 80);
  await finishAndWrite(doc, 'sofa_v3_meshopt.glb');
}

// 2. Rivet Arc Floor Lamp: meshopt + 1024px JPEG + calm blown-out white lampshade (~3.15 MB -> ~350 KB)
{
  const doc = await io.read(path.join(SRC, 'rivet_arc_floor_lamp.glb'));
  const baseTex = doc.getRoot().listMaterials()[0]?.getBaseColorTexture();
  await resizeTextures(doc, 1024, 82, async (tex, buf, tw, th) => {
    if (tex === baseTex) {
      // Soften clipped pure-white shade pixels into warm woven off-white linen
      const { data, info } = await sharp(buf).resize(tw, th).removeAlpha().raw().toBuffer({ resolveWithObject: true });
      for (let i = 0; i < data.length; i += 3) {
        const lum = 0.299 * data[i] + 0.587 * data[i + 1] + 0.114 * data[i + 2];
        if (lum > 185) {
          // Warm linen tint: pull down pure white so it never clips under Filament IBL
          data[i] = Math.round(data[i] * 0.84);
          data[i + 1] = Math.round(data[i + 1] * 0.81);
          data[i + 2] = Math.round(data[i + 2] * 0.76);
        }
      }
      const out = await sharp(data, { raw: info }).jpeg({ quality: 82, mozjpeg: true }).toBuffer();
      return { buf: out, mime: 'image/jpeg' };
    }
    return null;
  });
  for (const mat of doc.getRoot().listMaterials()) {
    mat.setName('Lamp_Main');
    mat.setEmissiveFactor([0, 0, 0]);
  }
  await finishAndWrite(doc, 'lamp_v3_meshopt.glb');
}

// 3. Rivet Aiden Armchair: re-pack cleanly into v3 folder (~900 KB -> ~500 KB)
{
  const doc = await io.read(path.join(SRC, 'rivet_aiden_armchair_homepage_meshopt.glb'));
  await resizeTextures(doc, 1024, 80);
  for (const mat of doc.getRoot().listMaterials()) mat.setName('Armchair_Leather');
  await finishAndWrite(doc, 'armchair_v3_meshopt.glb');
}

// 4. Peugeot 2008: preserve 100% of original CAD body, roof, chrome & light geometry and
//    author-baked smooth normals, while batching all 308 instanced nodes into 12 per-material
//    primitives (handling negative-determinant mirrored wheels by inverting winding & using
//    inverse-transpose normal matrices) and applying targeted crease-preserving decimation to
//    over-dense tires, alloy rims, tinted glass, and dark interior (~2.37 MB -> ~1.06 MB raw,
//    308 -> 12 primitives, 340k -> 134k tris).
{
  function invertTranspose3x3(m) {
    const a00 = m[0], a01 = m[4], a02 = m[8];
    const a10 = m[1], a11 = m[5], a12 = m[9];
    const a20 = m[2], a21 = m[6], a22 = m[10];
    const b01 = a22 * a11 - a12 * a21;
    const b11 = -a22 * a10 + a12 * a20;
    const b21 = a21 * a10 - a11 * a20;
    const det = a00 * b01 + a01 * b11 + a02 * b21;
    const inv = 1.0 / (Math.abs(det) > 1e-12 ? det : 1.0);
    return {
      det,
      n: [
        b01 * inv, (-a22 * a01 + a02 * a21) * inv, (a12 * a01 - a02 * a11) * inv,
        b11 * inv, (a22 * a00 - a02 * a20) * inv, (-a12 * a00 + a02 * a10) * inv,
        b21 * inv, (-a21 * a00 + a01 * a20) * inv, (a11 * a00 - a01 * a10) * inv,
      ],
    };
  }

  function buildCreaseNormals(posArr, idxArr, creaseDeg = 40) {
    const cosThresh = Math.cos((creaseDeg * Math.PI) / 180);
    const triCount = Math.floor(idxArr.length / 3);
    const fNorm = new Float32Array(triCount * 3);
    const fArea = new Float32Array(triCount);
    const vertTris = new Map();
    for (let t = 0; t < triCount; t++) {
      const i0 = idxArr[t * 3], i1 = idxArr[t * 3 + 1], i2 = idxArr[t * 3 + 2];
      const ax = posArr[i0 * 3], ay = posArr[i0 * 3 + 1], az = posArr[i0 * 3 + 2];
      const bx = posArr[i1 * 3] - ax, by = posArr[i1 * 3 + 1] - ay, bz = posArr[i1 * 3 + 2] - az;
      const cx = posArr[i2 * 3] - ax, cy = posArr[i2 * 3 + 1] - ay, cz = posArr[i2 * 3 + 2] - az;
      const nx = by * cz - bz * cy, ny = bz * cx - bx * cz, nz = bx * cy - by * cx;
      const len = Math.hypot(nx, ny, nz);
      fArea[t] = len * 0.5;
      if (len > 1e-12) { fNorm[t * 3] = nx / len; fNorm[t * 3 + 1] = ny / len; fNorm[t * 3 + 2] = nz / len; }
      else { fNorm[t * 3] = 0; fNorm[t * 3 + 1] = 1; fNorm[t * 3 + 2] = 0; }
      for (const vi of [i0, i1, i2]) {
        let list = vertTris.get(vi);
        if (!list) { list = []; vertTris.set(vi, list); }
        list.push(t);
      }
    }
    const outPos = [], outNorm = [], outIdx = new Uint32Array(idxArr.length), cache = new Map();
    let nextVert = 0;
    for (let t = 0; t < triCount; t++) {
      const fnx = fNorm[t * 3], fny = fNorm[t * 3 + 1], fnz = fNorm[t * 3 + 2];
      for (let c = 0; c < 3; c++) {
        const vi = idxArr[t * 3 + c];
        const adj = vertTris.get(vi);
        let sx = 0, sy = 0, sz = 0;
        for (let k = 0; k < adj.length; k++) {
          const ot = adj[k];
          const onx = fNorm[ot * 3], ony = fNorm[ot * 3 + 1], onz = fNorm[ot * 3 + 2];
          if (fnx * onx + fny * ony + fnz * onz >= cosThresh) {
            const w = fArea[ot] || 1e-6;
            sx += onx * w; sy += ony * w; sz += onz * w;
          }
        }
        const sl = Math.hypot(sx, sy, sz) || 1;
        sx /= sl; sy /= sl; sz /= sl;
        const key = `${vi}|${Math.round(sx * 100)}|${Math.round(sy * 100)}|${Math.round(sz * 100)}`;
        let ni = cache.get(key);
        if (ni === undefined) {
          ni = nextVert++;
          cache.set(key, ni);
          outPos.push(posArr[vi * 3], posArr[vi * 3 + 1], posArr[vi * 3 + 2]);
          outNorm.push(sx, sy, sz);
        }
        outIdx[t * 3 + c] = ni;
      }
    }
    return {
      pos: new Float32Array(outPos),
      norm: new Float32Array(outNorm),
      idx: nextVert <= 65535 ? new Uint16Array(outIdx) : outIdx,
    };
  }

  const doc = await io.read(path.join(SRC, 'peugeot_2008.glb'));
  const root = doc.getRoot();
  const clearcoatExt = doc.createExtension(KHRMaterialsClearcoat);

  // Replace watermarked licence plate texture with a crisp minimalist blank EU plate
  // (UV is horizontally mirrored on the plate mesh, so place the blue EU band on the right edge)
  const plateSvg = `<svg xmlns="http://www.w3.org/2000/svg" width="512" height="256">
    <rect width="512" height="256" rx="18" fill="#ecebe5"/>
    <rect x="6" y="6" width="500" height="244" rx="14" fill="none" stroke="#222428" stroke-width="6"/>
    <rect x="447" y="9" width="56" height="238" rx="10" fill="#1e3a8a"/>
    <circle cx="475" cy="72" r="14" fill="none" stroke="#eab308" stroke-width="3" stroke-dasharray="4 4"/>
  </svg>`;
  const plateJpg = await sharp(Buffer.from(plateSvg)).jpeg({ quality: 88 }).toBuffer();
  for (const t of root.listTextures()) {
    if (t.getSize()?.[0] === 512 && t.getSize()?.[1] === 256) {
      t.setImage(plateJpg).setMimeType('image/jpeg');
    }
  }

  // Upgrade materials to true showroom automotive PBR
  for (const mat of root.listMaterials()) {
    const nm = mat.getName();
    if (nm === 'Bianca_White') {
      mat.setBaseColorFactor([0.018, 0.092, 0.36, 1]);
      mat.setMetallicFactor(0.68);
      mat.setRoughnessFactor(0.24);
      const cc = clearcoatExt.createClearcoat().setClearcoatFactor(1.0).setClearcoatRoughnessFactor(0.06);
      mat.setExtension('KHR_materials_clearcoat', cc);
    } else if (nm === '2020_Peugeot_e-2008_black') {
      mat.setBaseColorFactor([0.018, 0.02, 0.024, 1]);
      mat.setMetallicFactor(0.35);
      mat.setRoughnessFactor(0.18);
      const cc = clearcoatExt.createClearcoat().setClearcoatFactor(0.85).setClearcoatRoughnessFactor(0.08);
      mat.setExtension('KHR_materials_clearcoat', cc);
    } else if (nm === '2020_Peugeot_e-2008_wheel_black') {
      mat.setBaseColorFactor([0.14, 0.15, 0.17, 1]);
      mat.setMetallicFactor(0.38);
      mat.setRoughnessFactor(0.38);
    } else if (nm === '2020_Peugeot_e-2008_chrome_0') {
      mat.setBaseColorFactor([0.86, 0.88, 0.90, 1]);
      mat.setMetallicFactor(0.95);
      mat.setRoughnessFactor(0.14);
    } else if (nm === '2020_Peugeot_e-2008_wheel_tire_01_dm') {
      mat.setBaseColorFactor([0.025, 0.025, 0.028, 1]);
      mat.setMetallicFactor(0.0);
      mat.setRoughnessFactor(0.82);
    } else if (nm === '2020_Peugeot_e-2008_glass_clear' || nm === '2020_Peugeot_e-2008_vitres_exterieur') {
      mat.setBaseColorFactor([0.03, 0.045, 0.06, 0.42]);
      mat.setMetallicFactor(0.1);
      mat.setRoughnessFactor(0.06);
    } else if (nm === '2020_Peugeot_e-2008_rouge_vitre') {
      mat.setBaseColorFactor([0.55, 0.02, 0.015, 1]);
      mat.setMetallicFactor(0.1);
      mat.setRoughnessFactor(0.12);
    } else if (nm === 'BLackTrim') {
      mat.setBaseColorFactor([0.035, 0.037, 0.04, 1]);
      mat.setMetallicFactor(0.05);
      mat.setRoughnessFactor(0.55);
    }
  }

  for (const mesh of root.listMeshes()) {
    for (const prim of mesh.listPrimitives()) {
      const mat = prim.getMaterial();
      if (mat && !mat.getBaseColorTexture() && !mat.getNormalTexture() && !mat.getMetallicRoughnessTexture()) {
        for (const sem of prim.listSemantics()) {
          if (sem.startsWith('TEXCOORD_')) prim.setAttribute(sem, null);
        }
      }
    }
  }

  // Batch all 308 instanced nodes by material with winding-safe negative-det baking
  const groups = new Map();
  for (const node of root.listNodes()) {
    const mesh = node.getMesh();
    if (!mesh) continue;
    const m = node.getWorldMatrix();
    const { det, n: nm } = invertTranspose3x3(m);
    const flipWinding = det < 0;
    for (const prim of mesh.listPrimitives()) {
      const mat = prim.getMaterial();
      if (!groups.has(mat)) {
        groups.set(mat, { pos: [], norm: [], uv: [], hasUv: !!prim.getAttribute('TEXCOORD_0'), idx: [], vertCount: 0 });
      }
      const g = groups.get(mat);
      const posAcc = prim.getAttribute('POSITION');
      const normAcc = prim.getAttribute('NORMAL');
      const uvAcc = prim.getAttribute('TEXCOORD_0');
      const idxAcc = prim.getIndices();
      const vc = posAcc.getCount();
      const base = g.vertCount;
      const p = [0, 0, 0], nv = [0, 0, 0], uv = [0, 0];
      for (let i = 0; i < vc; i++) {
        posAcc.getElement(i, p);
        g.pos.push(
          m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12],
          m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13],
          m[2] * p[0] + m[6] * p[1] + m[10] * p[2] + m[14],
        );
        if (normAcc) {
          normAcc.getElement(i, nv);
          const nx = nm[0] * nv[0] + nm[3] * nv[1] + nm[6] * nv[2];
          const ny = nm[1] * nv[0] + nm[4] * nv[1] + nm[7] * nv[2];
          const nz = nm[2] * nv[0] + nm[5] * nv[1] + nm[8] * nv[2];
          const len = Math.hypot(nx, ny, nz) || 1;
          g.norm.push(nx / len, ny / len, nz / len);
        } else { g.norm.push(0, 1, 0); }
        if (g.hasUv) {
          if (uvAcc) { uvAcc.getElement(i, uv); g.uv.push(uv[0], uv[1]); }
          else g.uv.push(0, 0);
        }
      }
      if (idxAcc) {
        for (let i = 0; i < idxAcc.getCount(); i += 3) {
          const i0 = base + idxAcc.getScalar(i), i1 = base + idxAcc.getScalar(i + 1), i2 = base + idxAcc.getScalar(i + 2);
          if (flipWinding) g.idx.push(i0, i2, i1); else g.idx.push(i0, i1, i2);
        }
      } else {
        for (let i = 0; i < vc; i += 3) {
          if (flipWinding) g.idx.push(base + i, base + i + 2, base + i + 1); else g.idx.push(base + i, base + i + 1, base + i + 2);
        }
      }
      g.vertCount += vc;
    }
  }
  const pjScene = root.listScenes()[0];
  for (const n of root.listNodes()) n.dispose();
  for (const m of root.listMeshes()) m.dispose();
  const pjBuf = root.listBuffers()[0] || doc.createBuffer();
  const SIMPLIFY_SPEC = {
    '2020_Peugeot_e-2008_wheel_tire_01_dm': { ratio: 0.16, error: 0.012, crease: 45 },
    '2020_Peugeot_e-2008_wheel_black':      { ratio: 0.24, error: 0.008, crease: 36 },
    '2020_Peugeot_e-2008_glass_clear':      { ratio: 0.28, error: 0.005, crease: 35 },
    '2020_Peugeot_e-2008_int':              { ratio: 0.22, error: 0.015, crease: 50 },
  };
  const pjRoot = doc.createNode('Peugeot_2008');
  pjScene.addChild(pjRoot);
  for (const [mat, g] of groups.entries()) {
    const matName = mat?.getName() || 'unnamed';
    const prim = doc.createPrimitive().setMaterial(mat);
    const spec = SIMPLIFY_SPEC[matName];
    if (spec && !g.hasUv) {
      const tmp = new Document();
      const tb = tmp.createBuffer();
      const tp = tmp.createPrimitive();
      tp.setAttribute('POSITION', tmp.createAccessor().setType('VEC3').setArray(new Float32Array(g.pos)).setBuffer(tb));
      tp.setIndices(tmp.createAccessor().setType('SCALAR').setArray(new Uint32Array(g.idx)).setBuffer(tb));
      tmp.createScene().addChild(tmp.createNode().setMesh(tmp.createMesh(matName).addPrimitive(tp)));
      await tmp.transform(
        weld({ tolerance: 0.001 }),
        simplify({ simplifier: MeshoptSimplifier, ratio: spec.ratio, error: spec.error, lockBorder: false }),
        prune()
      );
      const outP = tmp.getRoot().listMeshes()[0].listPrimitives()[0];
      const rebuilt = buildCreaseNormals(outP.getAttribute('POSITION').getArray(), outP.getIndices().getArray(), spec.crease);
      prim.setAttribute('POSITION', doc.createAccessor().setType('VEC3').setArray(rebuilt.pos).setBuffer(pjBuf));
      prim.setAttribute('NORMAL', doc.createAccessor().setType('VEC3').setArray(rebuilt.norm).setBuffer(pjBuf));
      prim.setIndices(doc.createAccessor().setType('SCALAR').setArray(rebuilt.idx).setBuffer(pjBuf));
    } else {
      prim.setAttribute('POSITION', doc.createAccessor().setType('VEC3').setArray(new Float32Array(g.pos)).setBuffer(pjBuf));
      prim.setAttribute('NORMAL', doc.createAccessor().setType('VEC3').setArray(new Float32Array(g.norm)).setBuffer(pjBuf));
      if (g.hasUv) prim.setAttribute('TEXCOORD_0', doc.createAccessor().setType('VEC2').setArray(new Float32Array(g.uv)).setBuffer(pjBuf));
      const idxArr = g.vertCount > 65535 ? new Uint32Array(g.idx) : new Uint16Array(g.idx);
      prim.setIndices(doc.createAccessor().setType('SCALAR').setArray(idxArr).setBuffer(pjBuf));
    }
    pjRoot.addChild(doc.createNode(matName).setMesh(doc.createMesh(matName).addPrimitive(prim)));
  }

  await doc.transform(
    dedup(),
    weld({ tolerance: 0.0001 }),
    prune(),
    dedup(),
    reorder({ encoder: MeshoptEncoder }),
    meshopt({ encoder: MeshoptEncoder, level: 'high' })
  );
  const peugeotOut = path.join(OUT, 'peugeot_v3_meshopt.glb');
  await io.write(peugeotOut, doc);
  console.log(`${'peugeot_v3_meshopt.glb'.padEnd(36)} ${(fs.statSync(peugeotOut).size / 1024).toFixed(0).padStart(5)} KB  ${String(countTris(doc)).padStart(7)} tris`);
}

// 5. Air Jordan 1: fix glossy plastic leather roughness -> realistic full-grain leather + meshopt (~3.52 MB -> ~650 KB)
{
  const doc = await io.read(path.join(SRC, 'air_jordan_1.glb'));
  const mrTexSet = new Set();
  for (const mat of doc.getRoot().listMaterials()) {
    const mr = mat.getMetallicRoughnessTexture();
    if (mr) mrTexSet.add(mr);
  }
  await resizeTextures(doc, 1024, 80, async (tex, buf, tw, th) => {
    if (mrTexSet.has(tex)) {
      // Lift roughness (green channel) floor from glossy plastic (~0.2) to supple matte tumbled leather (0.58..0.88)
      const { data, info } = await sharp(buf).resize(tw, th).removeAlpha().raw().toBuffer({ resolveWithObject: true });
      for (let i = 0; i < data.length; i += 3) {
        data[i + 1] = Math.min(242, Math.max(148, Math.round(data[i + 1] * 0.45 + 132)));
        data[i + 2] = 0; // leather is non-metallic
      }
      const out = await sharp(data, { raw: info }).jpeg({ quality: 80, mozjpeg: true }).toBuffer();
      return { buf: out, mime: 'image/jpeg' };
    }
    return null;
  });
  await finishAndWrite(doc, 'jordan_v3_meshopt.glb', { simplifyRatio: 0.65, simplifyError: 0.003 });
}

// 6. KitchenAid Stand Mixer: convert specularGlossiness -> metallicRoughness PBR + lift crushed red base + meshopt
{
  const doc = await io.read(path.join(SRC, 'kitchenaid_stand_mixer.glb'));
  await doc.transform(metalRough());
  for (const mat of doc.getRoot().listMaterials()) {
    const nm = mat.getName();
    if (nm === 'aiStandardSurface4') {
      // Classic KitchenAid Empire Red glossy enamel
      mat.setBaseColorFactor([0.52, 0.032, 0.036, 1]);
      mat.setMetallicFactor(0.15);
      mat.setRoughnessFactor(0.24);
    } else if (nm === 'SSP_581268Aluminum_SSP_581268' || nm === 'SSP_304254Metallic_SSP_304254') {
      mat.setBaseColorFactor([0.82, 0.84, 0.86, 1]);
      mat.setMetallicFactor(0.92);
      mat.setRoughnessFactor(0.22);
    } else if (nm === 'aiStandardSurface5') {
      // Dark matte rubber foot / trim
      mat.setBaseColorFactor([0.08, 0.08, 0.09, 1]);
      mat.setMetallicFactor(0.05);
      mat.setRoughnessFactor(0.65);
    }
  }
  await finishAndWrite(doc, 'kitchenaid_v3_meshopt.glb', { simplifyRatio: 0.65, simplifyError: 0.002 });
}

// 7. SMEG Toaster: tame blown-out mint highlight so SMEG enamel & logo stay crisp
{
  const doc = await io.read(path.join(SRC, 'smeg_toaster_homepage_meshopt.glb'));
  for (const mat of doc.getRoot().listMaterials()) {
    const nm = mat.getName();
    if (nm === 'Toaster_Body') {
      mat.setBaseColorFactor([0.22, 0.42, 0.29, 1]);
      mat.setRoughnessFactor(0.26);
      mat.setMetallicFactor(0.04);
    } else if (nm === 'Chrome') {
      mat.setBaseColorFactor([0.86, 0.88, 0.90, 1]);
      mat.setMetallicFactor(0.95);
      mat.setRoughnessFactor(0.14);
    }
  }
  await finishAndWrite(doc, 'smeg_v3_meshopt.glb', { simplifyRatio: 0.65, simplifyError: 0.002 });
}

// 8. Vespa ET3: FIX BLEND -> MASK (eliminates depth-buffer sorting tear on front wheel!),
//    brighten vintage cherry-red paint & clean roughness for daylight courtyard, compress PNG -> clean PNG/WebP + meshopt
{
  const doc = await io.read(path.join(SRC, 'vespa_et3.glb'));
  const mat = doc.getRoot().listMaterials()[0];
  if (mat) {
    mat.setName('Vespa_Body');
    // Critical fix: BLEND disabled depth writes, tearing the front wheel through the fender!
    // Alpha channel is 98% solid with 1.8% cutout (spokes/trim), so MASK writes depth cleanly.
    mat.setAlphaMode('MASK');
    mat.setAlphaCutoff(0.5);
    mat.setDoubleSided(true);
    const baseTex = mat.getBaseColorTexture();
    if (baseTex) {
      const { data, info } = await sharp(Buffer.from(baseTex.getImage())).ensureAlpha().raw().toBuffer({ resolveWithObject: true });
      for (let i = 0; i < data.length; i += 4) {
        // Lift crushed shadow tones slightly (+18% gamma lift) so vintage Vespa reads cleanly in daylight
        data[i] = Math.min(255, Math.round(Math.pow(data[i] / 255, 0.82) * 255));
        data[i + 1] = Math.min(255, Math.round(Math.pow(data[i + 1] / 255, 0.84) * 255));
        data[i + 2] = Math.min(255, Math.round(Math.pow(data[i + 2] / 255, 0.86) * 255));
      }
      // Keep crisp alpha cutout at 768px quantized 8-bit PNG (~220 KB vs 1.37 MB original!)
      const out = await sharp(data, { raw: info }).resize(768, 768).png({ compressionLevel: 9, palette: true, colors: 256, effort: 8 }).toBuffer();
      baseTex.setImage(out).setMimeType('image/png');
    }
    const mrTex = mat.getMetallicRoughnessTexture();
    if (mrTex) {
      const buf = await sharp(Buffer.from(mrTex.getImage())).resize(512, 512).removeAlpha().jpeg({ quality: 76, mozjpeg: true }).toBuffer();
      mrTex.setImage(buf).setMimeType('image/jpeg');
    }
    const normTex = mat.getNormalTexture();
    if (normTex) {
      const buf = await sharp(Buffer.from(normTex.getImage())).resize(512, 512).removeAlpha().jpeg({ quality: 78, mozjpeg: true }).toBuffer();
      normTex.setImage(buf).setMimeType('image/jpeg');
    }
    const occTex = mat.getOcclusionTexture();
    if (occTex) {
      const buf = await sharp(Buffer.from(occTex.getImage())).resize(512, 512).removeAlpha().jpeg({ quality: 76, mozjpeg: true }).toBuffer();
      occTex.setImage(buf).setMimeType('image/jpeg');
    }
  }
  await finishAndWrite(doc, 'vespa_v3_meshopt.glb');
}

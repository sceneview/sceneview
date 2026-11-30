// Builds all fixed and meshopt-compressed hero GLBs for sceneview.dev v3
// into website-static/assets/home/scene/.
// Usage (with @gltf-transform/*, meshoptimizer, sharp, draco3dgltf in NODE_PATH):
//   NODE_PATH=/tmp/v3-tools/node_modules node tools/home-scene/optimize-v3.mjs [--only=porsche,mtb,jordan,kitchenaid]
import { Document, NodeIO } from '@gltf-transform/core';
import { ALL_EXTENSIONS, KHRMaterialsClearcoat } from '@gltf-transform/extensions';
import { dedup, prune, flatten, join, weld, simplify, reorder, meshopt, metalRough } from '@gltf-transform/functions';
import { MeshoptEncoder, MeshoptDecoder, MeshoptSimplifier } from 'meshoptimizer';
import draco3d from 'draco3dgltf';
import sharp from 'sharp';
import fs from 'node:fs';
import path from 'node:path';

const REPO = path.resolve(import.meta.dirname, '../..');
const SRC = path.join(REPO, 'website-static/models/platforms');
const OUT = path.join(REPO, 'website-static/assets/home/scene');
fs.mkdirSync(OUT, { recursive: true });

const onlyArg = process.argv.find(a => a.startsWith('--only='));
const ONLY = onlyArg ? new Set(onlyArg.slice(7).split(',').map(s => s.trim()).filter(Boolean)) : null;
const want = key => !ONLY || ONLY.has(key);

await Promise.all([MeshoptEncoder.ready, MeshoptDecoder.ready, MeshoptSimplifier.ready]);
const io = new NodeIO()
  .registerExtensions(ALL_EXTENSIONS)
  .registerDependencies({
    'meshopt.encoder': MeshoptEncoder,
    'meshopt.decoder': MeshoptDecoder,
    'draco3d.decoder': await draco3d.createDecoderModule(),
  });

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

function stripDracoExtension(doc) {
  for (const ext of doc.getRoot().listExtensionsUsed()) {
    if (ext.extensionName === 'KHR_draco_mesh_compression') ext.dispose();
  }
}

async function finishAndWrite(doc, outName, { simplifyRatio = 1, simplifyError = 0.001 } = {}) {
  stripDracoExtension(doc);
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
if (want('sofa')) {
  const doc = await io.read(path.join(SRC, 'rivet_sloane_sofa.glb'));
  await resizeTextures(doc, 1024, 80);
  await finishAndWrite(doc, 'sofa_v3_meshopt.glb');
}

// 2. Rivet Arc Floor Lamp: meshopt + 1024px JPEG + calm blown-out white lampshade (~3.15 MB -> ~350 KB)
if (want('lamp')) {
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
if (want('armchair')) {
  const doc = await io.read(path.join(SRC, 'rivet_aiden_armchair_homepage_meshopt.glb'));
  await resizeTextures(doc, 1024, 80);
  for (const mat of doc.getRoot().listMaterials()) mat.setName('Armchair_Leather');
  await finishAndWrite(doc, 'armchair_v3_meshopt.glb');
}

// 4. 1975 Porsche 911 (930) Turbo (from unified #5376/#5378 catalog):
//    preserve 100% of original CAD body paint & coat normals, remove expensive WebGL2
//    screen-space transmission passes (glass & light lenses -> crisp showroom BLEND),
//    batch all 143 nodes / 74 primitives into 13 per-material primitives (winding-safe
//    negative-det baking), and gently decimate dense undercarriage/interior plastics & rims.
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

  if (want('porsche')) {
    const doc = await io.read(path.join(SRC, 'porsche_911.glb'));
    const root = doc.getRoot();
    const clearcoatExt = doc.createExtension(KHRMaterialsClearcoat);

    // Strip KHR_materials_transmission so WebGL2 never triggers a full-scene refraction pass,
    // and upgrade automotive PBR materials cleanly (GT Silver default matching #5378).
    for (const mat of root.listMaterials()) {
      const nm = mat.getName();
      if (mat.getExtension('KHR_materials_transmission')) {
        mat.setExtension('KHR_materials_transmission', null);
      }
      if (nm === 'paint' || nm === 'coat') {
        mat.setBaseColorFactor([0.74, 0.76, 0.80, 1]);
        mat.setMetallicFactor(0.88);
        mat.setRoughnessFactor(nm === 'coat' ? 0.16 : 0.18);
        const cc = clearcoatExt.createClearcoat().setClearcoatFactor(1.0).setClearcoatRoughnessFactor(0.05);
        mat.setExtension('KHR_materials_clearcoat', cc);
      } else if (nm === 'glass') {
        mat.setBaseColorTexture(null);
        mat.setMetallicRoughnessTexture(null);
        mat.setAlphaMode('BLEND');
        mat.setBaseColorFactor([0.03, 0.045, 0.06, 0.44]);
        mat.setMetallicFactor(0.12);
        mat.setRoughnessFactor(0.06);
      } else if (nm === '_30_lights_refraction') {
        mat.setAlphaMode('BLEND');
        mat.setBaseColorFactor([0.95, 0.98, 1.0, 0.14]);
        mat.setMetallicFactor(0.05);
        mat.setRoughnessFactor(0.04);
      } else if (nm === '_30_tire') {
        mat.setMetallicRoughnessTexture(null);
        mat.setMetallicFactor(0.0);
        mat.setRoughnessFactor(0.82);
      } else if (nm === 'black') {
        mat.setBaseColorFactor([0.025, 0.027, 0.032, 1]);
        mat.setMetallicFactor(0.12);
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

    // Batch all 143 nodes / 74 primitives into 13 per-material primitives (preserving winding & normals)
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
    const pScene = root.listScenes()[0];
    for (const n of root.listNodes()) n.dispose();
    for (const m of root.listMeshes()) m.dispose();
    const pBuf = root.listBuffers()[0] || doc.createBuffer();
    const SIMPLIFY_SPEC = {
      '_30_rim': { ratio: 0.55, error: 0.003 },
    };
    const pRoot = doc.createNode('Porsche_911');
    pScene.addChild(pRoot);
    for (const [mat, g] of groups.entries()) {
      const matName = mat?.getName() || 'unnamed';
      const prim = doc.createPrimitive().setMaterial(mat);
      const spec = SIMPLIFY_SPEC[matName];
      if (spec) {
        const tmp = new Document();
        const tb = tmp.createBuffer();
        const tp = tmp.createPrimitive();
        tp.setAttribute('POSITION', tmp.createAccessor().setType('VEC3').setArray(new Float32Array(g.pos)).setBuffer(tb));
        tp.setAttribute('NORMAL', tmp.createAccessor().setType('VEC3').setArray(new Float32Array(g.norm)).setBuffer(tb));
        if (g.hasUv) tp.setAttribute('TEXCOORD_0', tmp.createAccessor().setType('VEC2').setArray(new Float32Array(g.uv)).setBuffer(tb));
        tp.setIndices(tmp.createAccessor().setType('SCALAR').setArray(new Uint32Array(g.idx)).setBuffer(tb));
        tmp.createScene().addChild(tmp.createNode().setMesh(tmp.createMesh(matName).addPrimitive(tp)));
        await tmp.transform(
          weld({ tolerance: 0.0005 }),
          simplify({ simplifier: MeshoptSimplifier, ratio: spec.ratio, error: spec.error, lockBorder: false }),
          prune()
        );
        const outP = tmp.getRoot().listMeshes()[0].listPrimitives()[0];
        const oPos = outP.getAttribute('POSITION').getArray();
        const oNorm = outP.getAttribute('NORMAL').getArray();
        const oUv = outP.getAttribute('TEXCOORD_0')?.getArray();
        const oIdx = outP.getIndices().getArray();
        prim.setAttribute('POSITION', doc.createAccessor().setType('VEC3').setArray(new Float32Array(oPos)).setBuffer(pBuf));
        prim.setAttribute('NORMAL', doc.createAccessor().setType('VEC3').setArray(new Float32Array(oNorm)).setBuffer(pBuf));
        if (oUv) prim.setAttribute('TEXCOORD_0', doc.createAccessor().setType('VEC2').setArray(new Float32Array(oUv)).setBuffer(pBuf));
        const idxArr = (oPos.length / 3) > 65535 ? new Uint32Array(oIdx) : new Uint16Array(oIdx);
        prim.setIndices(doc.createAccessor().setType('SCALAR').setArray(idxArr).setBuffer(pBuf));
      } else {
        prim.setAttribute('POSITION', doc.createAccessor().setType('VEC3').setArray(new Float32Array(g.pos)).setBuffer(pBuf));
        prim.setAttribute('NORMAL', doc.createAccessor().setType('VEC3').setArray(new Float32Array(g.norm)).setBuffer(pBuf));
        if (g.hasUv) prim.setAttribute('TEXCOORD_0', doc.createAccessor().setType('VEC2').setArray(new Float32Array(g.uv)).setBuffer(pBuf));
        const idxArr = g.vertCount > 65535 ? new Uint32Array(g.idx) : new Uint16Array(g.idx);
        prim.setIndices(doc.createAccessor().setType('SCALAR').setArray(idxArr).setBuffer(pBuf));
      }
      pRoot.addChild(doc.createNode(matName).setMesh(doc.createMesh(matName).addPrimitive(prim)));
    }

    stripDracoExtension(doc);
    await doc.transform(
      dedup(),
      weld({ tolerance: 0.0001 }),
      prune(),
      dedup(),
      reorder({ encoder: MeshoptEncoder }),
      meshopt({ encoder: MeshoptEncoder, level: 'high' })
    );
    const porscheOut = path.join(OUT, 'porsche_v3_meshopt.glb');
    await io.write(porscheOut, doc);
    console.log(`${'porsche_v3_meshopt.glb'.padEnd(36)} ${(fs.statSync(porscheOut).size / 1024).toFixed(0).padStart(5)} KB  ${String(countTris(doc)).padStart(7)} tris`);
  }
}

// 5. Air Jordan 1 (#5376 normalized): fix glossy plastic leather roughness -> full-grain leather + meshopt
if (want('jordan')) {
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
  await finishAndWrite(doc, 'jordan_v3_meshopt.glb', { simplifyRatio: 0.46, simplifyError: 0.003 });
}

// 6. KitchenAid Stand Mixer (#5376 normalized): Empire Red body (SSP_304254Metallic) + stainless steel bowl + meshopt
if (want('kitchenaid')) {
  const doc = await io.read(path.join(SRC, 'kitchenaid_stand_mixer.glb'));
  await doc.transform(metalRough());
  for (const mat of doc.getRoot().listMaterials()) {
    const nm = mat.getName();
    if (nm === 'SSP_304254Metallic_SSP_304254') {
      // Classic KitchenAid Empire Red glossy enamel body
      mat.setBaseColorFactor([0.52, 0.032, 0.036, 1]);
      mat.setMetallicFactor(0.18);
      mat.setRoughnessFactor(0.22);
    } else if (nm === 'SSP_581268Aluminum_SSP_581268' || nm === 'aiStandardSurface4') {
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
  await finishAndWrite(doc, 'kitchenaid_v3_meshopt.glb', { simplifyRatio: 0.36, simplifyError: 0.002 });
}

// 7. SMEG Toaster: tame blown-out mint highlight so SMEG enamel & logo stay crisp
if (want('smeg')) {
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

// 8. Mongoose Tyax Mountain Bike (from unified #5376 catalog): 2 primitives, real 1.75 m scale, crisp daylight PBR
if (want('mtb')) {
  const doc = await io.read(path.join(SRC, 'mongoose_tyax_mtb.glb'));
  await resizeTextures(doc, 1024, 82);
  await finishAndWrite(doc, 'mtb_v3_meshopt.glb', { simplifyRatio: 0.72, simplifyError: 0.002 });
}

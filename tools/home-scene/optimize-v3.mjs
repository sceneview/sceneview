// Builds all fixed and meshopt-compressed hero GLBs for sceneview.dev v3
// into website-static/assets/home/scene/.
// Usage (with @gltf-transform/*, meshoptimizer, sharp in NODE_PATH):
//   NODE_PATH=/tmp/v3-tools/node_modules node tools/home-scene/optimize-v3.mjs
import { NodeIO } from '@gltf-transform/core';
import { ALL_EXTENSIONS, KHRMaterialsClearcoat } from '@gltf-transform/extensions';
import { dedup, prune, flatten, join, weld, simplify, reorder, meshopt, metalRough } from '@gltf-transform/functions';
import { MeshoptEncoder, MeshoptDecoder, MeshoptSimplifier } from 'meshoptimizer';
import sharp from 'sharp';
import fs from 'node:fs';
import path from 'node:path';
import { smoothNormals } from './smooth.mjs';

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

// 4. Peugeot 2008: preserve FULL smooth body geometry, simplify ONLY dense tires/wheels/interior,
//    add real KHR_materials_clearcoat, machined alloy rims, chrome, sleek tinted glass, clean EU plate.
{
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
      // Deep Peugeot Vertigo/Cobalt metallic paint with real clear-coat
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
      // Dark satin anthracite (shared by wheel accents & wheel-arch cladding: never chrome!)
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

  // First flatten + join per material so all door/fender/hood panels share vertices across seams!
  await doc.transform(dedup(), flatten(), join({ keepNamed: false }), weld({ tolerance: 0.0005 }));

  // Selectively simplify ONLY the over-tessellated solid-color tires (112k), rims (98k), and interior (22k)
  // while leaving Bianca_White body paint (39k) & black roof (22k) 100% untouched!
  const heavyTargets = {
    '2020_Peugeot_e-2008_wheel_tire_01_dm': { ratio: 0.14, error: 0.08 },
    '2020_Peugeot_e-2008_wheel_black': { ratio: 0.15, error: 0.08 },
    '2020_Peugeot_e-2008_int': { ratio: 0.25, error: 0.08 },
  };
  for (const mesh of root.listMeshes()) {
    for (const prim of mesh.listPrimitives()) {
      const matName = prim.getMaterial()?.getName();
      const cfg = heavyTargets[matName];
      if (!cfg) continue;
      const pos = prim.getAttribute('POSITION');
      const idx = prim.getIndices();
      if (!pos || !idx) continue;
      // These 3 materials are solid-color (no textures): weld vertices by position so MeshoptSimplifier can collapse edges!
      const vcount = pos.getCount();
      const posArr = new Float32Array(pos.getArray());
      const nor = prim.getAttribute('NORMAL');
      const norArr = nor ? new Float32Array(nor.getArray()) : null;
      const remap = new Uint32Array(vcount);
      const map = new Map();
      const newPos = [], newNor = [];
      let nextV = 0;
      for (let i = 0; i < vcount; i++) {
        const x = posArr[3*i], y = posArr[3*i+1], z = posArr[3*i+2];
        const k = `${Math.round(x*2000)},${Math.round(y*2000)},${Math.round(z*2000)}`;
        let v = map.get(k);
        if (v === undefined) {
          v = nextV++;
          map.set(k, v);
          newPos.push(x, y, z);
          if (norArr) newNor.push(norArr[3*i], norArr[3*i+1], norArr[3*i+2]);
        }
        remap[i] = v;
      }
      const oldIdx = idx.getArray();
      const remappedIdx = new Uint32Array(oldIdx.length);
      for (let i = 0; i < oldIdx.length; i++) remappedIdx[i] = remap[oldIdx[i]];
      const weldedPos = new Float32Array(newPos);
      const targetCount = Math.max(900, Math.floor((remappedIdx.length * cfg.ratio) / 3) * 3);
      const [dstIdx] = MeshoptSimplifier.simplify(remappedIdx, weldedPos, 3, targetCount, cfg.error);
      const finalIdx = dstIdx.length > 0 ? dstIdx : remappedIdx;
      const buf = pos.getBuffer();
      prim.setAttribute('POSITION', doc.createAccessor().setType('VEC3').setArray(weldedPos).setBuffer(buf));
      if (norArr) prim.setAttribute('NORMAL', doc.createAccessor().setType('VEC3').setArray(new Float32Array(newNor)).setBuffer(buf));
      for (const sem of prim.listSemantics()) if (sem !== 'POSITION' && sem !== 'NORMAL') prim.setAttribute(sem, null);
      prim.setIndices(doc.createAccessor().setType('SCALAR').setArray(finalIdx).setBuffer(buf));
    }
  }

  // Compute silky crease-aware smooth normals AFTER joining across all body panels (52° crease keeps
  // crisp character lines while smoothing every door/hood curve), then re-weld vertices cleanly!
  await smoothNormals(doc, ['Bianca_White', '2020_Peugeot_e-2008_black', '2020_Peugeot_e-2008_vitres_exterieur'], 52);
  await doc.transform(weld({ tolerance: 0.0001 }), prune(), dedup(), reorder({ encoder: MeshoptEncoder }), meshopt({ encoder: MeshoptEncoder, level: 'medium' }));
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

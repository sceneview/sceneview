// Reproducible KTX2 (KHR_texture_basisu) & asset-trimming pass for sceneview.dev v3.
// Requires `basisu` (v2.x) on PATH and @gltf-transform/*, meshoptimizer, sharp in NODE_PATH.
//
// Encodes all embedded JPEG/PNG textures into GPU-compressed KTX2 (Basis Universal ETC1S
// with full mipmaps, sRGB for color/emissive and linear for normal/MR/occlusion — NO channel
// swizzling so Filament's gltfio$Ktx2Provider transcodes cleanly to ETC2/BC/ASTC on every GPU).
// Also strips dead zero-emissive textures, trims oversized secondary maps, and gently simplifies
// dense countertop appliances (KitchenAid, SMEG) and Jordan geometry without visual loss.
import { NodeIO } from '@gltf-transform/core';
import { ALL_EXTENSIONS, KHRTextureBasisu } from '@gltf-transform/extensions';
import { dedup, prune, weld, simplify, reorder, meshopt } from '@gltf-transform/functions';
import { MeshoptEncoder, MeshoptDecoder, MeshoptSimplifier } from 'meshoptimizer';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import zlib from 'node:zlib';
import sharp from 'sharp';

const REPO = path.resolve(import.meta.dirname, '../..');
const SCENE_DIR = path.join(REPO, 'website-static/assets/home/scene');

await Promise.all([MeshoptEncoder.ready, MeshoptDecoder.ready, MeshoptSimplifier.ready]);
const io = new NodeIO()
  .registerExtensions(ALL_EXTENSIONS)
  .registerDependencies({ 'meshopt.encoder': MeshoptEncoder, 'meshopt.decoder': MeshoptDecoder });

function classifyTextures(doc) {
  const roles = new Map();
  for (const mat of doc.getRoot().listMaterials()) {
    const add = (t, r) => {
      if (!t) return;
      if (!roles.has(t)) roles.set(t, new Set());
      roles.get(t).add(r);
    };
    add(mat.getBaseColorTexture(), 'baseColor');
    add(mat.getMetallicRoughnessTexture(), 'mr');
    add(mat.getNormalTexture(), 'normal');
    add(mat.getOcclusionTexture(), 'occ');
    add(mat.getEmissiveTexture(), 'emissive');
  }
  return roles;
}

function round4(n) {
  return Math.max(4, Math.round(n / 4) * 4);
}

function targetSize(file, origW, origH, roleSet, imgIdx) {
  const isNormal = roleSet.has('normal');
  const isMR = roleSet.has('mr') || roleSet.has('occ');
  const isEmissive = roleSet.has('emissive');

  let maxEdge = 1024;
  if (isMR || isEmissive) maxEdge = 512;
  if (isNormal) {
    if (file === 'lamp_v3_meshopt.glb') maxEdge = 256;
    else maxEdge = 512;
  }
  if (file === 'armchair_v3_meshopt.glb' && !isNormal && !isMR) maxEdge = 1024;
  if (file === 'sofa_v3_meshopt.glb' && !isNormal && !isMR) maxEdge = 1024;
  if (file === 'lamp_v3_meshopt.glb' && !isNormal && !isMR && !isEmissive) maxEdge = 512;
  if (file === 'jordan_v3_meshopt.glb') {
    if (imgIdx >= 3) maxEdge = 512;
    else if (!isNormal && !isMR) maxEdge = 768;
  }
  if (file === 'vespa_v3_meshopt.glb') {
    if (!isNormal && !isMR && !isEmissive) maxEdge = 768;
    else maxEdge = 512;
  }
  if (file === 'house_interior_v3.glb') {
    if (origW === 1536) return [1024, 512];
    if (origW === 768 && origH === 512) return [512, 512];
    if (origW === 768 && origH === 384) return [512, 256];
    maxEdge = 512;
  }
  if (file === 'house_exterior_v3.glb') {
    if (origW >= 1024) maxEdge = 1024;
    else maxEdge = Math.min(origW, 512);
  }
  if (file === 'peugeot_v3_meshopt.glb') {
    return [round4(origW), round4(origH)];
  }

  const scale = Math.max(origW, origH) > maxEdge ? maxEdge / Math.max(origW, origH) : 1;
  return [round4(origW * scale), round4(origH * scale)];
}

const GEO_SIMPLIFY = {
  'kitchenaid_v3_meshopt.glb': { ratio: 0.45, error: 0.004 },
  'smeg_v3_meshopt.glb':       { ratio: 0.40, error: 0.004 },
  'jordan_v3_meshopt.glb':     { ratio: 0.60, error: 0.004 },
};

function countTris(doc) {
  let t = 0;
  for (const n of doc.getRoot().listNodes()) {
    const m = n.getMesh();
    if (!m) continue;
    for (const p of m.listPrimitives()) {
      t += (p.getIndices()?.getCount() ?? p.getAttribute('POSITION').getCount()) / 3;
    }
  }
  return Math.round(t);
}

const glbs = fs.readdirSync(SCENE_DIR).filter(f => f.endsWith('.glb')).sort();
let sumOldRaw = 0, sumNewRaw = 0, sumOldBr = 0, sumNewBr = 0;

for (const file of glbs) {
  const fullPath = path.join(SCENE_DIR, file);
  const origBuf = fs.readFileSync(fullPath);
  const oldRaw = origBuf.length;
  const oldBr = zlib.brotliCompressSync(origBuf, { params: { [zlib.constants.BROTLI_PARAM_QUALITY]: 6 } }).length;
  sumOldRaw += oldRaw;
  sumOldBr += oldBr;

  const doc = await io.read(fullPath);
  const root = doc.getRoot();
  const oldTris = countTris(doc);
  let touched = false;

  if (file === 'sofa_v3_meshopt.glb') {
    for (const mat of root.listMaterials()) {
      const ef = mat.getEmissiveFactor();
      if (mat.getEmissiveTexture() && ef[0] === 0 && ef[1] === 0 && ef[2] === 0) {
        mat.setEmissiveTexture(null);
        touched = true;
      }
    }
    if (touched) await doc.transform(prune());
  }

  const geoSpec = GEO_SIMPLIFY[file];
  if (geoSpec) {
    await doc.transform(
      weld({ tolerance: 0.0005 }),
      simplify({ simplifier: MeshoptSimplifier, ratio: geoSpec.ratio, error: geoSpec.error, lockBorder: false }),
      prune()
    );
    touched = true;
  }

  const textures = root.listTextures().filter(t => t.getImage() && t.getMimeType() !== 'image/ktx2');
  if (textures.length > 0) {
    touched = true;
    const roles = classifyTextures(doc);
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'ktx2-'));
    try {
      doc.createExtension(KHRTextureBasisu).setRequired(true);
      let idx = 0;
      for (const tex of textures) {
        const img = tex.getImage();
        const roleSet = roles.get(tex) || new Set(['baseColor']);
        const isColor = roleSet.has('baseColor') || roleSet.has('emissive');
        const isNormal = roleSet.has('normal');
        const meta = await sharp(Buffer.from(img)).metadata();
        const [tw, th] = targetSize(file, meta.width || 512, meta.height || 512, roleSet, idx);

        const pngPath = path.join(tmpDir, `t_${idx}.png`);
        const ktxPath = path.join(tmpDir, `t_${idx}.ktx2`);
        idx++;

        const hasAlpha = meta.hasAlpha && tex.getMimeType() === 'image/png';
        const pipe = sharp(Buffer.from(img)).resize(tw, th, { fit: 'fill' });
        if (!hasAlpha) pipe.removeAlpha();
        await pipe.png({ compressionLevel: 1 }).toFile(pngPath);

        const q = (isColor || isNormal) ? '150' : '140';
        const args = [
          '-ktx2', '-mipmap',
          '-q', q, '-comp_level', '3',
          isColor ? '-srgb' : '-linear',
          '-output_file', ktxPath,
          pngPath,
        ];
        execFileSync('basisu', args, { stdio: 'pipe' });
        tex.setImage(fs.readFileSync(ktxPath)).setMimeType('image/ktx2');
      }
    } finally {
      fs.rmSync(tmpDir, { recursive: true, force: true });
    }
  }

  if (touched) {
    await doc.transform(
      dedup(),
      prune(),
      reorder({ encoder: MeshoptEncoder }),
      meshopt({ encoder: MeshoptEncoder, level: file === 'peugeot_v3_meshopt.glb' ? 'high' : 'medium' })
    );
    await io.write(fullPath, doc);
  }

  const newBuf = fs.readFileSync(fullPath);
  const newRaw = newBuf.length;
  const newBr = zlib.brotliCompressSync(newBuf, { params: { [zlib.constants.BROTLI_PARAM_QUALITY]: 6 } }).length;
  sumNewRaw += newRaw;
  sumNewBr += newBr;
  const newTris = countTris(doc);
  console.log(
    `${file.padEnd(28)} tex:${String(textures.length).padStart(2)} ` +
    `tris:${String(oldTris).padStart(6)}->${String(newTris).padStart(6)} ` +
    `raw:${String(Math.round(oldRaw/1024)).padStart(4)}K->${String(Math.round(newRaw/1024)).padStart(4)}K ` +
    `br:${String(Math.round(oldBr/1024)).padStart(4)}K->${String(Math.round(newBr/1024)).padStart(4)}K`
  );
}
console.log('---');
console.log(`TOTAL 15 GLBs: raw ${(sumOldRaw/1e6).toFixed(2)} MB -> ${(sumNewRaw/1e6).toFixed(2)} MB | brotli ${(sumOldBr/1e6).toFixed(2)} MB -> ${(sumNewBr/1e6).toFixed(2)} MB`);

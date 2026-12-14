// The homepage Peugeot: node optimize.mjs peugeot_2008.glb peugeot_2008_homepage_meshopt.glb 1 0 --plate --smooth
// --plate: blank licence plate; --smooth: crease-aware body normals; then join per
// material and meshopt. ratio/error < 1 also simplifies (not used for the car).
import { NodeIO } from '@gltf-transform/core';
import { ALL_EXTENSIONS } from '@gltf-transform/extensions';
import { dedup, prune, flatten, join, weld, simplify, reorder, meshopt, quantize, resample } from '@gltf-transform/functions';
import { MeshoptEncoder, MeshoptDecoder, MeshoptSimplifier } from 'meshoptimizer';
import sharp from 'sharp';
import { smoothNormals } from './smooth.mjs';
const [inp, out, ratio = '1', error = '0.001'] = process.argv.slice(2);
await MeshoptEncoder.ready; await MeshoptSimplifier.ready; await MeshoptDecoder.ready;
const io = new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({ 'meshopt.encoder': MeshoptEncoder, 'meshopt.decoder': MeshoptDecoder });
const doc = await io.read(inp);
const root = doc.getRoot();
if (process.argv.includes('--plate')) {
  // A blank European plate: no slogan, no watermark, no registration.
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="512" height="256"><rect width="512" height="256" rx="18" fill="#f2f1ec"/><rect x="6" y="6" width="500" height="244" rx="14" fill="none" stroke="#1d1d1d" stroke-width="6"/><rect x="9" y="9" width="58" height="238" rx="10" fill="#1f3f99"/></svg>`;
  const png = await sharp(Buffer.from(svg)).jpeg({ quality: 85 }).toBuffer();
  for (const t of root.listTextures()) if (t.getSize()?.[0] === 512 && t.getSize()?.[1] === 256) t.setImage(png).setMimeType('image/jpeg');
}
if (process.argv.includes('--smooth')) await smoothNormals(doc, ['Bianca_White', '2020_Peugeot_e-2008_black'], 40);
await doc.transform(dedup(), flatten(), join({ keepNamed: false }), weld({ tolerance: 0.0001 }));
if (+ratio < 1) await doc.transform(simplify({ simplifier: MeshoptSimplifier, ratio: +ratio, error: +error, lockBorder: false }));
await doc.transform(prune(), dedup(), reorder({ encoder: MeshoptEncoder }), meshopt({ encoder: MeshoptEncoder, level: 'medium' }));
await io.write(out, doc);
let tris = 0; for (const m of root.listMeshes()) for (const p of m.listPrimitives()) tris += (p.getIndices()?.getCount() ?? p.getAttribute('POSITION').getCount()) / 3;
const fs = await import('fs');
console.log(out, (fs.statSync(out).size / 1e6).toFixed(2), 'MB', Math.round(tris), 'tris', root.listMeshes().length, 'meshes', root.listMaterials().length, 'materials');

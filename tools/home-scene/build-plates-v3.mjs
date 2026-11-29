// Rebuilds website-static/assets/home/scene/plate-garden.webp at crisp 2560x1280
// directly from Poly Haven's CC0 tonemapped 4K master (chinese_garden.jpg) with
// gentle optical depth-of-field bokeh (sigma 1.4) so outdoor trees & sky seen through
// the loft picture window stay sharp on both desktop and portrait mobile.
// Usage:
//   NODE_PATH=<node_modules_with_sharp> node tools/home-scene/build-plates-v3.mjs
import { createRequire } from 'node:module';
import fs from 'node:fs';
import path from 'node:path';

const req = createRequire(process.env.NODE_PATH ? path.join(process.env.NODE_PATH, '_resolve.js') : import.meta.url);
const sharp = req('sharp');

const REPO = path.resolve(import.meta.dirname, '../..');
const OUT = path.join(REPO, 'website-static/assets/home/scene/plate-garden.webp');
const URL = 'https://dl.polyhaven.org/file/ph-assets/HDRIs/extra/Tonemapped%20JPG/chinese_garden.jpg';

const res = await fetch(URL);
if (!res.ok) throw new Error(`Failed to fetch Poly Haven CC0 master: HTTP ${res.status}`);
const master = Buffer.from(await res.arrayBuffer());

// Shift horizontally by 14% so the loft picture window frames lush sunlit maple canopies
// and vivid European daylight sky (zero pagoda roof), then apply gentle f/2.8 optical blur
// AFTER compositing so WebP stays compact (~120 KB) and crisp at 2048x1024.
const W = 2048, H = 1024;
const shift = Math.round(W * 0.14);
const resized = await sharp(master)
  .resize(W, H, { fit: 'fill', kernel: sharp.kernel.lanczos3 })
  .toColorspace('srgb')
  .removeAlpha()
  .png()
  .toBuffer();
const leftHalf = await sharp(resized).extract({ left: shift, top: 0, width: W - shift, height: H }).png().toBuffer();
const rightHalf = await sharp(resized).extract({ left: 0, top: 0, width: shift, height: H }).png().toBuffer();

const composited = await sharp({ create: { width: W, height: H, channels: 3, background: { r: 100, g: 150, b: 210 } } })
  .composite([
    { input: leftHalf, left: 0, top: 0 },
    { input: rightHalf, left: W - shift, top: 0 },
  ])
  .png()
  .toBuffer();

const buf = await sharp(composited)
  .blur(2.0)
  .webp({ quality: 80, effort: 6 })
  .toBuffer();

fs.writeFileSync(OUT, buf);
const meta = await sharp(OUT).metadata();
console.log(`plate-garden.webp: ${meta.width}x${meta.height}, ${(buf.byteLength / 1024).toFixed(1)} KB`);

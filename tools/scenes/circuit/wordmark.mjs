// Renders the two pieces of lettering of the set with headless Chromium:
//   plate.png  512x128  white wordmark on black — replaces the plate artwork of the car
//                       (kept inside u 0.14..0.86: the rest of that texture is sampled as "no glow")
//   board.png  1152x128 one LED perimeter board, repeated along the walls
//   node wordmark.mjs <outDir>
import { chromium } from 'playwright-core';
import fs from 'node:fs';
import path from 'node:path';
const out = process.argv[2];
const chromeMac = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const b = await chromium.launch(fs.existsSync(chromeMac) ? { executablePath: chromeMac } : {});
const font = "700 {S}px/1 'Helvetica Neue',Helvetica,Arial,sans-serif";
async function shot(name, w, h, html) {
  const p = await b.newPage({ viewport: { width: w, height: h }, deviceScaleFactor: 1 });
  await p.setContent('<body style="margin:0;width:' + w + 'px;height:' + h + 'px;overflow:hidden">' + html + '</body>');
  await p.screenshot({ path: path.join(out, name) }); await p.close();
}
await shot('plate.png', 512, 128, '<div style="height:128px;background:#000;display:grid;place-items:center"><div style="font:' + font.replace('{S}', 46) + ';letter-spacing:7px;color:#fff;padding-left:7px">SCENEVIEW</div></div>');
await shot('board.png', 1152, 128, '<div style="height:128px;background:linear-gradient(180deg,#08090d,#0f121a 55%,#06070a);display:flex;flex-direction:column;justify-content:space-between;box-sizing:border-box;padding:0">'
  + '<div style="height:3px;background:linear-gradient(90deg,transparent,rgba(255,255,255,0.28) 20%,rgba(255,255,255,0.28) 80%,transparent)"></div>'
  + '<div style="display:flex;align-items:center;justify-content:center;gap:42px">'
  + '<div style="width:96px;height:2px;background:linear-gradient(90deg,transparent,rgba(218,165,105,0.85))"></div>'
  + '<div style="font:' + font.replace('{S}', 50) + ';font-weight:600;letter-spacing:14px;color:rgba(244,246,252,0.96);padding-left:14px">SCENEVIEW</div>'
  + '<div style="width:96px;height:2px;background:linear-gradient(270deg,transparent,rgba(218,165,105,0.85))"></div></div>'
  + '<div style="height:4px;background:linear-gradient(90deg,transparent,rgba(218,165,105,0.72) 35%,rgba(218,165,105,0.72) 65%,transparent)"></div></div>');
await b.close();

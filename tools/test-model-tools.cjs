// Run from repository root: SITE_ROOT=website-static node --test tools/test-model-tools.cjs
// Exercises SVModelTools parsing, watertightness/volume analysis, ZIP/glTF packing,
// GLB <-> STL conversion roundtrips, printer bed checks, and HTML page contracts.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { test } = require('node:test');
const { deflateRawSync, inflateRawSync } = require('node:zlib');

const ROOT = path.resolve(__dirname, '..');
const SITE = path.resolve(ROOT, process.env.SITE_ROOT || 'website-static');
const TOOLS = require(path.join(SITE, 'assets/model-tools.js'));
const readSite = (rel) => fs.readFileSync(path.join(SITE, rel), 'utf8');
const BUILDS_PAGE = 'claude-3d-builds/index.html';
const TOOL_PAGES = ['view.html', 'stl-viewer/index.html', '3mf-viewer/index.html', 'convert/index.html', BUILDS_PAGE];

function makeZip(entries) {
  const locals = [];
  const centrals = [];
  let offset = 0;

  for (const entry of entries) {
    const nameBytes = Buffer.from(entry.name, 'utf8');
    const raw = Buffer.isBuffer(entry.data) ? entry.data : Buffer.from(entry.data, 'utf8');
    const method = entry.compress ? 8 : 0;
    const payload = entry.compress ? deflateRawSync(raw) : raw;

    const lfh = Buffer.alloc(30 + nameBytes.length);
    lfh.writeUInt32LE(0x04034b50, 0);
    lfh.writeUInt16LE(20, 4);
    lfh.writeUInt16LE(0, 6);
    lfh.writeUInt16LE(method, 8);
    lfh.writeUInt32LE(payload.length, 18);
    lfh.writeUInt32LE(raw.length, 22);
    lfh.writeUInt16LE(nameBytes.length, 26);
    nameBytes.copy(lfh, 30);

    const cdh = Buffer.alloc(46 + nameBytes.length);
    cdh.writeUInt32LE(0x02014b50, 0);
    cdh.writeUInt16LE(20, 4);
    cdh.writeUInt16LE(20, 6);
    cdh.writeUInt16LE(method, 10);
    cdh.writeUInt32LE(payload.length, 20);
    cdh.writeUInt32LE(raw.length, 24);
    cdh.writeUInt16LE(nameBytes.length, 28);
    cdh.writeUInt32LE(offset, 42);
    nameBytes.copy(cdh, 46);

    locals.push(lfh, payload);
    centrals.push(cdh);
    offset += lfh.length + payload.length;
  }

  const cdBuf = Buffer.concat(centrals);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(entries.length, 8);
  eocd.writeUInt16LE(entries.length, 10);
  eocd.writeUInt32LE(cdBuf.length, 12);
  eocd.writeUInt32LE(offset, 16);

  return Buffer.concat([...locals, cdBuf, eocd]);
}

function makeGlb(gltf, binBuffer = Buffer.alloc(0)) {
  const jsonRaw = Buffer.from(JSON.stringify(gltf), 'utf8');
  const pad = (4 - (jsonRaw.length % 4)) % 4;
  const jsonLen = jsonRaw.length + pad;
  const binPad = (4 - (binBuffer.length % 4)) % 4;
  const totalBin = binBuffer.length + binPad;
  const hasBin = totalBin > 0;
  const totalLen = 12 + 8 + jsonLen + (hasBin ? 8 + totalBin : 0);

  const out = Buffer.alloc(totalLen);
  out.writeUInt32LE(0x46546c67, 0);
  out.writeUInt32LE(2, 4);
  out.writeUInt32LE(totalLen, 8);
  out.writeUInt32LE(jsonLen, 12);
  out.writeUInt32LE(0x4e4f534a, 16);
  jsonRaw.copy(out, 20);
  out.fill(0x20, 20 + jsonRaw.length, 20 + jsonLen);

  if (hasBin) {
    out.writeUInt32LE(totalBin, 20 + jsonLen);
    out.writeUInt32LE(0x004e4942, 24 + jsonLen);
    binBuffer.copy(out, 28 + jsonLen);
  }
  return out.buffer.slice(out.byteOffset, out.byteOffset + out.byteLength);
}

test('sample STL bracket parses to exact 40x30x20 mm watertight 14.40 cm3 geometry', () => {
  const buf = TOOLS.createSampleBracketStl();
  assert.equal(TOOLS.sniffFormat(buf, 'bracket.bin'), 'stl');

  const parsed = TOOLS.parseStl(buf, 'calibration-bracket.stl');
  assert.equal(parsed.formatId, 'stl');
  assert.equal(parsed.analysis.triangles, 20);
  assert.equal(parsed.analysis.uniqueVertices, 12);
  assert.equal(parsed.analysis.watertight, true);
  assert.equal(parsed.analysis.openEdges, 0);
  assert.equal(parsed.analysis.nonManifoldEdges, 0);

  const m = TOOLS.computeMeasurements(parsed, 'mm', 100);
  assert.ok(Math.abs(m.mm.w - 40) < 1e-4);
  assert.ok(Math.abs(m.mm.d - 30) < 1e-4);
  assert.ok(Math.abs(m.mm.h - 20) < 1e-4);
  // L-profile area: (30*8) + (10*12) = 360 mm2 * 40 mm = 14400 mm3 = 14.40 cm3
  assert.ok(Math.abs(m.volumeCm3 - 14.4) < 1e-4, `Expected 14.4 cm3, got ${m.volumeCm3}`);

  const scaled = TOOLS.computeMeasurements(parsed, 'cm', 200);
  assert.ok(Math.abs(scaled.mm.w - 800) < 1e-4);
  assert.ok(Math.abs(scaled.volumeCm3 - 14400 * 8) < 1e-2); // cm base scale^3 * 2^3
});

test('ASCII STL open single triangle reports non-watertight open boundary edges', () => {
  const ascii = [
    'solid open_tri',
    '  facet normal 0 0 1',
    '    outer loop',
    '      vertex 0 0 0',
    '      vertex 10 0 0',
    '      vertex 0 10 0',
    '    endloop',
    '  endfacet',
    'endsolid open_tri',
  ].join('\n');
  const buf = Buffer.from(ascii, 'utf8');
  assert.equal(TOOLS.sniffFormat(buf, 'open.stl'), 'stl');

  const parsed = TOOLS.parseStl(buf, 'open.stl');
  assert.equal(parsed.format, 'STL (ASCII)');
  assert.equal(parsed.analysis.triangles, 1);
  assert.equal(parsed.analysis.watertight, false);
  assert.equal(parsed.analysis.openEdges, 3);

  const m = TOOLS.computeMeasurements(parsed, 'mm', 100);
  assert.equal(m.volumeCm3, null);
  assert.ok(Math.abs(m.areaCm2 - 0.5) < 1e-4); // 50 mm2 = 0.5 cm2
});

test('OBJ + MTL sidecar preserves material groups, colors, and negative indices into GLB', () => {
  const obj = [
    'mtllib palette.mtl',
    'v 0 0 0',
    'v 20 0 0',
    'v 20 20 0',
    'v 0 20 0',
    'usemtl RedMat',
    'f 1 2 3 4',
    'usemtl BlueMat',
    'f -4 -2 -1',
  ].join('\n');
  const mtl = [
    'newmtl RedMat',
    'Kd 0.9 0.1 0.1',
    'newmtl BlueMat',
    'Kd 0.1 0.3 0.9',
  ].join('\n');

  const parsed = TOOLS.parseObj(Buffer.from(obj, 'utf8'), 'quad.obj', mtl);
  assert.equal(parsed.formatId, 'obj');
  assert.equal(parsed.analysis.triangles, 3);
  assert.equal(parsed.materialsCount, 2);
  assert.ok(parsed.materialGroups);
  assert.deepEqual(parsed.materialGroups[0].color, [0.9, 0.1, 0.1]);

  const glb = TOOLS.exportGlbBytes(parsed, { sourceUnit: 'mm', scaleFactor: 1, centerAndGround: true });
  const inspected = TOOLS.inspectGlb(glb, 'quad.glb');
  assert.equal(inspected.materialsCount, 2);
  assert.equal(inspected.analysis.triangles, 3);
  assert.ok(Math.abs(inspected.analysis.rawMin[1]) < 1e-5, 'Floor grounded at Y=0');
});

test('PLY ASCII and binary little-endian parse vertex colors into GLB COLOR_0', () => {
  const plyAscii = [
    'ply',
    'format ascii 1.0',
    'element vertex 3',
    'property float x',
    'property float y',
    'property float z',
    'property uchar red',
    'property uchar green',
    'property uchar blue',
    'element face 1',
    'property list uchar int vertex_indices',
    'end_header',
    '0 0 0 255 0 0',
    '10 0 0 0 255 0',
    '0 10 0 0 0 255',
    '3 0 1 2',
  ].join('\n');

  const p1 = TOOLS.parsePly(Buffer.from(plyAscii, 'utf8'), 'tri.ply');
  assert.equal(p1.analysis.triangles, 1);
  assert.ok(p1.vertexColors instanceof Float32Array);
  assert.ok(Math.abs(p1.vertexColors[0] - 1) < 1e-5);
  assert.ok(Math.abs(p1.vertexColors[4] - 1) < 1e-5);

  const glb = TOOLS.exportGlbBytes(p1, { sourceUnit: 'mm', scaleFactor: 1, centerAndGround: true });
  const dv = new DataView(glb.buffer, glb.byteOffset, glb.byteLength);
  const json = JSON.parse(Buffer.from(glb.buffer, glb.byteOffset + 20, dv.getUint32(12, true)).toString('utf8'));
  assert.notEqual(json.meshes[0].primitives[0].attributes.COLOR_0, undefined);

  // Binary little-endian PLY
  const header = Buffer.from([
    'ply',
    'format binary_little_endian 1.0',
    'element vertex 3',
    'property float x',
    'property float y',
    'property float z',
    'element face 1',
    'property list uchar int vertex_indices',
    'end_header\n',
  ].join('\n'), 'utf8');
  const body = Buffer.alloc(3 * 12 + 1 + 12);
  let o = 0;
  for (const [x, y, z] of [[0, 0, 0], [15, 0, 0], [0, 0, 25]]) {
    body.writeFloatLE(x, o); body.writeFloatLE(y, o + 4); body.writeFloatLE(z, o + 8); o += 12;
  }
  body.writeUInt8(3, o); o += 1;
  body.writeInt32LE(0, o); body.writeInt32LE(1, o + 4); body.writeInt32LE(2, o + 8);
  const p2 = TOOLS.parsePly(Buffer.concat([header, body]), 'bin.ply');
  assert.equal(p2.analysis.triangles, 1);
  assert.ok(Math.abs(p2.analysis.rawMax[2] - 25) < 1e-4);
});

test('GLB <-> STL conversion roundtrips preserve exact watertight geometry and scaling', () => {
  const stlBuf = TOOLS.createSampleBracketStl();
  const stlState = TOOLS.parseStl(stlBuf, 'bracket.stl');

  // 1. STL -> GLB (meters, grounded Y=0)
  const glbBytes = TOOLS.exportGlbBytes(stlState, {
    sourceUnit: 'mm',
    scaleFactor: 1,
    centerAndGround: true,
  });
  const glbState = TOOLS.inspectGlb(glbBytes, 'bracket.glb');
  assert.equal(glbState.defaultUnit, 'm');
  assert.equal(glbState.unitFixed, true);
  assert.equal(glbState.analysis.triangles, 20);
  assert.equal(glbState.analysis.watertight, true);
  assert.ok(Math.abs(glbState.analysis.rawMin[1]) < 1e-5);
  const mFromGlb = TOOLS.computeMeasurements(glbState, 'm', 100);
  assert.ok(Math.abs(mFromGlb.mm.w - 40) < 1e-3);
  assert.ok(Math.abs(mFromGlb.mm.d - 30) < 1e-3);
  assert.ok(Math.abs(mFromGlb.mm.h - 20) < 1e-3);
  assert.ok(Math.abs(mFromGlb.volumeCm3 - 14.4) < 1e-2);
  // A GLB is in meters whatever unit is asked for: only STL, OBJ and PLY take one
  const mAsMm = TOOLS.computeMeasurements(glbState, 'mm', 100);
  assert.equal(mAsMm.sourceUnit, 'm');
  assert.ok(Math.abs(mAsMm.mm.w - 40) < 1e-3);
  assert.ok(Math.abs(mAsMm.volumeCm3 - 14.4) < 1e-2);

  // 2. GLB -> STL (scaled 250%, Y-up -> Z-up millimeters)
  const stlOut = TOOLS.exportBinaryStlBytes(glbState, {
    sourceUnit: 'm',
    scaleFactor: 2.5,
    outputInMillimeters: true,
  });
  const reParsed = TOOLS.parseStl(stlOut, 'bracket-250pct.stl');
  assert.equal(reParsed.analysis.triangles, 20);
  assert.equal(reParsed.analysis.watertight, true);
  const mRe = TOOLS.computeMeasurements(reParsed, 'mm', 100);
  assert.ok(Math.abs(mRe.mm.w - 100) < 1e-3);
  assert.ok(Math.abs(mRe.mm.d - 75) < 1e-3);
  assert.ok(Math.abs(mRe.mm.h - 50) < 1e-3);
  assert.ok(Math.abs(mRe.volumeCm3 - 14.4 * Math.pow(2.5, 3)) < 0.05);
});

test('Draco-compressed GLB reports compressed state honestly and refuses STL export cleanly', () => {
  const gltf = {
    asset: { version: '2.0' },
    scene: 0,
    scenes: [{ nodes: [0] }],
    nodes: [{ mesh: 0 }],
    meshes: [{
      primitives: [{
        attributes: { POSITION: 0 },
        extensions: { KHR_draco_mesh_compression: { bufferView: 0, attributes: { POSITION: 0 } } },
      }],
    }],
    accessors: [{ componentType: 5126, count: 300, type: 'VEC3', min: [-0.05, 0, -0.04], max: [0.05, 0.12, 0.04] }],
  };
  const dracoGlb = makeGlb(gltf);
  const state = TOOLS.inspectGlb(dracoGlb, 'compressed.glb');
  assert.equal(state.compressed, true);
  assert.equal(state.analysis.watertight, false);
  const m = TOOLS.computeMeasurements(state, 'm', 100);
  assert.ok(Math.abs(m.mm.w - 100) < 1e-3);
  assert.ok(Math.abs(m.mm.h - 120) < 1e-3);
  assert.throws(() => TOOLS.exportBinaryStlBytes(state, {}), /Draco or Meshopt/i);
});

test('ZIP archive extraction unpacks STL and multi-file glTF+BIN and extracts 3MF metadata', async () => {
  const stlBuf = Buffer.from(TOOLS.createSampleBracketStl());
  const binPos = Buffer.alloc(3 * 12);
  binPos.writeFloatLE(0, 0); binPos.writeFloatLE(0, 4); binPos.writeFloatLE(0, 8);
  binPos.writeFloatLE(1, 12); binPos.writeFloatLE(0, 16); binPos.writeFloatLE(0, 20);
  binPos.writeFloatLE(0, 24); binPos.writeFloatLE(1, 28); binPos.writeFloatLE(0, 32);

  const gltfDoc = JSON.stringify({
    asset: { version: '2.0' },
    scene: 0,
    scenes: [{ nodes: [0] }],
    nodes: [{ mesh: 0 }],
    meshes: [{ primitives: [{ attributes: { POSITION: 0 } }] }],
    accessors: [{ bufferView: 0, componentType: 5126, count: 3, type: 'VEC3', min: [0, 0, 0], max: [1, 1, 0] }],
    bufferViews: [{ buffer: 0, byteOffset: 0, byteLength: binPos.length }],
    buffers: [{ byteLength: binPos.length, uri: 'scene.bin' }],
  });

  const zipBuf = makeZip([
    { name: 'parts/bracket.stl', data: stlBuf, compress: true },
    { name: 'nested/model.gltf', data: gltfDoc, compress: true },
    { name: 'nested/scene.bin', data: binPos, compress: false },
  ]);

  // First open defaults to STL (ranked above gltf), with both candidates listed
  const res1 = await TOOLS.inspectAndPrepare(
    { name: 'pack.zip', buffer: zipBuf },
    { inflateRaw: (bytes) => inflateRawSync(bytes) }
  );
  assert.deepEqual(res1.archiveModels, ['parts/bracket.stl', 'nested/model.gltf']);
  assert.equal(res1.selectedEntry, 'parts/bracket.stl');
  assert.equal(res1.modelState.analysis.triangles, 20);

  // Switch archive entry to nested glTF + external BIN
  const res2 = await TOOLS.inspectAndPrepare(
    { name: 'pack.zip', buffer: zipBuf, selectedEntry: 'nested/model.gltf' },
    { inflateRaw: (bytes) => inflateRawSync(bytes) }
  );
  assert.equal(res2.selectedEntry, 'nested/model.gltf');
  assert.equal(res2.modelState.formatId, 'gltf');
  assert.equal(res2.modelState.analysis.triangles, 1);

  // Verify shipped 3MF file decompresses cleanly and reads unit XML
  const threeMfBuf = fs.readFileSync(path.join(SITE, 'models/printed-icosahedron.3mf'));
  assert.equal(TOOLS.sniffFormat(threeMfBuf, 'printed-icosahedron.3mf'), '3mf');
  const entries = await TOOLS.extractZipEntries(threeMfBuf, { inflateRaw: (b) => inflateRawSync(b) });
  assert.ok([...entries.keys()].some((k) => k.toLowerCase().endsWith('.model')));
});

test('printer build-plate evaluator checks direct fit, 90-degree bed rotation, and max scale factor', () => {
  const directFail = TOOLS.evaluatePrintReadiness({ w: 200, d: 170, h: 100 }, 'bambu-a1-mini');
  assert.equal(directFail.fits, false);
  assert.equal(directFail.maxScalePctToFit, 90);

  const rotatedFit = TOOLS.evaluatePrintReadiness({ w: 200, d: 230, h: 150 }, 'prusa-mk4');
  assert.equal(rotatedFit.fits, true);
  assert.equal(rotatedFit.rotatedToFit, true);
  assert.ok(Math.abs(rotatedFit.minMarginMm - 10) < 1e-6);

  const standardFit = TOOLS.evaluatePrintReadiness({ w: 40, d: 30, h: 20 }, 'bambu-p1s');
  assert.equal(standardFit.fits, true);
  assert.equal(standardFit.rotatedToFit, false);
});

test('tool pages maintain privacy copy, wheel gate, honest ARMV claims, and discovery links', () => {
  for (const rel of TOOL_PAGES) {
    const html = readSite(rel);
    assert.ok(html.includes('model-tools.js'), `${rel}: loads model-tools.js`);
    assert.ok(html.includes('view-tools.js'), `${rel}: loads view-tools.js`);
    assert.ok(html.includes('scene-gate.js'), `${rel}: loads scene-gate.js for wheel guard`);
    assert.ok(html.includes('com.gorisse.thomas.arcamera'), `${rel}: Play Store ARMV bridge`);
    assert.ok(html.includes('https://apps.apple.com/app/id6790808866'), `${rel}: App Store ARMV bridge`);
    assert.match(html, /zero upload|never uploaded|nothing is uploaded/i, `${rel}: explicit zero-upload guarantee`);
  }
  // Honest claims for shipped 3D AR Viewer (no unshipped 2D cross-section, hole/wall measurement or app-side ZIP promises; 3MF on Android only, from 3.6.31)
  const unshippedArmvPattern = /cross-section|hole diameter|wall thickness|slice 2D|cut a 2D|free on Android|extract ZIP archives directly on your phone|Open ZIP packs|3D AR Viewer opens STL, OBJ, 3MF, ZIP/i;
  for (const rel of ['index.html', ...TOOL_PAGES, 'assets/view-tools.js']) {
    assert.doesNotMatch(readSite(rel), unshippedArmvPattern, `${rel}: must only claim shipped 3D AR Viewer features`);
  }
  const openHtml = readSite('open/index.html');
  assert.ok(openHtml.includes('model-tools.js'), 'open/index.html loads model-tools.js');
  const demosHtml = readSite('demos/index.html');
  assert.ok(demosHtml.includes('/stl-viewer/'), 'demos/index.html links /stl-viewer/');
  assert.ok(demosHtml.includes('/claude-3d-builds/'), 'demos/index.html links /claude-3d-builds/');
  assert.ok(demosHtml.includes('/convert/'), 'demos/index.html links /convert/');
  assert.ok(demosHtml.includes('/16kb/'), 'demos/index.html links /16kb/');
  const prodHtml = readSite('production.html');
  assert.ok(prodHtml.includes('/16kb/'), 'production.html links /16kb/');

  // Privacy guard in analytics instrumentation: tool events must not include url or fileName values
  const uiJs = readSite('assets/view-tools.js');
  assert.doesNotMatch(uiJs, /trackToolEvent\([^)]*(?:fileName|remoteUrl|currentState\.name)/);
});

test('vertex welding stitches floating-point pole/seam rounding on closed UV spheres while keeping real gaps open', () => {
  const R = 25; // 25 mm radius -> analytic volume = 4/3 * pi * 2.5^3 = 65.45 cm3
  const segsU = 32;
  const segsV = 16;
  const tris = [];
  const pushTri = (a, b, c) => tris.push(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2]);

  // Compute each triangle vertex independently with realistic 1e-8 mm rounding jitter at poles/seam
  function spherePt(u, v, jitterSeed) {
    const theta = (u / segsU) * Math.PI * 2;
    const phi = (v / segsV) * Math.PI;
    const sinPhi = Math.sin(phi);
    const jitter = (jitterSeed % 7 - 3) * 1e-8;
    return [
      R * sinPhi * Math.cos(theta) + jitter,
      R * sinPhi * Math.sin(theta) - jitter,
      R * Math.cos(phi) + jitter * 0.5,
    ];
  }

  for (let v = 0; v < segsV; v++) {
    for (let u = 0; u < segsU; u++) {
      const p00 = spherePt(u, v, u * 13 + v);
      const p10 = spherePt(u + 1, v, (u + 1) * 17 + v);
      const p01 = spherePt(u, v + 1, u * 19 + v + 1);
      const p11 = spherePt(u + 1, v + 1, (u + 1) * 23 + v + 1);
      if (v > 0) pushTri(p00, p01, p10);
      if (v < segsV - 1) pushTri(p10, p01, p11);
    }
  }

  const closedPos = new Float32Array(tris);
  const closed = TOOLS.analyzeTriangleSoup(closedPos);
  assert.equal(closed.watertight, true, 'Closed UV sphere with 1e-8 mm rounding jitter must be watertight');
  assert.equal(closed.openEdges, 0);
  assert.equal(closed.nonManifoldEdges, 0);
  const volCm3 = closed.rawVolume / 1000;
  assert.ok(volCm3 > 63 && volCm3 < 66, `Expected ~65 cm3 closed sphere volume, got ${volCm3}`);

  // Genuine gap (shift one triangle's vertex by 0.5 mm) must still report open boundary edges
  const gappedPos = new Float32Array(tris);
  gappedPos[0] += 0.5;
  const gapped = TOOLS.analyzeTriangleSoup(gappedPos);
  assert.equal(gapped.watertight, false, 'Real 0.5 mm gap must remain non-watertight');
  assert.ok(gapped.openEdges > 0);
  assert.equal(gapped.rawVolume, null);
});

test('a binary STL that is cut or padded is called incomplete or damaged', () => {
  const validBuf = TOOLS.createSampleBracketStl(); // 1084 bytes, 20 triangles

  // Truncated mid-data (500 of 1084 bytes)
  const truncatedMid = validBuf.slice(0, 500);
  assert.throws(
    () => TOOLS.parseStl(truncatedMid, 'broken.stl'),
    (err) => /download is incomplete/i.test(err.message)
  );

  // Truncated inside 84-byte header
  const truncatedHeader = validBuf.slice(0, 40);
  assert.throws(
    () => TOOLS.parseStl(truncatedHeader, 'tiny.stl'),
    (err) => /not an STL file/i.test(err.message)
  );

  // Trailing unexpected bytes
  const padded = Buffer.concat([Buffer.from(validBuf), Buffer.alloc(24)]);
  assert.throws(
    () => TOOLS.parseStl(padded, 'extra.stl'),
    (err) => /file is damaged/i.test(err.message)
  );
});

test('view-tools scrolls to top on file open and clears stale metrics after an unreadable file', async () => {
  const uiCode = readSite('assets/view-tools.js');
  const makeEl = (id) => ({
    id,
    hidden: id === 'vp-viewer' || id === 'vt-workbench' || id === 'vp-error',
    textContent: '',
    value: '100',
    checked: true,
    disabled: false,
    className: '',
    dataset: {},
    attributes: {},
    classList: {
      _set: new Set(),
      add(c) { this._set.add(c); },
      remove(c) { this._set.delete(c); },
      contains(c) { return this._set.has(c); },
    },
    addEventListener() {},
    setAttribute(k, v) { this.attributes[k] = v; },
    getAttribute(k) { return this.attributes[k] || null; },
    replaceChildren() {},
    appendChild() {},
  });

  const elements = new Map();
  const getEl = (id) => {
    if (!elements.has(id)) elements.set(id, makeEl(id));
    return elements.get(id);
  };

  const scrollCalls = [];
  const viewerStub = {
    async loadModel() {},
    whenReady: async () => {},
    onFrame: (cb) => { cb(); cb(); return () => {}; },
    requestRender() {},
    setBackgroundColor() {},
    setStudio() {},
  };

  const sandbox = {
    SVModelTools: TOOLS,
    URL: Object.assign(function (u, b) { return new URL(u, b); }, {
      createObjectURL: () => 'blob:mock-1',
      revokeObjectURL() {},
    }),
    Blob: class {},
    Promise,
    Error,
    Number,
    Math,
    String,
    Array,
    Uint8Array,
    Float32Array,
    DataView,
    setTimeout,
    clearTimeout,
    console: { warn() {}, error() {}, log() {} },
    navigator: { userAgent: 'Desktop', platform: 'MacIntel', maxTouchPoints: 0 },
    location: { origin: 'https://sceneview.dev', pathname: '/stl-viewer/', search: '' },
    matchMedia: () => ({ matches: false }),
    getComputedStyle: () => ({ getPropertyValue: () => '#0b0f1a' }),
    MutationObserver: class { observe() {} },
    SceneView: { async create() { return viewerStub; } },
    document: {
      documentElement: { getAttribute: () => 'dark' },
      body: { getAttribute: () => 'stl', appendChild() {}, removeChild() {} },
      head: { appendChild() {} },
      activeElement: null,
      title: '',
      getElementById: getEl,
      querySelector: () => null,
      querySelectorAll: () => [],
      createElement: () => makeEl('dyn'),
    },
    window: {
      addEventListener() {},
      scrollTo(x, y) { scrollCalls.push([x, y]); },
      SVModelTools: TOOLS,
      SceneView: { async create() { return viewerStub; } },
    },
  };
  sandbox.window.window = sandbox.window;
  sandbox.window.document = sandbox.document;
  sandbox.globalThis = sandbox;

  vm.runInNewContext(uiCode, sandbox);
  assert.ok(sandbox.window.SVViewTools, 'SVViewTools mounted');

  // 1. Open valid sample STL -> scrolls to (0, 0) and populates inspector workbench
  await sandbox.window.SVViewTools.openSample('bracket-stl');
  assert.ok(scrollCalls.some(([x, y]) => x === 0 && y === 0), 'Opening a sample must scroll to top');
  assert.equal(getEl('vt-workbench').hidden, false);
  assert.equal(getEl('vt-dim-w').textContent, '40.0 mm');
  assert.equal(getEl('vt-format-pill').textContent, 'STL (Binary)');
  assert.equal(getEl('vt-format-pill').hidden, false);

  // 2. Open truncated binary STL -> scrolls to top, says the download is incomplete, hides all stale metrics
  scrollCalls.length = 0;
  const badBuf = TOOLS.createSampleBracketStl().slice(0, 500);
  await sandbox.window.SVViewTools.openLocalFiles([{
    name: 'corrupt-part.stl',
    arrayBuffer: async () => badBuf,
  }]);
  assert.ok(scrollCalls.some(([x, y]) => x === 0 && y === 0), 'Opening a local file must scroll to top');
  assert.equal(getEl('vp-error').hidden, false, 'Error panel must be visible');
  assert.match(getEl('vp-error-text').textContent, /download is incomplete/i);
  assert.equal(getEl('vt-workbench').hidden, true, 'Stale inspector workbench must be hidden after error');
  assert.equal(getEl('vt-stage-tools').hidden, true, 'Stale stage controls must be hidden after error');
  assert.equal(getEl('vt-format-pill').hidden, true, 'Stale format pill must be hidden after error');
  assert.equal(getEl('vt-size-pill').hidden, true, 'Stale size pill must be hidden after error');
});

// ─── Numbers a print relies on ───────────────────────────────────────────────

const near = (actual, expected, tolerance, message) =>
  assert.ok(Math.abs(actual - expected) <= tolerance, `${message || 'value'}: expected ${expected}, got ${actual}`);
const inflateRaw = (bytes) => inflateRawSync(bytes);
const read = (files, options) => TOOLS.inspectAndPrepare({ files }, { inflateRaw, ...options });

/** Triangles of an axis-aligned box, wound outwards. */
function box(x0, y0, z0, x1, y1, z1) {
  const v = [[x0, y0, z0], [x1, y0, z0], [x1, y1, z0], [x0, y1, z0], [x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]];
  const quads = [[0, 3, 2, 1], [4, 5, 6, 7], [0, 1, 5, 4], [2, 3, 7, 6], [1, 2, 6, 5], [3, 0, 4, 7]];
  return quads.flatMap(([a, b, c, d]) => [a, b, c, a, c, d]).flatMap(i => v[i]);
}

/** A glTF whose only mesh is these positions; `patch` edits the document before it is packed. */
function meshGlb(positions, nodes, patch) {
  const bin = Buffer.from(new Float32Array(positions).buffer);
  const axis = k => positions.filter((_, i) => i % 3 === k);
  const gltf = {
    asset: { version: '2.0' }, scene: 0, scenes: [{ nodes: nodes.map((_, i) => i) }], nodes,
    meshes: [{ primitives: [{ attributes: { POSITION: 0 } }] }],
    accessors: [{ bufferView: 0, componentType: 5126, count: positions.length / 3, type: 'VEC3', min: [0, 1, 2].map(k => Math.min(...axis(k))), max: [0, 1, 2].map(k => Math.max(...axis(k))) }],
    bufferViews: [{ buffer: 0, byteLength: bin.length }],
    buffers: [{ byteLength: bin.length }],
  };
  if (patch) patch(gltf);
  return makeGlb(gltf, bin);
}

const meshXml = (positions) => {
  const vertices = [], triangles = [];
  for (let i = 0; i < positions.length; i += 3) vertices.push(`<vertex x="${positions[i]}" y="${positions[i + 1]}" z="${positions[i + 2]}"/>`);
  for (let i = 0; i < vertices.length; i += 3) triangles.push(`<triangle v1="${i}" v2="${i + 1}" v3="${i + 2}"/>`);
  return `<mesh><vertices>${vertices.join('')}</vertices><triangles>${triangles.join('')}</triangles></mesh>`;
};
const modelXml = (resources, build, unit = 'millimeter') =>
  `<?xml version="1.0"?><model unit="${unit}" xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02" xmlns:p="http://schemas.microsoft.com/3dmanufacturing/production/2015/06"><resources>${resources}</resources><build>${build}</build></model>`;
const threeMf = (root, extra = []) => makeZip([
  { name: '[Content_Types].xml', data: '<Types/>' },
  { name: '3D/3dmodel.model', data: root, compress: true },
  ...extra,
]);

test('an STL is measured in the unit of the file, and the unit it is displayed in changes nothing', () => {
  const part = TOOLS.parseStl(TOOLS.createSampleBracketStl(), 'bracket.stl');
  const m = TOOLS.computeMeasurements(part, 'mm', 100);
  near(m.in.w, 40 / 25.4, 1e-6, '40 mm read in inches');
  near(m.mm.w, 40, 1e-6, 'and still 40 mm');
  // Saying that the FILE is in inches is another matter.
  near(TOOLS.computeMeasurements(part, 'in', 100).mm.w, 1016, 1e-3, 'a file drawn in inches');
  assert.equal(TOOLS.formatLength(0.4, 'mm'), '0.40');
  assert.equal(TOOLS.formatLength(0.04, 'mm'), '0.04', 'a thin wall is never shown as zero');
});

test('scale to fit is a percentage of the original part, whatever scale is already set', () => {
  const part = TOOLS.parseStl(TOOLS.createSampleBracketStl(), 'bracket.stl');
  const at500 = TOOLS.evaluatePrintReadiness(TOOLS.computeMeasurements(part, 'mm', 500).mm, 'bambu-a1-mini', 500);
  assert.equal(at500.fits, false);
  assert.equal(at500.maxScalePctToFit, 450, '40 mm at 450 % fills the 180 mm bed');
  assert.equal(TOOLS.evaluatePrintReadiness(TOOLS.computeMeasurements(part, 'mm', 450).mm, 'bambu-a1-mini', 450).fits, true);
  // A 400 mm part already at 50 % still has to go down to 45 % of the original.
  assert.equal(TOOLS.evaluatePrintReadiness({ w: 200, d: 20, h: 20 }, 'bambu-a1-mini', 50).maxScalePctToFit, 45);
});

test('printer volumes are those of the makers, and a rounding error is not a verdict', () => {
  const fits = (w, d, h, id) => TOOLS.evaluatePrintReadiness({ w, d, h }, id, 100);
  assert.equal(fits(100, 100, 240, 'prusa-core-one').fits, true, 'the CORE One prints 270 mm high');
  assert.equal(fits(100, 100, 240, 'prusa-mk4').fits, false, 'the MK4 stops at 220 mm');
  assert.equal(fits(100, 100, 255, 'bambu-p1s').fits, false, 'the P1S profile stops at 250 mm');
  assert.equal(fits(100, 100, 255, 'bambu-a1').fits, true, 'the A1 prints 256 mm high');
  assert.equal(fits(180.00000715, 180, 180, 'bambu-a1-mini').fits, true, 'float noise on a 180 mm part');
  assert.equal(fits(180.1, 180, 180, 'bambu-a1-mini').fits, false);
  // Bambu Studio keeps the front-left corner of the P1S and X1C beds free: a full-bed part collides.
  const corner = fits(256, 256, 20, 'bambu-p1s');
  assert.equal(corner.fits, false);
  assert.equal(corner.cornerConflict, true);
  assert.equal(fits(250, 220, 20, 'bambu-p1s').fits, true);
  // The suggested scale fits once applied, on every bed.
  for (const plate of TOOLS.PRINTER_PRESETS) {
    const big = { w: 733, d: 411, h: 512 };
    const pct = TOOLS.evaluatePrintReadiness(big, plate.id, 100).maxScalePctToFit;
    const at = p => TOOLS.evaluatePrintReadiness({ w: big.w * p / 100, d: big.d * p / 100, h: big.h * p / 100 }, plate.id, p).fits;
    assert.equal(at(pct), true, `${plate.name} at ${pct} %`);
    assert.equal(at(pct + 0.2), false, `${plate.name} at ${pct + 0.2} %`);
  }
});

test('the printer lists in the pages are the volumes the check uses', () => {
  const expected = TOOLS.PRINTER_PRESETS.map(p => `${p.id}|${p.name} (${p.x} × ${p.y} × ${p.z} mm)`);
  for (const rel of TOOL_PAGES) {
    const select = /<select id="vt-plate"[^>]*>([\s\S]*?)<\/select>/.exec(readSite(rel))[1];
    assert.deepEqual([...select.matchAll(/<option value="([^"]+)"[^>]*>([^<]+)</g)].map(m => `${m[1]}|${m[2]}`), expected, rel);
  }
});

test('a GLB is measured with its mirrors and quantized positions, compressed or not', () => {
  const cube = box(0, 0, 0, 0.04, 0.02, 0.03); // 24 cm3
  // A second copy mirrored in X at half width: volumes add up, they do not cancel out.
  const mirrored = TOOLS.inspectGlb(meshGlb(cube, [{ mesh: 0 }, { mesh: 0, translation: [-1, 0, 0], scale: [-0.5, 1, 1] }]), 'mirror.glb');
  assert.equal(mirrored.analysis.watertight, true);
  near(TOOLS.computeMeasurements(mirrored, null, 100).volumeCm3, 36, 1e-3, 'volume of a part and its mirrored half');
  const back = TOOLS.parseStl(TOOLS.exportBinaryStlBytes(mirrored, { scaleFactor: 1 }), 'mirror.stl');
  near(back.analysis.rawVolume, 36000, 1, 'volume of the STL written from it');

  // KHR_mesh_quantization: normalized shorts, scaled back by the node. Bounds are in file units.
  const quantized = compressed => makeGlb({
    asset: { version: '2.0' }, scene: 0, scenes: [{ nodes: [0] }],
    extensionsUsed: ['KHR_mesh_quantization'], extensionsRequired: ['KHR_mesh_quantization'],
    nodes: [{ mesh: 0, scale: [2, 2, 2] }],
    meshes: [{ primitives: [{ attributes: { POSITION: 0 } }] }],
    accessors: [{ bufferView: 0, componentType: 5122, normalized: true, count: 3, type: 'VEC3', min: [-32767, 0, 0], max: [32767, 16384, 0] }],
    bufferViews: [compressed
      ? { buffer: 0, byteLength: 24, byteStride: 8, extensions: { EXT_meshopt_compression: { buffer: 0, byteLength: 24, byteStride: 8, count: 3, mode: 'ATTRIBUTES' } } }
      : { buffer: 0, byteLength: 24, byteStride: 8 }],
    buffers: [{ byteLength: 24 }],
  }, Buffer.from(new Int16Array([-32767, 0, 0, 0, 32767, 0, 0, 0, 0, 16384, 0, 0]).buffer));
  for (const compressed of [false, true]) {
    const m = TOOLS.computeMeasurements(TOOLS.inspectGlb(quantized(compressed), 'q.glb'), null, 100);
    near(m.m.w, 4, 1e-3, `width, compressed: ${compressed}`);
    near(m.m.h, 1, 1e-3, `height, compressed: ${compressed}`);
  }
});

test('a GLB this page cannot rebuild gets no measure, no verdict and no download', async () => {
  const cube = box(0, 0, 0, 0.04, 0.02, 0.03);
  const cases = {
    'morph target': g => { g.meshes[0].weights = [1]; g.meshes[0].primitives[0].targets = [{ POSITION: 0 }]; },
    'GPU instances': g => { g.nodes.push({ mesh: 0, extensions: { EXT_mesh_gpu_instancing: { attributes: { TRANSLATION: 0 } } } }); g.scenes[0].nodes.push(1); },
    'skin': g => { g.skins = [{ joints: [0] }]; g.nodes[0].skin = 0; },
  };
  for (const [name, patch] of Object.entries(cases)) {
    const { modelState, previewGlbBytes } = await read([{ name: 'part.glb', buffer: meshGlb(cube, [{ mesh: 0 }], patch) }]);
    assert.equal(TOOLS.isMeasured(modelState), false, name);
    assert.ok(modelState.unmeasured[0].length > 20, `${name}: says why`);
    const m = TOOLS.computeMeasurements(modelState, null, 100);
    assert.equal(m.measured, false, name);
    assert.ok(Number.isNaN(m.mm.w), name);
    assert.equal(m.volumeCm3, null, name);
    assert.throws(() => TOOLS.exportGlbBytes(modelState, {}), undefined, name);
    assert.throws(() => TOOLS.exportBinaryStlBytes(modelState, {}), undefined, name);
    assert.ok(previewGlbBytes.length > 0, `${name}: still shown`);
  }
});

test('a closed mesh needs a volume, and concave faces are cut as drawn', () => {
  const sheet = TOOLS.analyzeTriangleSoup(new Float32Array([0, 0, 0, 10, 0, 0, 0, 10, 0, 0, 0, 0, 0, 10, 0, 10, 0, 0]));
  assert.equal(sheet.watertight, false, 'two triangles back to back hold nothing');
  assert.equal(sheet.rawVolume, null);
  const u = 'v 0 0 0\nv 40 0 0\nv 40 30 0\nv 30 30 0\nv 30 10 0\nv 10 10 0\nv 10 30 0\nv 0 30 0\nf 1 2 3 4 5 6 7 8\n';
  near(TOOLS.parseObj(Buffer.from(u), 'u.obj').analysis.surfaceArea, 800, 1e-3, 'area of a U-shaped face in mm2');
  const ply = ['ply', 'format ascii 1.0', 'element vertex 8', 'property float x', 'property float y', 'property float z', 'element face 1', 'property list uchar int vertex_indices', 'end_header',
    '0 0 0', '40 0 0', '40 30 0', '30 30 0', '30 10 0', '10 10 0', '10 30 0', '0 30 0', '8 0 1 2 3 4 5 6 7'].join('\n');
  near(TOOLS.parsePly(Buffer.from(ply), 'u.ply').analysis.surfaceArea, 800, 1e-3, 'the same face in a PLY');
});

test('a 3MF in one file is measured, colored and exported whole', async () => {
  const half = box(0, 0, 0, 10, 10, 10);
  // Two instances of one object, the second one mirrored and moved: 300 mm apart.
  const xml = modelXml(`<object id="1" type="model">${meshXml(half)}</object><object id="2" type="model"><components><component objectid="1"/><component objectid="1" transform="-1 0 0 0 1 0 0 0 1 310 0 0"/></components></object>`, '<item objectid="2"/>');
  const { modelState } = await read([{ name: 'pair.3mf', buffer: threeMf(xml) }]);
  assert.equal(TOOLS.isMeasured(modelState), true);
  const m = TOOLS.computeMeasurements(modelState, 'in', 100); // the 3MF states millimeters: "in" is ignored
  near(m.mm.w, 310, 1e-3);
  near(m.volumeCm3, 2, 1e-6);
  assert.equal(modelState.analysis.shells, 2);
  assert.equal(TOOLS.parseStl(TOOLS.exportBinaryStlBytes(modelState, { sourceUnit: 'mm', scaleFactor: 1 }), 'p.stl').analysis.triangles, 24);
  const inches = await read([{ name: 'inch.3mf', buffer: threeMf(modelXml(`<object id="1">${meshXml(half)}</object>`, '<item objectid="1"/>', 'inch')) }]);
  near(TOOLS.computeMeasurements(inches.modelState, null, 100).mm.w, 254, 1e-3);

  // The sample the site ships: same triangles as the SDK's own converter, and centered on the floor.
  const sample = await read([{ name: 'printed-icosahedron.3mf', buffer: fs.readFileSync(path.join(SITE, 'models/printed-icosahedron.3mf')) }]);
  const kotlin = { Filament: {}, TextEncoder, TextDecoder, Uint8Array, ArrayBuffer, console: { log() {}, warn() {}, error() {} } };
  kotlin.window = kotlin;
  vm.runInNewContext(readSite('js/sceneview-web.js'), kotlin);
  const bytes = fs.readFileSync(path.join(SITE, 'models/printed-icosahedron.3mf'));
  const glb = kotlin.sceneview.threeMfToGlb(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength));
  const reference = TOOLS.inspectGlb(Buffer.from(glb.buffer || glb, glb.byteOffset || 0, glb.byteLength), 'reference.glb');
  const ours = TOOLS.computeMeasurements(sample.modelState, null, 100), theirs = TOOLS.computeMeasurements(reference, null, 100);
  assert.equal(sample.modelState.analysis.triangles, reference.analysis.triangles);
  assert.equal(sample.modelState.materialsCount, reference.materialsCount);
  for (const k of ['w', 'd', 'h']) near(ours.mm[k], theirs.mm[k], 1e-2, k);
  near(ours.volumeCm3, theirs.volumeCm3, 1e-2);
  const exported = TOOLS.inspectGlb(TOOLS.exportGlbBytes(sample.modelState, { centerAndGround: true }), 'out.glb');
  near(exported.analysis.rawMin[1], 0, 1e-6, 'the exported part stands on the floor');
  near(exported.analysis.rawMin[0] + exported.analysis.rawMax[0], 0, 1e-6, 'and is centered');
});

test('a 3MF this page cannot vouch for is shown without numbers', async () => {
  const cube = box(0, 0, 0, 10, 10, 10);
  const single = `<object id="1">${meshXml(cube)}</object>`;
  const settings = (subtype) => [{ name: 'Metadata/model_settings.config', data: `<config><object id="1"><part id="1" subtype="${subtype}"></part></object></config>` }];
  const cut = `<object id="1"><components><component objectid="8"/><component objectid="9"/></components></object><object id="8">${meshXml(cube)}</object><object id="9">${meshXml(box(2, 2, 2, 4, 4, 12))}</object>`;
  const cases = {
    'a part that is missing': [threeMf(modelXml(`${single}<object id="2"><components><component objectid="7"/></components></object>`, '<item objectid="1"/><item objectid="2"/>')), 12, /not in the file/],
    'two units': [threeMf(modelXml('<object id="1"><components><component p:path="/3D/Objects/a.model" objectid="1"/></components></object>', '<item objectid="1"/>'),
      [{ name: '3D/Objects/a.model', data: modelXml(single, '', 'inch') }]), 12, /one unit/],
    'a cut-out': [threeMf(modelXml(cut, '<item objectid="1"/>'), [{ name: 'Metadata/model_settings.config', data: '<config><object id="1"><part id="8" subtype="normal_part"></part><part id="9" subtype="negative_part"></part></object></config>' }]), 12, /cuts a shape out/],
  };
  for (const [name, [buffer, triangles, reason]] of Object.entries(cases)) {
    const { modelState, previewGlbBytes } = await read([{ name: 'project.3mf', buffer }]);
    assert.equal(TOOLS.isMeasured(modelState), false, name);
    assert.match(modelState.unmeasured.join(' '), reason, name);
    assert.doesNotMatch(modelState.notes.join(' '), /This is the size|Measured straight/, name);
    assert.equal(modelState.analysis.watertight, false, name);
    assert.throws(() => TOOLS.exportBinaryStlBytes(modelState, {}), undefined, name);
    assert.equal(TOOLS.inspectGlb(previewGlbBytes, 'p.glb').analysis.triangles, triangles, `${name}: every part that could be read is shown`);
    assert.match(TOOLS.describeModel(modelState), /not measured/, name);
  }
  // A modifier changes how the part is printed, not its shape: left out, and nothing to say.
  for (const subtype of ['modifier_part', 'support_enforcer', 'support_blocker']) {
    const { modelState } = await read([{ name: 'project.3mf', buffer: threeMf(modelXml(cut, '<item objectid="1"/>'), [{ name: 'Metadata/model_settings.config', data: `<config><object id="1"><part id="8" subtype="normal_part"></part><part id="9" subtype="${subtype}"></part></object></config>` }]) }]);
    assert.equal(TOOLS.describeModel(modelState), '3MF · 10.0 × 10.0 × 10.0 mm · 12 triangles', subtype);
  }
  const whole = await read([{ name: 'project.3mf', buffer: threeMf(modelXml(single, '<item objectid="1"/>'), settings('normal_part')) }]);
  assert.equal(TOOLS.isMeasured(whole.modelState), true);
  await assert.rejects(read([{ name: 'sliced.gcode.3mf', buffer: threeMf(modelXml('', ''), [{ name: 'Metadata/plate_1.gcode', data: 'G1' }]) }]), /sliced print/);
  await assert.rejects(read([{ name: 'loop.3mf', buffer: threeMf(modelXml('<object id="1"><components><component objectid="1"/></components></object>', '<item objectid="1"/>')) }]), /This file is damaged/);
});

// ─── Slicer projects ─────────────────────────────────────────────────────────

// Written by Bambu Studio 02.09.02.62 from four STL files of ours: 2 plates, 5 parts, 4 filaments.
const samplePlanter = () => fs.readFileSync(path.join(SITE, 'models/sample-planter-project.3mf'));
const openPart = (files, selectedPart) => TOOLS.inspectAndPrepare({ files, selectedPart }, { inflateRaw });
const sizeOf = modelState => { const m = TOOLS.computeMeasurements(modelState, 'mm', 100); return [m.mm.w, m.mm.d, m.mm.h]; };

test('a project written by Bambu Studio opens plate by plate and part by part, at the size of its STL files', async () => {
  const project = [{ name: 'planter.3mf', buffer: samplePlanter() }];
  const first = await read(project);
  assert.equal(first.selectedPart, first.projectParts[0].key);
  assert.deepEqual(first.projectParts.map(p => [p.group, p.label]), [
    ['Plate 1: Planter', 'Plate 1: Planter · both parts'], ['Plate 1: Planter', 'planter_1'], ['Plate 1: Planter', 'saucer_1'],
    ['Plate 2: Hooks and label', 'Plate 2: Hooks and label · all 3 parts'], ['Plate 2: Hooks and label', 'hook_1'], ['Plate 2: Hooks and label', 'hook_2'], ['Plate 2: Hooks and label', 'label_1'],
  ]);
  assert.match(first.modelState.notes.join(' '), /size of 2 parts together/);
  assert.deepEqual(first.projectParts.map(p => p.colors.join(' ')), ['#D96C47 #F1E4CC', '#D96C47', '#F1E4CC', '#3E7C6B #2E4A7D', '#3E7C6B', '#3E7C6B', '#2E4A7D']);
  assert.deepEqual(first.modelState.materialGroups.map(g => [g.name, g.triCount]), [['#D96C47', 1728], ['#F1E4CC', 768]], 'the filament of each part');
  // Size and volume as `BambuStudio --info` gives them for the STL each part came from. On the plate
  // the planter is turned by 137 degrees: its size is that of the part, not of its shadow.
  const stl = { planter_1: [[82, 82, 64], 45.324], saucer_1: [[92, 92, 8], 20.421], hook_1: [[36, 52, 8], 4.182], hook_2: [[36, 52, 8], 4.182], label_1: [[86, 16, 2.4], 2.940] };
  for (const { key, label, size } of first.projectParts.filter(p => p.label in stl)) {
    const { modelState } = await openPart(project, key);
    sizeOf(modelState).forEach((value, axis) => { near(value, stl[label][0][axis], 1e-2, label); near(size[axis], value, 1e-2, `${label} in the list`); });
    near(TOOLS.computeMeasurements(modelState, 'mm', 100).volumeCm3, stl[label][1], 1e-2, label);
    assert.equal(modelState.saveAs, label);
    const saved = TOOLS.parseStl(TOOLS.exportBinaryStlBytes(modelState, { outputInMillimeters: true }), 'out.stl');
    sizeOf(saved).forEach((value, axis) => near(value, stl[label][0][axis], 1e-2, `${label} saved as STL`));
  }
  // A key that is not in this file falls back to the first plate.
  assert.equal((await openPart(project, 'plate-9')).selectedPart, first.projectParts[0].key);
});

test('parts that are not printed stay out, and a part alone has nothing to choose', async () => {
  const cube = `<object id="1">${meshXml(box(0, 0, 0, 10, 10, 10))}</object>`;
  const skipped = await read([{ name: 'a.3mf', buffer: threeMf(modelXml(cube, '<item objectid="1"/><item objectid="1" transform="1 0 0 0 1 0 0 0 1 500 0 0" printable="0"/>')) }]);
  assert.deepEqual(sizeOf(skipped.modelState), [10, 10, 10]);
  assert.match(skipped.modelState.notes.join(' '), /not printed, and left out/);
  assert.equal(skipped.projectParts, null);
  const copies = await read([{ name: 'a.3mf', buffer: threeMf(modelXml(cube, '<item objectid="1"/><item objectid="1" transform="1 0 0 0 1 0 0 0 1 30 0 0"/>')) }]);
  assert.deepEqual(copies.projectParts.map(p => p.label), ['Both parts together', 'Part 1 (2 copies)']);
  assert.deepEqual(sizeOf(copies.modelState), [40, 10, 10]);
  // The production extension lets the main file place parts it does not hold.
  const outside = await read([{ name: 'a.3mf', buffer: threeMf(modelXml('', '<item objectid="1" p:path="/3D/Objects/a.model"/>'), [{ name: '3D/Objects/a.model', data: modelXml(cube, '') }]) }]);
  assert.deepEqual(sizeOf(outside.modelState), [10, 10, 10]);
});

test('painted faces are cut along the paint for the eye and GLB, and STL keeps the author’s mesh', async () => {
  const cube = meshXml(box(0, 0, 0, 10, 10, 10));
  const area = (state, name) => {
    const g = state.materialGroups.find(group => group.name === name);
    let sum = 0;
    for (let t = g ? g.triStart : 0; g && t < g.triStart + g.triCount; t++) {
      const p = state.positions.subarray(t * 9, t * 9 + 9);
      const u = [p[3] - p[0], p[4] - p[1], p[5] - p[2]], v = [p[6] - p[0], p[7] - p[1], p[8] - p[2]];
      sum += Math.hypot(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]) / 2;
    }
    return sum;
  };
  // 8: the whole face in filament 2. 841: cut in two halves, filament 2 then 1. 0C: filament 3.
  const paint = (attribute) => ['8', '841', '0C'].reduce((xml, code, i) => xml.replace(`v1="${i * 3}" v2`, `${attribute}="${code}" v1="${i * 3}" v2`), cube);
  const bambu = threeMf(modelXml(`<object id="1">${paint('paint_color')}</object>`, '<item objectid="1"/>'), [
    { name: 'Metadata/project_settings.config', data: '{"filament_colour":["#FF0000","#00FF00","#0000FFFF"]}' }]);
  const prusa = threeMf(modelXml(`<object id="1">${paint('slic3rpe:mmu_segmentation')}</object>`, '<item objectid="1"/>'), [
    { name: 'Metadata/Slic3r_PE.config', data: '; extruder_colour = ;#00FF00;\n; filament_colour = #FF0000;#123456;#0000FF\n' },
    { name: 'Metadata/Slic3r_PE_model.config', data: '<config><object id="1"><metadata type="object" key="extruder" value="1"/><volume firstid="0" lastid="11"><metadata type="volume" key="volume_type" value="ModelPart"/></volume></object></config>' }]);
  for (const [name, buffer] of Object.entries({ bambu, prusa })) {
    const { modelState } = await read([{ name: `${name}.3mf`, buffer }]);
    near(area(modelState.painted, '#00FF00'), 50 + 25, 1e-3, `${name}: filament 2`);
    near(area(modelState.painted, '#0000FF'), 50, 1e-3, `${name}: filament 3`);
    near(area(modelState.painted, '#FF0000'), 600 - 125, 1e-3, `${name}: what is not painted`);
    assert.equal(modelState.painted.positions.length / 9, 13);
    assert.equal(TOOLS.parseStl(TOOLS.exportBinaryStlBytes(modelState, {}), 'o.stl').analysis.triangles, 12);
    assert.equal(TOOLS.inspectGlb(TOOLS.exportGlbBytes(modelState, {}), 'o.glb').analysis.triangles, 13);
  }
  const unpainted = await read([{ name: 'a.3mf', buffer: threeMf(modelXml(`<object id="1">${paint('paint_color')}</object>`, '<item objectid="1"/>')) }]);
  assert.equal(unpainted.modelState.painted, null, 'without filament colors there is nothing to show');
  // PrusaSlicer keeps every volume in one mesh: a negative one is a range of its triangles.
  const cutOut = threeMf(modelXml(`<object id="1">${meshXml([...box(0, 0, 0, 10, 10, 10), ...box(3, 3, 3, 6, 6, 20)])}</object>`, '<item objectid="1"/>'), [
    { name: 'Metadata/Slic3r_PE_model.config', data: '<config><object id="1"><volume firstid="0" lastid="11"><metadata type="volume" key="volume_type" value="ModelPart"/></volume><volume firstid="12" lastid="23"><metadata type="volume" key="volume_type" value="NegativeVolume"/></volume></object></config>' }]);
  const cut = await read([{ name: 'cut.3mf', buffer: cutOut }]);
  assert.match(cut.modelState.unmeasured.join(' '), /cuts a shape out/);
  assert.equal(TOOLS.inspectGlb(cut.previewGlbBytes, 'p.glb').analysis.triangles, 12);
});

test('a 3MF with 64-bit sizes opens, as the calibration files of OrcaSlicer have them', async () => {
  const model = modelXml(`<object id="1">${meshXml(box(0, 0, 0, 10, 20, 30))}</object>`, '<item objectid="1"/>');
  const small = threeMf(model);
  const end = small.lastIndexOf(Buffer.from([0x50, 0x4b, 5, 6]));
  const start = small.readUInt32LE(end + 16);
  const u64 = (...values) => { const b = Buffer.alloc(values.length * 8); values.forEach((v, i) => b.writeBigUInt64LE(BigInt(v), i * 8)); return b; };
  const table = [];
  for (let at = start; at < end;) {
    const head = Buffer.from(small.subarray(at, at + 46)), name = small.subarray(at + 46, at + 46 + head.readUInt16LE(28));
    // Another extra field first, then the sizes, in the order of the format.
    const extra = Buffer.concat([Buffer.from([0x0a, 0, 4, 0, 1, 2, 3, 4, 1, 0, 24, 0]), u64(head.readUInt32LE(24), head.readUInt32LE(20), head.readUInt32LE(42))]);
    for (const field of [20, 24, 42]) head.writeUInt32LE(0xffffffff, field);
    head.writeUInt16LE(extra.length, 30);
    table.push(head, name, extra);
    at += 46 + name.length;
  }
  const directory = Buffer.concat(table), entries = small.readUInt16LE(end + 10);
  const record = Buffer.alloc(24);
  record.writeUInt32LE(0x06064b50, 0);
  const tail = Buffer.from(small.subarray(end));
  tail.writeUInt16LE(0xffff, 10); tail.writeUInt32LE(0xffffffff, 12); tail.writeUInt32LE(0xffffffff, 16);
  const locator = Buffer.concat([Buffer.from([0x50, 0x4b, 6, 7, 0, 0, 0, 0]), u64(start + directory.length), Buffer.from([1, 0, 0, 0])]);
  // The record is 56 bytes: 24 of header, then entries on this disk, entries, size and place of the table.
  const wide = Buffer.concat([small.subarray(0, start), directory, record, u64(entries, entries, directory.length, start), locator, tail]);
  assert.deepEqual(sizeOf((await read([{ name: 'wide.3mf', buffer: wide }])).modelState), [10, 20, 30]);
  wide.writeUInt32LE(0, wide.length - 42); // the short fields point to a 64-bit record that is not there
  await assert.rejects(read([{ name: 'wide.3mf', buffer: wide }]), /damaged/);
});

// ─── Files that lie, swell or call home ──────────────────────────────────────

test('counts are checked before memory is spent on them', async () => {
  const before = process.memoryUsage().arrayBuffers;
  const ply = Buffer.from('ply\nformat binary_little_endian 1.0\nelement vertex 300000000\nproperty float x\nproperty float y\nproperty float z\nelement face 1\nproperty list uchar int vertex_indices\nend_header\n');
  assert.throws(() => TOOLS.parsePly(ply, 'liar.ply'));
  // One small mesh placed a million times over: refused from the count, never expanded.
  const cube = box(0, 0, 0, 0.01, 0.01, 0.01);
  const nodes = Array.from({ length: 60000 }, () => ({ mesh: 0 }));
  const crowd = TOOLS.inspectGlb(meshGlb(cube, nodes), 'crowd.glb', null, { limits: { maxFileBytes: 1e9, maxTriangles: 100000 } });
  assert.equal(crowd.rawPositions, null);
  // 3MF: 12 levels of components, each holding the one below ten times.
  let resources = `<object id="1">${meshXml(box(0, 0, 0, 1, 1, 1))}</object>`;
  for (let id = 2; id <= 13; id++) resources += `<object id="${id}"><components>${`<component objectid="${id - 1}"/>`.repeat(10)}</components></object>`;
  await assert.rejects(read([{ name: 'bomb.3mf', buffer: threeMf(modelXml(resources, '<item objectid="13"/>')) }]), /too many times|triangles/);
  assert.ok(process.memoryUsage().arrayBuffers - before < 200e6, 'none of these files gets the memory it asks for');
});

test('an archive is judged on the bytes it really holds', async () => {
  const many = makeZip(Array.from({ length: 2001 }, (_, i) => ({ name: `n${i}.txt`, data: '' })).concat([{ name: '3D/3dmodel.model', data: modelXml(`<object id="1">${meshXml(box(0, 0, 0, 1, 1, 1))}</object>`, '<item objectid="1"/>') }]));
  await assert.rejects(read([{ name: 'many.3mf', buffer: many }]), /more than 2,000 files/, 'a refused archive is not converted all the same');
  // 40 MB of zeros announced as 100 bytes.
  const bomb = makeZip([{ name: 'part.stl', data: Buffer.alloc(40e6), compress: true }]);
  bomb.writeUInt32LE(100, 22);
  bomb.writeUInt32LE(100, bomb.lastIndexOf(Buffer.from([0x50, 0x4b, 1, 2])) + 24);
  await assert.rejects(TOOLS.inspectAndPrepare({ files: [{ name: 'bomb.zip', buffer: bomb }] }), (err) => err.forVisitor && err.message.length > 20);
});

test('a dropped file never asks the network for anything', async () => {
  const before = globalThis.fetch;
  const asked = [];
  globalThis.fetch = async (url) => { asked.push(String(url)); throw new Error('no network'); };
  try {
    const cube = box(0, 0, 0, 0.01, 0.01, 0.01);
    const calling = meshGlb(cube, [{ mesh: 0 }], g => { g.images = [{ uri: 'https://tracker.example/pixel.png' }]; });
    await assert.rejects(read([{ name: 'part.glb', buffer: calling }]), /pixel\.png/);
    await assert.rejects(read([{ name: 'pack.zip', buffer: makeZip([{ name: 'part.glb', data: Buffer.from(calling) }]) }]), /pixel\.png/);
    // With the texture dropped next to it, it opens, and what reaches the engine names no file.
    const png = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0, 0, 0, 0]);
    const whole = meshGlb(cube, [{ mesh: 0 }], g => { g.images = [{ uri: 'textures/pixel.png' }]; });
    const { previewGlbBytes } = await read([{ name: 'part.glb', buffer: whole }, { name: 'pixel.png', buffer: png }]);
    assert.equal(TOOLS.isSelfContainedGlb(previewGlbBytes), true);
    assert.equal(TOOLS.isSelfContainedGlb(whole), false);
  } finally { globalThis.fetch = before; }
  assert.deepEqual(asked, []);
});

test('a ZIP holding a GLB or a 3MF opens as what is inside', async () => {
  const glb = Buffer.from(TOOLS.exportGlbBytes(TOOLS.parseStl(TOOLS.createSampleBracketStl(), 'b.stl'), { sourceUnit: 'mm', centerAndGround: true }));
  const zipped = await read([{ name: 'pack.zip', buffer: makeZip([{ name: 'a/bracket.glb', data: glb, compress: true }]) }]);
  assert.equal(zipped.modelState.format, 'GLB');
  assert.equal(TOOLS.describeModel(zipped.modelState), 'GLB · 40.0 × 30.0 × 20.0 mm · 20 triangles');
  const inside = threeMf(modelXml(`<object id="1">${meshXml(box(0, 0, 0, 10, 20, 30))}</object>`, '<item objectid="1"/>'));
  const nested = await read([{ name: 'pack.zip', buffer: makeZip([{ name: 'print.3mf', data: inside }]) }]);
  assert.equal(TOOLS.describeModel(nested.modelState), '3MF · 10.0 × 20.0 × 30.0 mm · 12 triangles');
  // Named .zip by its host, a 3MF is still a 3MF.
  const renamed = await read([{ name: 'download.zip', buffer: inside }]);
  assert.equal(renamed.modelState.formatId, '3mf');
});

// ─── The pages themselves ────────────────────────────────────────────────────

/**
 * Run a page's own scripts against a stub DOM built from its ids and data attributes:
 * view-tools.js, preceded on /view.html by the inline link viewer.
 */
function openToolPage(rel, options = {}) {
  const html = readSite(rel).replace(/<!--[\s\S]*?-->/g, '');
  const listeners = {}, blobs = new Map(), log = { events: [], fetches: [], downloads: [], loaded: [], links: [] };
  const on = target => (type, fn) => { (target[type] ||= []).push(fn); };
  const element = (attributes = '') => {
    const attrs = Object.fromEntries([...attributes.matchAll(/([\w-]+)(?:="([^"]*)")?/g)].map(m => [m[1], m[2] ?? '']));
    const handlers = {}, classes = new Set();
    const el = {
      hidden: 'hidden' in attrs, disabled: false, checked: 'checked' in attrs, value: attrs.value || '', textContent: '', href: '', className: attrs.class || '', innerHTML: '', dataset: {}, style: {}, children: [],
      classList: { add: c => classes.add(c), remove: c => classes.delete(c), contains: c => classes.has(c) },
      setAttribute(k, v) { attrs[k] = String(v); }, getAttribute: k => attrs[k] ?? null, removeAttribute(k) { delete attrs[k]; },
      addEventListener: on(handlers), querySelectorAll: () => [], contains: () => false, remove() {},
      appendChild(child) { el.children.push(child); }, append(...c) { el.children.push(...c); }, replaceChildren(...c) { el.children = c; },
      fire(type, extra) { for (const fn of handlers[type] || []) fn.call(el, { preventDefault() {}, target: el, ...extra }); },
      click() { if (el.download !== undefined) log.downloads.push({ name: el.download, blob: blobs.get(el.href) }); el.fire('click'); },
    };
    return el;
  };
  const ids = new Map([...html.matchAll(/<\w+\s([^>]*\bid="([^"]+)"[^>]*)>/g)].map(m => [m[2], element(m[1])]));
  const byData = new Map();
  for (const m of html.matchAll(/<\w+\s([^>]*\b(data-vt-[\w-]+)="([^"]*)"[^>]*)>/g)) {
    if (!byData.has(m[2])) byData.set(m[2], []);
    byData.get(m[2]).push(element(m[1]));
  }
  let title = 'The page title';
  const titles = [];
  const viewer = {
    async loadModel(url) { if (options.engine === 'refuses') throw new Error('unreadable'); log.loaded.push(blobs.get(url) || url); },
    _autoRotate: true, setAutoRotate(on) { viewer._autoRotate = on; }, whenReady: async () => {}, onFrame(cb) { cb(); cb(); return () => {}; }, requestRender() {}, setBackgroundColor() {}, setStudio() {},
  };
  const engine = { create: async (id, setup) => { if (options.engine === 'missing') throw new Error('no WebGL 2'); viewer._autoRotate = setup.autoRotate !== false; return viewer; } };
  const search = options.search || '';
  const scope = {
    URLSearchParams, Promise, Error, Uint8Array, Float32Array, DataView, TextDecoder, TextEncoder, setTimeout, clearTimeout,
    URL: Object.assign(function (u, b) { return new URL(u, b); }, { createObjectURL(blob) { const key = `blob:${blobs.size}`; blobs.set(key, blob); return key; }, revokeObjectURL() {} }),
    Blob: class { constructor(parts) { this.bytes = new Uint8Array(parts[0]); } },
    console: { warn() {}, error() {}, log() {} },
    navigator: { userAgent: options.userAgent || 'Desktop', platform: '', maxTouchPoints: 0 },
    location: { origin: 'https://sceneview.dev', hostname: 'sceneview.dev', pathname: '/' + rel, search, href: 'https://sceneview.dev/' + rel + search },
    matchMedia: () => ({ matches: !!options.reducedMotion }), getComputedStyle: () => ({ getPropertyValue: () => '#0b0f1a' }),
    MutationObserver: class { observe() {} disconnect() {} },
    Response,
    SVModelTools: TOOLS, SVSceneGate: { wait: async () => {} }, SceneView: engine,
    gtag: (...call) => log.events.push(call),
    fetch: async (url) => { log.fetches.push(url); return options.fetch(url); },
    scrollTo() {}, addEventListener: on(listeners),
    document: {
      readyState: 'loading', activeElement: null, head: element(), body: Object.assign(element(), { getAttribute: name => (name === 'data-tool-mode' && (/<body[^>]*\bdata-tool-mode="([^"]*)"/.exec(html) || [])[1]) || null }), documentElement: { getAttribute: () => 'dark' },
      getElementById: id => ids.get(id) || null, querySelector: () => null,
      querySelectorAll: selector => byData.get((/^\[(data-vt-[\w-]+)\]$/.exec(selector) || [])[1]) || [],
      createElement(tag) {
        const el = element();
        if (tag === 'canvas') Object.assign(el, { clientWidth: 350, clientHeight: 450 });
        if (tag === 'iframe') {
          el.contentDocument = { ...scope.document, body: element(), head: element() };
          el.contentWindow = { sceneview: { createViewerAutoRotate: async () => ({
            async addSplatNode(url) {
              const response = await el.contentWindow.fetch(url);
              log.scan = { url, bytes: await response.arrayBuffer() };
            },
            setBackgroundColor() {}, setZoomLimits() {},
            setCameraOrbit(theta, phi, distance) { log.distance = distance; },
            setCameraTarget(...center) { log.center = center; },
            dispose() { log.disposed = true; },
          }) } };
        }
        queueMicrotask(() => el.onload?.());
        return el;
      }, createTextNode: text => ({ textContent: text }),
      get title() { return title; }, set title(value) { title = value; titles.push(value); },
    },
  };
  scope.window = scope.globalThis = scope;
  vm.createContext(scope);
  if (rel === 'view.html') vm.runInContext(readSite(rel).match(/<!-- 3D viewer by link[\s\S]*?<script>([\s\S]*?)<\/script>/)[1], scope);
  vm.runInContext(readSite('assets/view-tools.js'), scope);
  for (const fn of listeners.DOMContentLoaded || []) fn();
  const el = id => ids.get(id);
  return {
    log, el, scope, titles, viewer, tools: scope.SVViewTools,
    press: (name, value) => byData.get(name).find(b => b.getAttribute(name) === value).click(),
    type: (id, value) => { el(id).value = value; el(id).fire('input'); },
    choose: (id, value) => { el(id).value = value; el(id).fire('change'); },
    async settle(until = () => false) { for (let i = 0; i < 200 && !until(); i++) await new Promise(r => setTimeout(r, 2)); },
  };
}

const bracket = () => TOOLS.createSampleBracketStl();
const file = (name, buffer) => ({ name, size: buffer.byteLength, arrayBuffer: async () => buffer });
const answer = buffer => ({ ok: true, status: 200, headers: { get: () => null }, arrayBuffer: async () => buffer });

test('a linked or dropped .splat goes to the scan renderer without mesh tools or a second download', async () => {
  const buffer = new ArrayBuffer(32);
  new Float32Array(buffer).set([1, 2, 3, 0.1, 0.1, 0.1]);
  new Uint8Array(buffer, 24).set([255, 0, 0, 255, 255, 128, 128, 128]);
  const url = 'https://example.com/my_scan.SPLAT?file=part.glb';
  for (const linked of [true, false]) {
    const page = openToolPage('view.html', linked ? { search: '?url=' + encodeURIComponent(url), fetch: () => answer(buffer) } : {});
    if (linked) await page.settle(() => !page.el('vp-actions').hidden);
    else await page.tools.openLocalFiles([file('My Scan.splat', buffer)]);
    assert.deepEqual(page.log.fetches, linked ? [url] : []);
    assert.deepEqual(page.log.scan, { url: 'scan.splat', bytes: buffer });
    assert.deepEqual(page.log.center, [1, 2, 3]);
    assert.ok(Number.isFinite(page.log.distance) && page.log.distance > 0);
    assert.equal(page.el('vp-name').textContent, 'My Scan');
    assert.equal(page.el('vt-size-pill').textContent, '32 B');
    assert.equal(page.el('vp-actions').hidden, !linked);
    for (const id of ['vp-error', 'vp-ar', 'vt-workbench', 'vt-stage-tools']) assert.ok(page.el(id).hidden, id);
    await page.tools.openLocalFiles([file('bad.splat', new ArrayBuffer(31))]);
    assert.ok(page.log.disposed);
    assert.equal(page.el('vp-error').hidden, false);
    assert.ok(page.el('vt-size-pill').hidden);
  }
});

test('the name of a file, dropped or linked, reaches neither the page title nor analytics', async () => {
  const secret = 'confidential-part';
  for (const rel of TOOL_PAGES) {
    const page = openToolPage(rel);
    await page.tools.openLocalFiles([file(`${secret}.stl`, bracket())]);
    assert.equal(page.el('vp-name').textContent, `${secret}.stl`, `${rel}: the name is on the page`);
    page.el('vt-export-glb').click();
    await page.tools.openLocalFiles([file(`${secret}.zip`, makeZip([{ name: `${secret}/arm.stl`, data: Buffer.from(bracket()) }]))]);
    await page.tools.openLocalFiles([file(`${secret}.stl`, bracket().slice(0, 500))]);
    assert.equal(page.el('vp-error').hidden, false);
    assert.deepEqual(page.titles, [], `${rel}: GA4 sends document.title with every event`);
    assert.ok(page.log.events.length >= 3);
    assert.doesNotMatch(JSON.stringify(page.log.events), new RegExp(`${secret}|arm|\\d{2}`), rel);
    assert.deepEqual(page.log.fetches, [], `${rel}: nothing is requested because of a dropped file`);
  }
  const linked = openToolPage('view.html', { search: `?url=https%3A%2F%2Fexample.com%2F${secret}.stl`, fetch: () => answer(bracket()) });
  await linked.settle(() => !linked.el('vp-actions').hidden);
  assert.equal(linked.el('vp-name').textContent, 'Confidential Part');
  assert.deepEqual(linked.titles, []);
  assert.doesNotMatch(JSON.stringify(linked.log.events), /confidential|example\.com/i);
});

test('the unit buttons change how lengths are written, the unit of the file changes the part', async () => {
  const page = openToolPage('stl-viewer/index.html');
  await page.tools.openSample('bracket-stl');
  const width = () => page.el('vt-dim-w').textContent;
  const exported = () => { page.el('vt-export-stl').click(); return TOOLS.computeMeasurements(TOOLS.parseStl(page.log.downloads.at(-1).blob.bytes, 'x.stl'), 'mm', 100).mm.w; };
  page.press('data-vt-unit', 'in');
  assert.equal(width(), '1.57 in');
  near(exported(), 40, 1e-3, 'STL exported while reading in inches');
  assert.match(page.el('vt-plate-verdict').textContent, /Size fits/);
  page.press('data-vt-source-unit', 'cm');
  assert.equal(width(), '15.7 in'.replace('15.7', TOOLS.formatLength(400 / 25.4, 'in')));
  near(exported(), 400, 1e-2, 'STL exported from a file drawn in centimeters');
  assert.equal(page.el('vt-plate-verdict').textContent, 'Too big');
  assert.equal(page.el('vt-source-row').hidden, false);
  // A 3MF says its unit: there is nothing to choose.
  await page.tools.openLocalFiles([file('box.3mf', threeMf(modelXml(`<object id="1">${meshXml(box(0, 0, 0, 10, 20, 30))}</object>`, '<item objectid="1"/>')))]);
  assert.equal(page.el('vt-source-row').hidden, true);
  assert.equal(width(), '10.0 mm');
});

test('the fit button and an impossible scale', async () => {
  const page = openToolPage('stl-viewer/index.html');
  await page.tools.openSample('bracket-stl');
  page.choose('vt-plate', 'bambu-a1-mini');
  page.type('vt-scale-pct', '500');
  assert.equal(page.el('vt-plate-verdict').textContent, 'Too big');
  assert.equal(page.el('vt-apply-fit').textContent, 'Scale export to 450%');
  page.el('vt-apply-fit').click();
  assert.equal(page.el('vt-dim-w').textContent, '180.0 mm');
  assert.equal(page.el('vt-plate-verdict').textContent, 'Size fits');
  for (const impossible of ['100000', '-5', '0', '']) {
    page.type('vt-scale-pct', impossible);
    assert.equal(page.el('vt-scale-error').hidden, false, `"${impossible}" is refused`);
    assert.equal(page.el('vt-export-stl').disabled, true);
    assert.equal(page.el('vt-plate-verdict').textContent, 'Not checked', 'no verdict for a scale that was refused');
    page.el('vt-export-stl').click();
    assert.equal(page.log.downloads.length, 0, 'nothing is exported at a scale the field does not show');
  }
  page.type('vt-scale-pct', '200');
  assert.equal(page.el('vt-scale-error').hidden, true);
  assert.equal(page.el('vt-export-stl').disabled, false);
});

test('an OBJ stands the way a slicer reads it, and turns over in one tap', async () => {
  // 200 x 150 x 240, tall along Z: `BambuStudio --info` answers size_z = 240 for this file.
  const obj = triangles => { let text = ''; for (let i = 0; i < triangles.length; i += 3) text += `v ${triangles[i]} ${triangles[i + 1]} ${triangles[i + 2]}\n`; for (let i = 1; i <= triangles.length / 3; i += 3) text += `f ${i} ${i + 1} ${i + 2}\n`; return Buffer.from(text); };
  const vase = obj(box(0, 0, 0, 200, 150, 240));
  const page = openToolPage('stl-viewer/index.html');
  page.el('vt-plate').value = 'prusa-mk4';
  await page.tools.openLocalFiles([file('vase.obj', vase)]);
  const sizes = () => ['vt-dim-w', 'vt-dim-d', 'vt-dim-h'].map(id => page.el(id).textContent);
  const exportedStl = () => { page.el('vt-export-stl').click(); return TOOLS.computeMeasurements(TOOLS.parseStl(page.log.downloads.at(-1).blob.bytes, 'x.stl'), 'mm', 100).mm; };
  const drawn = () => TOOLS.computeMeasurements(TOOLS.inspectGlb(page.log.loaded.at(-1).bytes, 'x.glb'), null, 100).mm;
  assert.deepEqual(sizes(), ['200.0 mm', '150.0 mm', '240.0 mm']);
  assert.equal(page.el('vt-plate-verdict').textContent, 'Too big', '240 mm does not stand in a printer that stops at 220');
  near(exportedStl().h, 240, 1e-3);
  near(drawn().h, 240, 1e-3, 'the preview stands like the numbers say');
  assert.equal(page.el('vt-up-row').hidden, false);
  assert.match(page.el('vt-unit-note').textContent, /Z up, as slicers do/);

  page.press('data-vt-up', 'y');
  await page.settle(() => page.log.loaded.length === 2);
  assert.deepEqual(sizes(), ['200.0 mm', '240.0 mm', '150.0 mm']);
  assert.match(page.el('vt-plate-verdict').textContent, /^Size fits/);
  near(exportedStl().h, 150, 1e-3, 'the STL is turned too');
  near(drawn().h, 150, 1e-3, 'and so is the preview');
  assert.match(page.el('vt-unit-note').textContent, /download the STL/i, 'the OBJ itself still lies down in a slicer');
  // The next file starts again from the rule.
  await page.tools.openLocalFiles([file('vase.obj', vase)]);
  assert.deepEqual(sizes(), ['200.0 mm', '150.0 mm', '240.0 mm']);

  // An OBJ exported by 3D AR Viewer says on its first line that it is in meters, and stands along Y.
  const ours = Buffer.concat([Buffer.from('# ARMV OBJ; metres\n'), obj(box(0, 0, 0, 0.2, 0.3, 0.1))]);
  await page.tools.openLocalFiles([file('model.zip', makeZip([{ name: 'my-model.obj', data: ours }]))]);
  assert.deepEqual(sizes(), ['200.0 mm', '100.0 mm', '300.0 mm']);
  assert.equal(page.el('vt-up-row').hidden, true);
  assert.equal(page.el('vt-source-row').hidden, true);
  // An STL has one convention only: nothing to choose.
  await page.tools.openSample('bracket-stl');
  assert.equal(page.el('vt-up-row').hidden, true);
});

test('what the browser put back in the fields after "Back" is what the numbers use', async () => {
  const page = openToolPage('stl-viewer/index.html');
  // Restored by the browser: the fields change, and no event is sent.
  page.el('vt-plate').value = 'bambu-a1-mini';
  page.el('vt-scale-pct').value = '50';
  await page.tools.openLocalFiles([file('cube.stl', TOOLS.exportBinaryStlBytes(TOOLS.parseStl(bracket(), 'b.stl'), { scaleFactor: 5 }))]);
  assert.equal(page.el('vt-dim-w').textContent, '200.0 mm');
  assert.equal(page.el('vt-scale-pct').value, '100', 'a new file starts at 100 %, and the field says so');
  assert.equal(page.el('vt-plate-verdict').textContent, 'Too big');
  assert.match(page.el('vt-plate-sub').textContent, /180 × 180 × 180/);
  page.el('vt-scale-pct').value = '50';
  page.el('vt-export-stl').click();
  near(TOOLS.computeMeasurements(TOOLS.parseStl(page.log.downloads[0].blob.bytes, 'x.stl'), 'mm', 100).mm.w, 100, 1e-3, 'the STL is written at the scale on screen');
  // Dropping a file while the scale field has the focus.
  page.type('vt-scale-pct', '25');
  page.scope.document.activeElement = page.el('vt-scale-pct');
  await page.tools.openSample('bracket-stl');
  assert.equal(page.el('vt-scale-pct').value, '100');
  assert.equal(page.el('vt-dim-w').textContent, '40.0 mm');
});

test('in an archive an STL comes before a 3MF, and the choice stays when a file cannot be read', async () => {
  const project = threeMf(modelXml('<object id="1"><components><component p:path="/3D/Objects/a.model" objectid="1"/></components></object>', '<item objectid="1"/>'));
  const pack = await read([{ name: 'pack.zip', buffer: makeZip([{ name: 'project.3mf', data: project }, { name: 'part.stl', data: Buffer.from(bracket()) }]) }]);
  assert.equal(pack.selectedEntry, 'part.stl');

  const zip = makeZip([{ name: 'cut.stl', data: Buffer.from(bracket().slice(0, 500)) }, { name: 'good.stl', data: Buffer.from(bracket()) }]);
  const linked = openToolPage('view.html', { search: '?url=https%3A%2F%2Fexample.com%2Fpack.zip', fetch: () => answer(zip) });
  const local = openToolPage('stl-viewer/index.html');
  await local.tools.openLocalFiles([file('pack.zip', zip)]);
  await linked.settle(() => !linked.el('vp-error').hidden);
  for (const page of [local, linked]) {
    assert.match(page.el('vp-error-text').textContent, /incomplete/);
    assert.equal(page.el('vp-error-url').textContent, 'cut.stl', 'which file of the archive');
    assert.equal(page.el('vt-archive-bar').hidden, false);
    assert.deepEqual(page.el('vt-archive-select').children.map(o => o.value), ['cut.stl', 'good.stl']);
    page.choose('vt-archive-select', 'good.stl');
    await page.settle(() => page.el('vt-dim-w').textContent === '40.0 mm');
    assert.equal(page.el('vt-dim-w').textContent, '40.0 mm');
    assert.equal(page.el('vp-error').hidden, true);
  }
});

test('a file that cannot be read says what to do, in words anyone knows', async () => {
  const whole = Buffer.from(bracket());
  const glb = Buffer.from(TOOLS.exportGlbBytes(TOOLS.parseStl(bracket(), 'b.stl'), { sourceUnit: 'mm' }));
  const page3 = Buffer.from('<!DOCTYPE html><html><head><title>Sign in</title></head><body>' + '<p>Please log in to download</p>'.repeat(400));
  const noise = Buffer.from(Array.from({ length: 30000 }, (_, i) => i < 4 ? [0xff, 0xd8, 0xff, 0xe0][i] : (i * 7919 + (i >> 3) * 104729) & 255));
  const ascii = 'solid a\n' + 'facet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 10 0 0\nvertex 0 10 0\nendloop\nendfacet\n'.repeat(4);
  const cases = [
    ['cut.stl', whole.subarray(0, 500), /download is incomplete/],
    ['cut-text.stl', Buffer.from(ascii.slice(0, -60)), /download is incomplete/],
    ['page.stl', page3, /web page, not a 3D file/],
    ['page.3mf', page3, /web page, not a 3D file/],
    ['photo.stl', noise, /not an STL file/],
    ['photo.obj', noise, /not an OBJ file/],
    ['photo.ply', noise, /not a PLY file/],
    ['photo.glb', noise, /not a GLB file/],
    ['notes.3mf', Buffer.from('not a zip'), /not a 3MF file/],
    ['short.stl', Buffer.from('oops'), /not an STL file/],
    ['cut.glb', glb.subarray(0, glb.length - 40), /download is incomplete/],
    ['cut.zip', makeZip([{ name: 'a.stl', data: whole }]).subarray(0, 600), /download is incomplete/],
  ];
  for (const [name, buffer, wanted] of cases) {
    const err = await read([{ name, buffer }]).then(() => null, e => e);
    assert.ok(err, `${name} is refused`);
    assert.match(err.message, wanted, name);
    assert.doesNotMatch(err.message, /byte|triangle|header|binary|chunk|JSON|EOCD|declare/i, name);
  }
  // Old Mac line ends are only line ends.
  const { modelState } = await read([{ name: 'mac.stl', buffer: Buffer.from((ascii + 'endsolid a\n').replace(/\n/g, '\r')) }]);
  assert.equal(modelState.analysis.triangles, 4);
});

test('a model the engine refuses is not blamed on the connection', async () => {
  const page = openToolPage('stl-viewer/index.html', { engine: 'refuses' });
  await page.tools.openSample('bracket-stl');
  const said = page.el('vp-error-title').textContent + ' ' + page.el('vp-error-text').textContent;
  assert.match(said, /may be damaged/);
  assert.doesNotMatch(said, /connection|WebGL/i);
  assert.equal(page.el('vt-dim-w').textContent, '40.0 mm', 'its numbers and downloads stay');
});

test('a part of a few millimeters asks about the unit before it says "fits"', async () => {
  const page = openToolPage('stl-viewer/index.html');
  const toy = TOOLS.exportBinaryStlBytes(TOOLS.parseStl(bracket(), 'b.stl'), { scaleFactor: 0.05 }); // 2 x 1.5 x 1
  await page.tools.openLocalFiles([file('toy.stl', toy)]);
  assert.equal(page.el('vt-plate-verdict').textContent, 'Check the unit');
  assert.match(page.el('vt-plate-sub').textContent, /2\.00 mm.*Unit of the file/);
  page.press('data-vt-source-unit', 'in');
  assert.equal(page.el('vt-plate-verdict').textContent, 'Size fits');
  // A normal part made tiny on purpose is not a unit mistake.
  await page.tools.openSample('bracket-stl');
  page.type('vt-scale-pct', '5');
  assert.equal(page.el('vt-plate-verdict').textContent, 'Size fits');
  // A GLB states its unit, so there is nothing to choose: the file itself is to be checked.
  await page.tools.openLocalFiles([file('toy.glb', TOOLS.exportGlbBytes(TOOLS.parseStl(toy, 't.stl'), { sourceUnit: 'mm' }))]);
  assert.equal(page.el('vt-plate-verdict').textContent, 'Check the size');
  assert.doesNotMatch(page.el('vt-plate-sub').textContent, /Unit of the file/);
});

test('the rotation button says what the model is doing', async () => {
  const still = openToolPage('stl-viewer/index.html', { reducedMotion: true });
  await still.tools.openSample('bracket-stl');
  assert.equal(still.el('vt-toggle-rotate').textContent, 'Start rotation');
  still.el('vt-toggle-rotate').click();
  await still.settle(() => still.viewer._autoRotate);
  assert.equal(still.el('vt-toggle-rotate').textContent, 'Pause rotation');
  // Dragging the model stops the turntable inside the engine.
  const page = openToolPage('stl-viewer/index.html');
  await page.tools.openSample('bracket-stl');
  assert.equal(page.el('vt-toggle-rotate').textContent, 'Pause rotation');
  page.viewer._autoRotate = false;
  page.el('vp-canvas').fire('pointerdown');
  await page.settle(() => page.el('vt-toggle-rotate').textContent !== 'Pause rotation');
  assert.equal(page.el('vt-toggle-rotate').textContent, 'Start rotation');
  page.el('vt-toggle-rotate').click();
  await page.settle(() => page.viewer._autoRotate);
  assert.equal(page.viewer._autoRotate, true, 'one tap starts it again');
});

test('the tool pages offer the parts of a project, and no phone greys a 3MF out of its file picker', () => {
  for (const rel of TOOL_PAGES) {
    const html = readSite(rel);
    assert.match(html, /id="vt-part-bar" hidden>[\s\S]{0,160}for="vt-part-select"[\s\S]{0,120}id="vt-part-select"/, rel);
    const lead = /<p class="vp-lead lead">([\s\S]*?)<\/p>/.exec(html)[1];
    assert.match(lead, rel === BUILDS_PAGE ? /true size.*3D AR Viewer/ : /Bambu Studio, OrcaSlicer (?:and|or) PrusaSlicer project/, rel);
    assert.doesNotMatch(html, /preview only|3D only/i, rel);
    // Android and iOS filter by type: a 3MF is known there by one of these, or by none at all.
    for (const type of ['.3mf', 'model/3mf', 'application/vnd.ms-package.3dmanufacturing-3dmodel+xml', 'application/octet-stream']) {
      assert.ok(/id="vt-file"[^>]*accept="([^"]*)"/.exec(html)[1].split(',').includes(type), `${rel}: ${type}`);
    }
  }
});

test('choosing a part of a project measures and saves that part, and says nothing of it to analytics', async () => {
  const page = openToolPage('3mf-viewer/index.html');
  await page.tools.openLocalFiles([file('planter.3mf', samplePlanter())]);
  const groups = page.el('vt-part-select').children;
  assert.equal(page.el('vt-part-bar').hidden, false);
  assert.deepEqual(groups.map(g => g.label), ['Plate 1: Planter', 'Plate 2: Hooks and label']);
  const saucer = groups[0].children.find(o => /saucer/.test(o.textContent));
  assert.equal(saucer.textContent, 'saucer_1 · 92.0 × 92.0 × 8.00 mm');
  page.choose('vt-part-select', saucer.value);
  await page.settle(() => page.log.loaded.length === 2);
  assert.equal(page.el('vt-dim-w').textContent, '92.0 mm');
  assert.equal(page.el('vt-part-select').value, saucer.value);
  assert.equal(page.el('vp-name').textContent, 'planter.3mf');
  page.el('vt-export-stl').click();
  page.el('vt-export-glb').click();
  // The same choice as buttons, with the size and the filaments. They stay when a part opens.
  const [plates, chips] = [page.el('vt-plate-tabs').children, page.el('vt-part-chips').children];
  const textOf = button => button.children.filter(c => c.textContent).map(c => c.textContent).join(' | ');
  const pressed = () => [...plates, ...chips].filter(b => b.getAttribute('aria-pressed') === 'true').map(textOf);
  assert.equal(page.el('vt-part-menu').hidden, true, 'one control, not two');
  assert.deepEqual(plates.map(textOf), ['Plate 1: Planter', 'Plate 2: Hooks and label']);
  assert.deepEqual(chips.filter(b => !b.hidden).map(textOf), ['Both parts', 'planter_1 | 82.0 × 82.0 × 64.0 mm', 'saucer_1 | 92.0 × 92.0 × 8.00 mm']);
  assert.deepEqual(plates[1].children[0].children.map(dot => dot.style.backgroundColor), ['#3E7C6B', '#2E4A7D']);
  assert.deepEqual(pressed(), ['Plate 1: Planter', 'saucer_1 | 92.0 × 92.0 × 8.00 mm']);
  plates[1].click();
  assert.equal(page.el('vp-viewer').hidden, false);
  assert.equal(page.el('vt-workbench').hidden, false, 'the project stays on screen while a part is read');
  await page.settle(() => page.log.loaded.length === 3);
  assert.deepEqual(pressed(), ['Plate 2: Hooks and label', 'All 3 parts']);
  assert.equal(page.el('vt-plate-tabs').children[1], plates[1]);
  chips.find(b => /label_1/.test(textOf(b))).click();
  await page.settle(() => page.log.loaded.length === 4);
  assert.equal(page.el('vt-dim-d').textContent, '16.0 mm');
  assert.deepEqual(page.log.downloads.map(d => d.name), ['saucer_1.stl', 'saucer_1.glb']);
  assert.deepEqual(page.log.events.map(e => e[1]), ['tool_file_opened', 'tool_part_chosen', 'tool_export_stl', 'tool_export_glb', 'tool_part_chosen', 'tool_part_chosen']);
  assert.doesNotMatch(JSON.stringify(page.log.events), /planter|saucer|plate|92/i);
  // The next file has no parts: the choice goes away.
  await page.tools.openSample('bracket-stl');
  assert.equal(page.el('vt-part-bar').hidden, true);
  // A part whose name is a path or holds signs a disk refuses is saved all the same.
  const named = threeMf(modelXml(`<object id="1">${meshXml(box(0, 0, 0, 1, 1, 1))}</object><object id="2">${meshXml(box(0, 0, 0, 2, 2, 2))}</object>`, '<item objectid="1"/><item objectid="2"/>'),
    [{ name: 'Metadata/model_settings.config', data: '<config><object id="1"><metadata key="name" value="a/b: &quot;c&quot; &amp; d.step"/></object></config>' }]);
  await page.tools.openLocalFiles([file('x.3mf', named)]);
  page.choose('vt-part-select', page.el('vt-part-select').children[1].value);
  await page.settle(() => page.el('vt-dim-w').textContent === '1.00 mm');
  page.el('vt-export-stl').click();
  assert.equal(page.log.downloads.at(-1).name, 'a b c & d.stl');
});

test('a project with many parts keeps a menu', async () => {
  const page = openToolPage('view.html');
  const objects = Array.from({ length: 14 }, (_, i) => `<object id="${i + 1}">${meshXml(box(0, 0, 0, i + 1, 1, 1))}</object>`).join('');
  await page.tools.openLocalFiles([file('many.3mf', threeMf(modelXml(objects, objects.match(/id="\d+"/g).map(id => `<item object${id}/>`).join(''))))]);
  assert.equal(page.el('vt-part-select').children.length, 15);
  assert.equal(page.el('vt-part-menu').hidden, false);
  assert.equal(page.el('vt-part-chips').children.length, 0);
});

test('the step to the phone names the file each version on sale opens, and one store', async () => {
  const android = 'Mozilla/5.0 (Linux; Android 16) Chrome/150', iphone = 'Mozilla/5.0 (iPhone; CPU iPhone OS 27_0 like Mac OS X) Version/27.0 Safari';
  const lead = async (userAgent, name, buffer) => {
    const page = openToolPage('3mf-viewer/index.html', { userAgent });
    await page.tools.openLocalFiles([file(name, buffer)]);
    assert.equal(page.el('vt-armv-play').hidden, userAgent === iphone, 'Google Play');
    assert.equal(page.el('vt-armv-ios').hidden, userAgent === android, 'App Store');
    return page.el('vt-armv-lead').textContent;
  };
  assert.match(await lead(android, 'p.3mf', samplePlanter()), /version 3\.6\.31 or later\) opens this same \.3mf file.* If your version does not open it, use the \.glb above\./);
  // The iPhone version on sale does not read slicer projects: a GLB from this page does the job.
  assert.match(await lead(iphone, 'p.3mf', samplePlanter()), /^Download the \.glb above and install 3D AR Viewer/);
  assert.match(await lead(iphone, 'p.stl', bracket()), /opens this same \.stl file/);
  assert.match(await lead(undefined, 'p.3mf', samplePlanter()), /Android opens this \.3mf as it is \(version 3\.6\.31 or later\)\. For an iPhone or an older version, send the \.glb/);
  // A sample is not on the phone yet.
  const page = openToolPage('3mf-viewer/index.html', { userAgent: android, fetch: () => answer(samplePlanter()) });
  await page.tools.openSample('project-3mf');
  assert.match(page.el('vt-armv-lead').textContent, /^Download the \.glb above/);
  assert.doesNotMatch(page.el('vt-armv-lead').textContent, /your version/);
  assert.match(page.el('vt-armv-play').href, /utm_campaign%3D3mf_viewer$/);
});

test('the Claude 3D Builds viewer opens the tray at its stated size and keeps the campaign through the phone handoff', async () => {
  const tray = fs.readFileSync(path.join(SITE, 'claude-3d-builds/desk-tray.3mf'));
  const page = openToolPage(BUILDS_PAGE, { userAgent: 'Android', fetch: () => answer(tray) });
  assert.equal(page.el('vt-start-ios').hidden, true);
  assert.equal(page.el('vt-start-play').hidden, false);
  page.press('data-vt-sample', 'desk-tray-3mf');
  await page.settle(() => page.log.loaded.length);
  assert.deepEqual(page.log.fetches, ['https://sceneview.dev/claude-3d-builds/desk-tray.3mf']);
  assert.deepEqual(['w', 'd', 'h'].map(axis => page.el('vt-dim-' + axis).textContent), ['120.0 mm', '60.0 mm', '24.0 mm']);
  assert.equal(page.el('vt-topo-pill').textContent, 'Closed mesh');
  assert.match(page.el('vt-armv-lead').textContent, /Download the \.glb/);

  await page.tools.openLocalFiles([file('local.3mf', tray)]);
  assert.match(page.el('vt-armv-lead').textContent, /opens this same \.3mf/);
  assert.equal(page.el('vt-armv-ios').hidden, true);
  assert.equal(new URL(page.el('vt-armv-play').href).searchParams.get('referrer'),
    'utm_source=sceneview&utm_medium=web_tools&utm_campaign=claude_3d_builds');
  assert.equal(page.el('vt-start-play').href, page.el('vt-armv-play').href);
  page.press('data-vt-armv-track', 'play_store');
  const [type, event, params] = page.log.events.at(-1);
  assert.deepEqual([type, event, { ...params }], ['event', 'armv_bridge_click', { target: 'play_store', page: 'claude-3d-builds' }]);
  const iphone = openToolPage(BUILDS_PAGE, { userAgent: 'iPhone' });
  assert.equal(iphone.el('vt-start-play').hidden, true);
  assert.equal(iphone.el('vt-start-ios').hidden, false);
  await iphone.tools.openLocalFiles([file('local.3mf', tray)]);
  assert.match(iphone.el('vt-armv-lead').textContent, /Download the \.glb.*Library/);
  assert.equal(iphone.el('vt-armv-play').hidden, true);
  assert.equal(iphone.el('vt-armv-ios').href, 'https://apps.apple.com/app/id6790808866');
});

test('the Android walkthrough links the original 3MF and ships the same Kotlin, model and SDK version', async () => {
  const page = readSite(BUILDS_PAGE);
  const section = page.match(/<section id="android"[^>]*>([\s\S]*?)<\/section>/)[1];
  assert.match(page, /href="#android"/);
  assert.match(section, /not a Claude export/);
  assert.match(section, /href="\/claude-3d-builds\/desk-tray\.3mf" download/);
  const project = section.match(/href="\/(claude-3d-builds\/print-in-ar\.zip)" download/)[1];
  const snippet = section.match(/<code>(import androidx[\s\S]*?)<\/code>/)[1];
  assert.match(snippet, /size = PlacementSize\.RealWorld/);
  assert.match(snippet, /allowsScaling = false/);
  assert.match(snippet, /estimatedFallbackMillis = null/);

  // build-site.sh creates the archive in the deployment tree only.
  if (SITE === path.join(ROOT, 'website-static')) return;
  const zip = fs.readFileSync(path.join(SITE, project));
  const entries = await TOOLS.extractZipEntries(zip, { inflateRaw: (b) => inflateRawSync(b) });
  const entry = name => Buffer.from(entries.get('PrintInAR/' + name));
  const version = JSON.parse(readSite('version.json')).version;
  assert.ok(section.includes('io.github.sceneview:arsceneview:' + version + '"'));
  assert.ok(entry('gradle.properties').toString().split('\n').includes('sv=' + version));
  assert.equal(entry('app/src/main/java/io/github/sceneview/sample/print/PrintInRoom.kt').toString()
    .replace(/^package .*/, '').trim(), snippet);
  assert.deepEqual(entry('app/src/main/assets/desk-tray.3mf'), fs.readFileSync(path.join(SITE, 'claude-3d-builds/desk-tray.3mf')));
  assert.deepEqual(entry('gradle/wrapper/gradle-wrapper.jar'), fs.readFileSync(path.join(ROOT, 'gradle/wrapper/gradle-wrapper.jar')));
});

test('the Android QR code always points to the walkthrough, even with a model URL in the address bar', async () => {
  const html = readSite(BUILDS_PAGE);
  const script = html.match(/<script type="module">([\s\S]*?)<\/script>/)[1]
    .replace(/await import\('\/js\/qrcode-min\.js[^']*'\)/, 'qr');
  const canonical = html.match(/<link rel="canonical" href="([^"]+)"/)[1];
  const elements = { 'android-qr': { hidden: true }, 'android-qr-label': { hidden: true } };
  const targets = [];
  await vm.runInNewContext(`(async () => { ${script} })()`, {
    matchMedia: () => ({ matches: true }),
    document: { getElementById: id => elements[id], querySelector: () => ({ href: canonical }) },
    location: { href: canonical + '?url=https://example.com/private.3mf' },
    qr: { renderQrSvg: url => targets.push(url) },
  });
  assert.deepEqual(targets, ['https://sceneview.dev/claude-3d-builds/#android']);
  assert.equal(elements['android-qr'].hidden, false);
});

test('the phone needs a new download when the size of the original STL changed', async () => {
  const page = openToolPage(BUILDS_PAGE, { userAgent: 'iPhone' });
  await page.tools.openLocalFiles([file('part.stl', bracket())]);
  const lead = () => page.el('vt-armv-lead').textContent;
  page.press('data-vt-unit', 'in');
  assert.match(lead(), /opens this same \.stl/);
  page.press('data-vt-source-unit', 'in');
  assert.match(lead(), /Download the \.glb/);
  page.press('data-vt-source-unit', 'mm');
  page.type('vt-scale-pct', '80');
  assert.match(lead(), /Download the \.glb/);
  page.type('vt-scale-pct', '100');
  assert.match(lead(), /opens this same \.stl/);
});

test('a model this page cannot vouch for shows no number, no verdict and no download', async () => {
  const page = openToolPage('convert/index.html');
  await page.tools.openSample('bracket-stl');
  const cube = meshXml(box(0, 0, 0, 10, 10, 10));
  const project = threeMf(modelXml('<object id="1"><components><component p:path="/3D/Objects/a.model" objectid="1"/></components></object>', '<item objectid="1"/>'),
    [{ name: '3D/Objects/a.model', data: modelXml(`<object id="1">${cube}</object>`, '', 'inch') }]);
  await page.tools.openLocalFiles([file('project.3mf', project)]);
  assert.equal(page.log.loaded.length, 2, 'the preview is there');
  for (const id of ['vt-dim-w', 'vt-dim-d', 'vt-dim-h', 'vt-volume', 'vt-area']) assert.equal(page.el(id).textContent, '—', id);
  assert.equal(page.el('vt-plate-verdict').textContent, 'Not checked');
  assert.equal(page.el('vt-export-glb').disabled, true);
  assert.equal(page.el('vt-export-stl').disabled, true);
  assert.match(page.el('vt-topo-note').textContent, /one unit.*export the part as STL/);
});

test('the file opened last is the one shown, whatever finishes late', async () => {
  const later = () => { let resolve; const promise = new Promise(r => { resolve = r; }); return { promise, resolve }; };
  const slow = later();
  const page = openToolPage('stl-viewer/index.html');
  const first = page.tools.openLocalFiles([{ name: 'A.stl', arrayBuffer: () => slow.promise }]);
  await page.tools.openLocalFiles([file('B.stl', bracket())]);
  slow.resolve(TOOLS.exportBinaryStlBytes(TOOLS.parseStl(bracket(), 'a.stl'), { scaleFactor: 3 }));
  await first;
  assert.equal(page.el('vp-name').textContent, 'B.stl');
  assert.equal(page.el('vt-dim-w').textContent, '40.0 mm');
  assert.equal(page.log.loaded.length, 1);

  // A link still downloading when a file is dropped: it succeeds, or fails, for nobody.
  for (const outcome of [answer(Buffer.from('v 0 0 0\nv 900 0 0\nv 0 900 0\nf 1 2 3\n')), { ok: false, status: 404 }]) {
    const download = later();
    const view = openToolPage('view.html', { search: '?url=https%3A%2F%2Fexample.com%2Fslow.obj', fetch: () => download.promise });
    await view.settle(() => view.log.fetches.length > 0);
    await view.tools.openLocalFiles([file('B.stl', bracket())]);
    download.resolve(outcome);
    await view.settle();
    assert.equal(view.el('vp-name').textContent, 'B.stl');
    assert.equal(view.el('vt-dim-w').textContent, '40.0 mm');
    assert.equal(view.el('vt-armv-open-url').hidden, true, 'the app is not handed the link of another model');
    assert.equal(view.el('vp-actions').hidden, true);
    assert.equal(view.el('vp-error').hidden, true);
  }
});

test('a linked glTF or ZIP gets the inspector and the downloads too', async () => {
  const bin = Buffer.from(new Float32Array(box(0, 0, 0, 0.04, 0.02, 0.03)).buffer);
  const gltf = Buffer.from(JSON.stringify({
    asset: { version: '2.0' }, scene: 0, scenes: [{ nodes: [0] }], nodes: [{ mesh: 0 }], meshes: [{ primitives: [{ attributes: { POSITION: 0 } }] }],
    accessors: [{ bufferView: 0, componentType: 5126, count: 36, type: 'VEC3', min: [0, 0, 0], max: [0.04, 0.02, 0.03] }],
    bufferViews: [{ buffer: 0, byteLength: bin.length }], buffers: [{ byteLength: bin.length, uri: 'part.bin' }],
  }));
  const before = globalThis.fetch, companions = [];
  globalThis.fetch = async (url, init) => { companions.push([url, init.credentials]); return answer(bin); };
  try {
    const page = openToolPage('view.html', { search: '?url=https%3A%2F%2Fexample.com%2Fa%2Fpart.gltf', fetch: () => answer(gltf) });
    await page.settle(() => !page.el('vp-actions').hidden);
    assert.equal(page.el('vt-dim-w').textContent, '40.0 mm');
    assert.equal(page.el('vt-export-stl').disabled, false);
    assert.deepEqual(companions, [['https://example.com/a/part.bin', 'omit']], 'resolved next to the .gltf, without cookies');
  } finally { globalThis.fetch = before; }
  const zip = makeZip([{ name: 'a.stl', data: Buffer.from(bracket()) }, { name: 'b.stl', data: Buffer.from(TOOLS.exportBinaryStlBytes(TOOLS.parseStl(bracket(), 'b.stl'), { scaleFactor: 2 })) }]);
  const page = openToolPage('view.html', { search: '?url=https%3A%2F%2Fexample.com%2Fpack.zip', fetch: () => answer(zip) });
  await page.settle(() => !page.el('vp-actions').hidden);
  assert.equal(page.el('vt-archive-bar').hidden, false);
  assert.equal(page.el('vt-dim-w').textContent, '40.0 mm');
  page.choose('vt-archive-select', 'b.stl');
  await page.settle(() => page.el('vt-dim-w').textContent === '80.0 mm');
  assert.equal(page.el('vt-dim-w').textContent, '80.0 mm');
  assert.equal(page.log.fetches.length, 1, 'the archive is not downloaded again');
});

test('only a GLB or STL link is handed to the app', async () => {
  const obj = Buffer.from('v 0 0 0\nv 10 0 0\nv 0 10 0\nf 1 2 3\n');
  const glb = Buffer.from(TOOLS.exportGlbBytes(TOOLS.parseStl(bracket(), 'b.stl'), { sourceUnit: 'mm' }));
  for (const [name, buffer, direct] of [['part.stl', bracket(), true], ['part.glb', glb, true], ['part.obj', obj, false]]) {
    const page = openToolPage('view.html', { search: `?url=https%3A%2F%2Fexample.com%2F${name}`, userAgent: 'Mozilla/5.0 (Linux; Android 16)', fetch: () => answer(buffer) });
    await page.settle(() => !page.el('vp-actions').hidden);
    await page.settle(() => page.el('vt-workbench').hidden === false);
    assert.equal(page.el('vt-armv-open-url').hidden, !direct, name);
    assert.equal(page.el('vp-armv').hidden, !direct, name);
    if (!direct) assert.match(page.el('vt-armv-lead').textContent, /^Download the \.glb above/);
    if (name === 'part.stl') {
      assert.match(page.el('vt-armv-open-url').href, /&unit=mm#/);
      page.press('data-vt-unit', 'in');
      assert.match(page.el('vt-armv-open-url').href, /&unit=mm#/, 'reading in inches does not resize the part in the app');
      page.press('data-vt-source-unit', 'in');
      assert.match(page.el('vt-armv-open-url').href, /&unit=in#/);
    }
  }
});

test('without a 3D engine the numbers and the downloads still work, and the next file tries again', async () => {
  const options = { engine: 'missing' };
  const page = openToolPage('stl-viewer/index.html', options);
  await page.tools.openSample('bracket-stl');
  assert.equal(page.el('vp-error').hidden, false);
  assert.match(page.el('vp-error-title').textContent, /preview could not start/);
  assert.equal(page.el('vt-workbench').hidden, false);
  assert.equal(page.el('vt-dim-w').textContent, '40.0 mm');
  page.el('vt-export-glb').click();
  assert.equal(page.log.downloads[0].name, 'calibration-bracket-40mm.glb');
  options.engine = '';
  await page.tools.openSample('bracket-stl');
  assert.equal(page.el('vp-error').hidden, true, 'a failed start is not remembered');
  assert.equal(page.log.loaded.length, 1);
});

test('/open/ reads with the shared reader and drops the numbers of the file before', async () => {
  const script = readSite('open/index.html').match(/<script type="module">([\s\S]*?)<\/script>/)[1].replace("import('../js/qrcode-min.js')", 'Promise.resolve({})');
  const page = openToolPage('open/index.html', { search: '?url=https%3A%2F%2Fexample.com%2Fpart.stl', fetch: () => answer(bracket()) });
  const drops = [];
  const { scope } = page;
  scope.addEventListener = (type, fn) => { if (type === 'drop') drops.push(fn); };
  scope.document.getElementById('viewer-status').querySelector = () => ({ hidden: false });
  vm.runInContext(`(async () => {\n${script}\n})()`, scope);
  const metrics = page.el('viewer-metrics'), status = page.el('viewer-status-text');
  const drop = async (...files) => { drops[0]({ preventDefault() {}, dataTransfer: { files } }); await page.settle(() => page.el('viewer-status').hidden || status.className === 'err'); await page.settle(() => !metrics.hidden || status.className === 'err'); };
  await page.settle(() => !metrics.hidden);
  assert.match(metrics.textContent, /^STL \(Binary\) · 40\.0 × 30\.0 × 20\.0 mm if the file is in millimeters · 20 triangles/);
  await drop(file('broken.stl', bracket().slice(0, 500)));
  assert.equal(metrics.hidden, true, 'the numbers of the file before are gone');
  assert.match(status.textContent, /download is incomplete/i, 'and the reason is about the file, not its host');
  const glb = Buffer.from(TOOLS.exportGlbBytes(TOOLS.parseStl(bracket(), 'b.stl'), { sourceUnit: 'mm' }));
  await drop(file('pack.zip', makeZip([{ name: 'bracket.glb', data: glb }])));
  assert.match(metrics.textContent, /^GLB · 40\.0 × 30\.0 × 20\.0 mm/);
  assert.doesNotMatch(page.el('viewer-source').textContent, /3MF/);
  // Every dropped file counts: the materials of an OBJ come with it.
  await drop(file('red.mtl', Buffer.from('newmtl Red\nKd 1 0 0\n')), file('part.obj', Buffer.from('mtllib red.mtl\nusemtl Red\nv 0 0 0\nv 10 0 0\nv 0 10 0\nf 1 2 3\n')));
  assert.match(metrics.textContent, /^OBJ/);
  assert.deepEqual(TOOLS.inspectGlb(page.log.loaded.at(-1).bytes, 'x.glb').materialsCount, 1);
  assert.equal(page.log.fetches.length, 1);
});

test('large files are read in a Worker that a newer file stops', async () => {
  // The page side of openModel() talks to the module's own Worker side over a real message channel.
  const { MessageChannel } = require('node:worker_threads');
  const code = readSite('assets/model-tools.js');
  const started = [];
  const load = (extra) => { const scope = vm.createContext({ Promise, Error, TextDecoder, TextEncoder, Uint8Array, Uint16Array, Uint32Array, Int8Array, Int16Array, Int32Array, Float32Array, Float64Array, DataView, ArrayBuffer, Map, Set, URL, setTimeout, clearTimeout, console, DecompressionStream, Blob, Response, navigator: { userAgent: 'x' }, ...extra }); scope.self = scope.globalThis = scope; vm.runInContext(code, scope); return scope; };
  class Worker {
    constructor(url) {
      const { port1, port2 } = new MessageChannel();
      const worker = this;
      started.push({ url, worker, stopped: false });
      const entry = started.at(-1);
      port1.on('message', data => { if (!entry.stopped) worker.onmessage({ data }); });
      worker.postMessage = data => port1.postMessage(data);
      worker.terminate = () => { entry.stopped = true; port1.close(); };
      const scope = load({ WorkerGlobalScope: { [Symbol.hasInstance]: () => true }, postMessage: (data, transfer) => port2.postMessage(data, transfer) });
      port2.on('message', data => scope.onmessage({ data }));
    }
  }
  const tools = load({ Worker }).SVModelTools;
  const first = tools.openModel({ files: [{ name: 'a.stl', buffer: bracket() }] }).promise.then(() => 'opened', err => err);
  const second = await tools.openModel({ files: [{ name: 'b.stl', buffer: bracket() }] }).promise;
  assert.equal((await first).cancelled, true);
  assert.equal(second.modelState.analysis.triangles, 20);
  assert.ok(second.previewGlbBytes.length > 0);
  assert.equal(started.length, 2);
  assert.match(started[0].url, /^\/assets\/model-tools\.js/);
  assert.ok(started.every(s => s.stopped), 'no Worker is left running');
  const broken = await tools.openModel({ files: [{ name: 'c.stl', buffer: bracket().slice(0, 500) }] }).promise.catch(err => err);
  assert.equal(broken.forVisitor, true);
  assert.match(broken.message, /incomplete/);
  // What the archive holds comes back with the error, so the page can offer its other files.
  const pack = await tools.openModel({ files: [{ name: 'pack.zip', buffer: makeZip([{ name: 'cut.stl', data: Buffer.from(bracket().slice(0, 500)) }, { name: 'good.stl', data: Buffer.from(bracket()) }]) }] }).promise.catch(err => err);
  assert.match(pack.message, /incomplete/);
  assert.deepEqual([...pack.archiveModels], ['cut.stl', 'good.stl']);
  assert.equal(pack.selectedEntry, 'cut.stl');
});

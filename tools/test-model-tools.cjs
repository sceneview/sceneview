// Run from repository root: SITE_ROOT=website-static node --test tools/test-model-tools.cjs
// Exercises SVModelTools parsing, watertightness/volume analysis, ZIP/glTF packing,
// GLB <-> STL conversion roundtrips, printer bed checks, and HTML page contracts.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { test } = require('node:test');
const { deflateRawSync, inflateRawSync } = require('node:zlib');

const TOOLS = require('../website-static/assets/model-tools.js');

const ROOT = path.resolve(__dirname, '..');
const SITE = path.resolve(ROOT, process.env.SITE_ROOT || 'website-static');
const readSite = (rel) => fs.readFileSync(path.join(SITE, rel), 'utf8');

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
  // Display-unit switch on a fixed-unit GLB/3MF converts readout cleanly without breaking source m scale
  const mAsMm = TOOLS.computeMeasurements(glbState, 'mm', 100);
  assert.equal(mAsMm.unit, 'mm');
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

test('tool pages maintain privacy copy, canonical tags, and discovery links', () => {
  for (const rel of ['view.html', 'stl-viewer/index.html', 'convert/index.html']) {
    const html = readSite(rel);
    assert.ok(html.includes('model-tools.js'), `${rel}: loads model-tools.js`);
    assert.ok(html.includes('view-tools.js'), `${rel}: loads view-tools.js`);
    assert.ok(html.includes('com.gorisse.thomas.arcamera'), `${rel}: Play Store ARMV bridge`);
    assert.ok(html.includes('https://apps.apple.com/app/id6790808866'), `${rel}: App Store ARMV bridge`);
    assert.match(html, /zero upload|never uploaded|nothing is uploaded/i, `${rel}: explicit zero-upload guarantee`);
  }
  const openHtml = readSite('open/index.html');
  assert.ok(openHtml.includes('model-tools.js'), 'open/index.html loads model-tools.js');
  const demosHtml = readSite('demos/index.html');
  assert.ok(demosHtml.includes('/stl-viewer/'), 'demos/index.html links /stl-viewer/');
  assert.ok(demosHtml.includes('/convert/'), 'demos/index.html links /convert/');
  assert.ok(demosHtml.includes('/16kb/'), 'demos/index.html links /16kb/');
  const prodHtml = readSite('production.html');
  assert.ok(prodHtml.includes('/16kb/'), 'production.html links /16kb/');

  // Privacy guard in analytics instrumentation: tool events must not include url or fileName values
  const uiJs = readSite('assets/view-tools.js');
  assert.doesNotMatch(uiJs, /trackToolEvent\([^)]*(?:fileName|remoteUrl|currentState\.name)/);
});

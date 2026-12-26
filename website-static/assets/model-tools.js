/**
 * SceneView client-side 3D inspector, print readiness checker, and converter.
 * Pure JavaScript, zero external dependencies, runs 100% locally in the browser
 * (and in Node for unit tests). Visitor files never leave the device.
 *
 * The same file is its own Worker: openModel() starts it as one, so a large or hostile
 * file is read off the page's thread and opening another file stops the work at once.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.SVModelTools = api;
    if (typeof WorkerGlobalScope !== 'undefined' && root instanceof WorkerGlobalScope) api.serveAsWorker(root);
  }
})(typeof globalThis !== 'undefined' ? globalThis : this, function () {
  'use strict';

  // Rewritten to ?v=<commit> by tools/prepare-site.py, like every quoted local URL.
  const SELF_URL = '/assets/model-tools.js';

  const UNIT_TO_MM = {
    mm: 1,
    cm: 10,
    m: 1000,
    in: 25.4,
    ft: 304.8,
    um: 0.001,
  };

  const UNIT_LABELS = {
    mm: 'mm',
    cm: 'cm',
    m: 'm',
    in: 'in',
  };

  /*
   * Build volumes in millimeters, read on 25 December 2026 from the profiles each maker ships
   * with its own slicer (`printable_area` and `printable_height`, or `bed_shape` and
   * `max_print_height`), 0.4 mm nozzle:
   *
   * - Bambu Lab: github.com/bambulab/BambuStudio, commit 9d78c04efd9d, resources/profiles/BBL/machine.
   *   P1P, P1S, X1 and X1 Carbon inherit a 250 mm height from fdm_machine_common, and an 18 x 28 mm
   *   `bed_exclude_area` in the front left corner; A1 mini, A1, P2S and H2S declare none.
   * - Prusa: github.com/prusa3d/PrusaSlicer-settings-prusa-fff, commit c2fb1ad2f3af, PrusaResearch/2.5.20.ini.
   * - Creality: github.com/CrealityOfficial/CrealityPrint, commit 0ca06cbc37a2, resources/profiles/Creality/machine.
   *
   * `reserved` is that corner. The check is about overall size only: skirts, brims, supports and
   * clips are the slicer's business. The pages' <select> options repeat these numbers, and
   * tools/test-model-tools.cjs compares them.
   */
  const PRINTER_PRESETS = [
    { id: 'bambu-a1-mini', name: 'Bambu Lab A1 mini', x: 180, y: 180, z: 180 },
    { id: 'bambu-a1', name: 'Bambu Lab A1 / P2S', x: 256, y: 256, z: 256 },
    { id: 'bambu-p1s', name: 'Bambu Lab P1S / P1P / X1C', x: 256, y: 256, z: 250, reserved: { x: 18, y: 28 } },
    { id: 'bambu-h2s', name: 'Bambu Lab H2S', x: 340, y: 320, z: 340 },
    { id: 'ender-3', name: 'Creality Ender-3 V3 / V3 SE', x: 220, y: 220, z: 250 },
    { id: 'ender-3-v3-ke', name: 'Creality Ender-3 V3 KE', x: 220, y: 220, z: 240 },
    { id: 'creality-k1', name: 'Creality K1 / K1C', x: 220, y: 220, z: 250 },
    { id: 'creality-k2', name: 'Creality K2', x: 260, y: 260, z: 260 },
    { id: 'prusa-mini', name: 'Prusa MINI+', x: 180, y: 180, z: 180 },
    { id: 'prusa-mk4', name: 'Prusa MK4 / MK4S', x: 250, y: 210, z: 220 },
    { id: 'prusa-core-one', name: 'Prusa CORE One', x: 250, y: 220, z: 270 },
    { id: 'prusa-xl', name: 'Prusa XL', x: 360, y: 360, z: 360 },
    { id: 'large-300', name: 'Any 300 mm printer', x: 300, y: 300, z: 300 },
  ];
  // A length read from 32-bit floats and scaled from meters is off by a few nanometers: a 180 mm
  // part must fit a 180 mm bed. A hundredth of a millimeter is far below what a printer resolves.
  const FIT_TOLERANCE_MM = 0.01;
  /** A whole part this small is more often inches or meters read as millimeters than a real print. */
  const TINY_PART_MM = 3;

  const MAX_TOPOLOGY_TRIS = 2000000;
  const MAX_ZIP_ENTRIES = 2000;
  const MAX_ZIP_BYTES = 250 * 1024 * 1024;
  const MAX_COMPONENT_DEPTH = 32;
  const MAX_PART_INSTANCES = 100000;
  const MAX_FACE_CORNERS = 4096;
  const WORKER_TIMEOUT_MS = 120000;
  const MODEL_EXTENSIONS = new Set(['glb', 'gltf', '3mf', 'stl', 'obj', 'ply']);

  // What one open may use, checked before memory is allocated. A phone gets a third.
  const LIMITS = { maxFileBytes: 300 * 1024 * 1024, maxTriangles: 3000000 };
  const COMPACT_LIMITS = { maxFileBytes: 120 * 1024 * 1024, maxTriangles: 1000000 };

  /** An error whose message was written for the visitor; anything else is reported in general terms. */
  function toolError(message) {
    const err = new Error(message);
    err.forVisitor = true;
    return err;
  }

  // What a visitor can do about a file that does not open, without a word about its bytes.
  const INCOMPLETE = 'The download is incomplete. Download the file again.';
  const DAMAGED = 'This file is damaged. Download it again, or export it again.';
  const NO_SHAPE = 'This file holds no 3D shape.';
  const KIND = { stl: 'an STL', obj: 'an OBJ', ply: 'a PLY', glb: 'a GLB', gltf: 'a glTF', '3mf': 'a 3MF', zip: 'a ZIP' };
  const notA = kind => 'This is not ' + KIND[kind] + ' file, even if its name says so. Download it again, or export it again.';

  function limitsOf(options) {
    return (options && options.limits) || LIMITS;
  }

  function count(n) {
    return Number(n).toLocaleString('en-US');
  }

  function checkTriangleBudget(triangles, limits) {
    if (triangles > limits.maxTriangles) {
      throw toolError(
        'This model has ' + count(triangles) + ' triangles. This page stops at ' + count(limits.maxTriangles) +
        (limits.maxTriangles < LIMITS.maxTriangles ? ' on a phone: open it on a computer, or simplify the mesh first.' : ': simplify the mesh first.')
      );
    }
  }

  function checkFileSize(bytes, limits) {
    if (bytes > limits.maxFileBytes) {
      throw toolError(
        'This file is ' + Math.round(bytes / 1048576) + ' MB. This page stops at ' + Math.round(limits.maxFileBytes / 1048576) + ' MB' +
        (limits.maxFileBytes < LIMITS.maxFileBytes ? ' on a phone: open it on a computer.' : '.')
      );
    }
  }

  /** A growing Float32Array: millions of coordinates without a boxed number each. */
  class FloatList {
    constructor(capacity) {
      this.data = new Float32Array(capacity || 4096);
      this.length = 0;
    }
    room(extra) {
      if (this.length + extra <= this.data.length) return;
      const grown = new Float32Array(Math.max(this.data.length * 2, this.length + extra));
      grown.set(this.data.subarray(0, this.length));
      this.data = grown;
    }
    push3(x, y, z) {
      this.room(3);
      this.data[this.length++] = x;
      this.data[this.length++] = y;
      this.data[this.length++] = z;
    }
    view() {
      return this.data.subarray(0, this.length);
    }
  }

  /** Each line of `text`, trimmed, without splitting the whole text into an array first. */
  function eachLine(text, onLine) {
    if (text.includes('\r') && !text.includes('\n')) text = text.replaceAll('\r', '\n'); // old Mac line ends
    let at = 0;
    while (at <= text.length) {
      let end = text.indexOf('\n', at);
      if (end < 0) end = text.length;
      const line = text.slice(at, end).trim();
      at = end + 1;
      if (line && onLine(line) === false) return;
    }
  }

  function toArrayBuffer(input) {
    if (input instanceof ArrayBuffer) return input;
    if (ArrayBuffer.isView(input)) {
      if (input.byteOffset === 0 && input.byteLength === input.buffer.byteLength) return input.buffer;
      return input.buffer.slice(input.byteOffset, input.byteOffset + input.byteLength);
    }
    throw toolError('Expected binary buffer.');
  }

  function extOf(name) {
    const clean = String(name || '').split(/[?#]/)[0].toLowerCase();
    const dot = clean.lastIndexOf('.');
    const slash = Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\'));
    return dot > slash ? clean.slice(dot + 1) : '';
  }

  function baseNameOf(name) {
    const clean = String(name || 'model').split(/[?#]/)[0];
    const tail = clean.slice(Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\')) + 1);
    return tail.replace(/\.[^.]+$/, '') || 'model';
  }

  function decodeText(bytes, maxLen) {
    const slice = maxLen && bytes.length > maxLen ? bytes.subarray(0, maxLen) : bytes;
    return new TextDecoder('utf-8', { fatal: false }).decode(slice);
  }

  function isBinaryStl(buffer) {
    if (buffer.byteLength < 84) return false;
    const count = new DataView(buffer).getUint32(80, true);
    return 84 + count * 50 === buffer.byteLength;
  }

  function sniffFormat(buffer, fileName) {
    const buf = toArrayBuffer(buffer);
    const bytes = new Uint8Array(buf);
    const ext = extOf(fileName);
    if (bytes.length >= 4) {
      // glTF binary ('glTF')
      if (bytes[0] === 0x67 && bytes[1] === 0x6c && bytes[2] === 0x54 && bytes[3] === 0x46) {
        return 'glb';
      }
      // ZIP local file header ('PK\x03\x04') or empty archive ('PK\x05\x06')
      if (bytes[0] === 0x50 && bytes[1] === 0x4b && ((bytes[2] === 0x03 && bytes[3] === 0x04) || (bytes[2] === 0x05 && bytes[3] === 0x06))) {
        return ext === '3mf' ? '3mf' : 'zip';
      }
      // PLY header ('ply\n' or 'ply\r')
      if (bytes[0] === 0x70 && bytes[1] === 0x6c && bytes[2] === 0x79 && (bytes[3] === 0x0a || bytes[3] === 0x0d)) {
        return 'ply';
      }
    }
    if (isBinaryStl(buf)) return 'stl';

    // Text sniffing on first 4 KB
    const head = decodeText(bytes, 4096).replace(/^\uFEFF/, '');
    const trimmed = head.trimStart();
    if (trimmed.startsWith('{') && /"asset"\s*:/.test(head)) return 'gltf';
    if (/^\s*solid\b/i.test(head) && (/\bfacet\s+normal\b/i.test(head) || /\bvertex\s+/i.test(head) || ext === 'stl')) {
      return 'stl';
    }
    if (/\bfacet\s+normal\b/i.test(head) && /\bouter\s+loop\b/i.test(head)) return 'stl';
    if (ext === 'obj' || (/^(?:#.*|\s)*\b(?:v|vn|vt|mtllib|o|g)\s+/m.test(head) && /\bf\s+\d+/m.test(head))) {
      return 'obj';
    }
    if (MODEL_EXTENSIONS.has(ext) || ext === 'zip') return ext;
    return '';
  }

  // ─── Triangle analysis: size, surface, volume, open edges ───────────────────

  function mixHash(h, k) {
    k = Math.imul(k, 0xcc9e2d51);
    k = (k << 15) | (k >>> 17);
    h ^= Math.imul(k, 0x1b873593);
    h = (h << 13) | (h >>> 19);
    return (Math.imul(h, 5) + 0xe6546b64) | 0;
  }

  function finishHash(h) {
    h ^= h >>> 16;
    h = Math.imul(h, 0x85ebca6b);
    h ^= h >>> 13;
    h = Math.imul(h, 0xc2b2ae35);
    return (h ^ (h >>> 16)) >>> 0;
  }

  function nextPow2(n) {
    let p = 1024;
    while (p < n && p < 0x40000000) p <<= 1;
    return p;
  }

  /** Give one number to every distinct point: ids per corner, and where each point first appears. */
  function numberPoints(positions, triCount) {
    const corners = triCount * 3;
    const ids = new Int32Array(corners);
    const firstAt = new Int32Array(corners);
    const mask = nextPow2(corners * 1.3) - 1;
    const slots = new Int32Array(mask + 1);
    const point = new Float32Array(3);
    const bits = new Int32Array(point.buffer);
    let total = 0;
    for (let c = 0; c < corners; c++) {
      const at = c * 3;
      const x = positions[at] + 0, y = positions[at + 1] + 0, z = positions[at + 2] + 0; // -0 becomes 0
      point[0] = x; point[1] = y; point[2] = z;
      let slot = finishHash(mixHash(mixHash(mixHash(0, bits[0]), bits[1]), bits[2])) & mask;
      let id;
      for (;;) {
        id = slots[slot] - 1;
        if (id < 0) {
          id = total++;
          firstAt[id] = at;
          slots[slot] = id + 1;
          break;
        }
        const p = firstAt[id];
        if (positions[p] === x && positions[p + 1] === y && positions[p + 2] === z) break;
        slot = (slot + 1) & mask;
      }
      ids[c] = id;
    }
    return { ids, firstAt, total };
  }

  /** Join the points closer than `eps`, on a grid: for each point, the one that stands for it. */
  function joinNearPoints(positions, points, eps) {
    const { firstAt, total } = points;
    const invCell = 1 / (eps * 2);
    const epsSq = eps * eps;
    const mask = nextPow2(total * 2) - 1;
    const buckets = new Int32Array(mask + 1);
    const next = new Int32Array(total);
    const standsFor = new Int32Array(total);
    const slotOf = (cx, cy, cz) => finishHash(mixHash(mixHash(mixHash(0, cx | 0), cy | 0), cz | 0)) & mask;
    for (let id = 0; id < total; id++) {
      const at = firstAt[id];
      const x = positions[at], y = positions[at + 1], z = positions[at + 2];
      const fx = x * invCell, fy = y * invCell, fz = z * invCell;
      const cx = Math.floor(fx), cy = Math.floor(fy), cz = Math.floor(fz);
      const sx = fx - cx < 0.5 ? -1 : 1, sy = fy - cy < 0.5 ? -1 : 1, sz = fz - cz < 0.5 ? -1 : 1;
      let found = -1;
      for (let k = 0; k < 8 && found < 0; k++) {
        let other = buckets[slotOf(k & 1 ? cx + sx : cx, k & 2 ? cy + sy : cy, k & 4 ? cz + sz : cz)] - 1;
        for (; other >= 0; other = next[other] - 1) {
          const o = firstAt[other];
          const dx = positions[o] - x, dy = positions[o + 1] - y, dz = positions[o + 2] - z;
          if (dx * dx + dy * dy + dz * dz <= epsSq) { found = other; break; }
        }
      }
      if (found >= 0) {
        standsFor[id] = found;
      } else {
        standsFor[id] = id;
        const slot = slotOf(cx, cy, cz);
        next[id] = buckets[slot];
        buckets[slot] = id + 1;
      }
    }
    return standsFor;
  }

  /**
   * Pair the edges. In a closed surface each edge is used by two triangles, once in each
   * direction. Edges are filed under their smaller point, then each short list is sorted.
   */
  function pairEdges(ids, triCount, total, standsFor) {
    const idOf = c => standsFor ? standsFor[ids[c]] : ids[c];
    const start = new Int32Array(total + 1);
    const shell = new Int32Array(total).fill(-1); // union-find, -1 = used by no triangle
    const rootOf = (v) => {
      if (shell[v] < 0) shell[v] = v;
      while (shell[v] !== v) v = shell[v] = shell[shell[v]];
      return v;
    };
    let collapsed = 0;
    for (let t = 0; t < triCount; t++) {
      const a = idOf(t * 3), b = idOf(t * 3 + 1), c = idOf(t * 3 + 2);
      if (a === b || b === c || c === a) { collapsed++; continue; }
      start[Math.min(a, b) + 1]++;
      start[Math.min(b, c) + 1]++;
      start[Math.min(c, a) + 1]++;
      const root = rootOf(a);
      shell[rootOf(b)] = root;
      shell[rootOf(c)] = root;
    }
    for (let v = 0; v < total; v++) start[v + 1] += start[v];
    const cursor = start.slice(0, total);
    const edges = new Uint32Array(start[total]); // other end * 2, + 1 when walked backwards
    const file = (from, to) => {
      if (from < to) edges[cursor[from]++] = to * 2;
      else edges[cursor[to]++] = from * 2 + 1;
    };
    for (let t = 0; t < triCount; t++) {
      const a = idOf(t * 3), b = idOf(t * 3 + 1), c = idOf(t * 3 + 2);
      if (a === b || b === c || c === a) continue;
      file(a, b); file(b, c); file(c, a);
    }
    let openEdges = 0;
    let nonManifoldEdges = 0;
    let shells = 0;
    let used = 0;
    for (let v = 0; v < total; v++) {
      if (shell[v] >= 0) used++;
      if (shell[v] === v) shells++;
      const from = start[v], to = start[v + 1];
      if (to - from > 24) {
        edges.subarray(from, to).sort();
      } else {
        for (let i = from + 1; i < to; i++) {
          const value = edges[i];
          let j = i - 1;
          for (; j >= from && edges[j] > value; j--) edges[j + 1] = edges[j];
          edges[j + 1] = value;
        }
      }
      for (let i = from; i < to;) {
        const other = edges[i] >>> 1;
        let forward = 0, backward = 0;
        for (; i < to && edges[i] >>> 1 === other; i++) if (edges[i] & 1) backward++; else forward++;
        if (forward === 1 && backward === 1) continue;
        if (forward + backward === 1) openEdges++; else nonManifoldEdges++;
      }
    }
    return { openEdges, nonManifoldEdges, shells, collapsed, uniqueVertices: used };
  }

  /**
   * Analyze a flat Float32Array of triangle vertices (9 floats/triangle).
   * Returns bounding box, surface area, vertex count, open edges, separate shells, and the
   * signed volume when every edge is shared by two oppositely wound facets. That is a check of
   * edges, not of space: a shell that crosses itself or another one is not detected, and its
   * overlap counts twice. The pages say so.
   *
   * Points are compared exactly first. When edges stay open, points that sit within a millionth,
   * then a hundred-thousandth of the model's size are joined, as slicers do, so a rounding seam
   * (a sphere's pole off by 1e-9 mm) closes while a real gap stays open.
   */
  function analyzeTriangleSoup(positions) {
    const triCount = Math.floor(positions.length / 9);
    const min = [Infinity, Infinity, Infinity];
    const max = [-Infinity, -Infinity, -Infinity];
    let surfaceArea = 0;
    let signedVolume = 0;
    let zeroAreaTriangles = 0;

    for (let i = 0; i < triCount * 9; i += 3) {
      const x = positions[i], y = positions[i + 1], z = positions[i + 2];
      if (!Number.isFinite(x) || !Number.isFinite(y) || !Number.isFinite(z)) {
        throw toolError(DAMAGED);
      }
      if (x < min[0]) min[0] = x;
      if (y < min[1]) min[1] = y;
      if (z < min[2]) min[2] = z;
      if (x > max[0]) max[0] = x;
      if (y > max[1]) max[1] = y;
      if (z > max[2]) max[2] = z;
    }

    const ox = positions[0], oy = positions[1], oz = positions[2];
    for (let base = 0; base < triCount * 9; base += 9) {
      const x0 = positions[base], y0 = positions[base + 1], z0 = positions[base + 2];
      const abx = positions[base + 3] - x0, aby = positions[base + 4] - y0, abz = positions[base + 5] - z0;
      const acx = positions[base + 6] - x0, acy = positions[base + 7] - y0, acz = positions[base + 8] - z0;
      const nx = aby * acz - abz * acy;
      const ny = abz * acx - abx * acz;
      const nz = abx * acy - aby * acx;
      const area2 = Math.sqrt(nx * nx + ny * ny + nz * nz);
      if (area2 === 0) zeroAreaTriangles++;
      surfaceArea += 0.5 * area2;
      signedVolume += ((x0 - ox) * nx + (y0 - oy) * ny + (z0 - oz) * nz) / 6;
    }

    const topologyChecked = triCount > 0 && triCount <= MAX_TOPOLOGY_TRIS;
    let edges = null;
    if (topologyChecked) {
      const points = numberPoints(positions, triCount);
      edges = pairEdges(points.ids, triCount, points.total, null);
      const extent = Math.max(max[0] - min[0], max[1] - min[1], max[2] - min[2]);
      for (const share of [1e-6, 1e-5]) {
        const left = edges.openEdges + edges.nonManifoldEdges;
        if (!left || !(extent > 0)) break;
        const joined = pairEdges(points.ids, triCount, points.total, joinNearPoints(positions, points, extent * share));
        if (joined.openEdges + joined.nonManifoldEdges < left) edges = joined;
      }
    }

    // Two triangles back to back pair every edge and hold nothing: closed needs a volume too.
    const encloses = Math.abs(signedVolume) > 1e-7 * Math.pow(surfaceArea, 1.5);
    const watertight = topologyChecked && edges.nonManifoldEdges === 0 && edges.openEdges === 0 && encloses;

    return {
      triangles: triCount,
      uniqueVertices: topologyChecked ? edges.uniqueVertices : null,
      rawMin: triCount ? min : [0, 0, 0],
      rawMax: triCount ? max : [0, 0, 0],
      surfaceArea,
      topologyChecked,
      watertight,
      shells: topologyChecked ? edges.shells : null,
      openEdges: topologyChecked ? edges.openEdges : null,
      nonManifoldEdges: topologyChecked ? edges.nonManifoldEdges : null,
      zeroAreaTriangles,
      rawVolume: watertight ? Math.abs(signedVolume) : null,
    };
  }

  /** For a model that is drawn but not measured: nothing here can be mistaken for a result. */
  function unknownAnalysis(triangles) {
    return {
      triangles,
      uniqueVertices: null,
      rawMin: null,
      rawMax: null,
      surfaceArea: null,
      topologyChecked: false,
      watertight: false,
      shells: null,
      openEdges: null,
      nonManifoldEdges: null,
      zeroAreaTriangles: 0,
      rawVolume: null,
    };
  }

  // ─── Polygon triangulation (OBJ and PLY faces) ──────────────────────────────

  /**
   * Split one face into triangles. `corners` holds indices into the packed `xyz` coordinates.
   * Calls emit(i, j, k) with positions in `corners`. Returns false when the outline crosses itself
   * and no correct split exists, so the caller can say so.
   *
   * A fan from the first corner is right only when every fan triangle turns the same way as the
   * face; a U or an L does not, and a fan would cover its hollow twice. Those are ear-clipped.
   */
  function triangulateFace(corners, xyz, emit) {
    const n = corners.length;
    if (n === 3) { emit(0, 1, 2); return true; }
    if (n > MAX_FACE_CORNERS) throw toolError('A face of this model has ' + count(n) + ' corners. This page stops at ' + count(MAX_FACE_CORNERS) + ': triangulate the mesh first.');

    // Newell's normal picks the plane to work in.
    let nx = 0, ny = 0, nz = 0;
    for (let i = 0; i < n; i++) {
      const a = corners[i] * 3, b = corners[(i + 1) % n] * 3;
      nx += (xyz[a + 1] - xyz[b + 1]) * (xyz[a + 2] + xyz[b + 2]);
      ny += (xyz[a + 2] - xyz[b + 2]) * (xyz[a] + xyz[b]);
      nz += (xyz[a] - xyz[b]) * (xyz[a + 1] + xyz[b + 1]);
    }
    const ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
    let u = 0, v = 1, sign = nz;
    if (ax >= ay && ax >= az) { u = 1; v = 2; sign = nx; } else if (ay >= az) { u = 2; v = 0; sign = ny; }
    const flip = sign < 0 ? -1 : 1;
    const turn = (i, j, k) => {
      const a = corners[i] * 3, b = corners[j] * 3, c = corners[k] * 3;
      return flip * ((xyz[b + u] - xyz[a + u]) * (xyz[c + v] - xyz[a + v]) - (xyz[b + v] - xyz[a + v]) * (xyz[c + u] - xyz[a + u]));
    };
    const total = Math.abs(sign);
    const tiny = total * 1e-9;
    const fan = () => { for (let k = 1; k < n - 1; k++) emit(0, k, k + 1); };
    if (!(total > 0)) { fan(); return true; }

    let fanArea = 0, convexEnough = true;
    for (let k = 1; k < n - 1 && convexEnough; k++) {
      const area = turn(0, k, k + 1);
      if (area < -tiny) convexEnough = false;
      fanArea += Math.max(0, area);
    }
    if (convexEnough && fanArea <= total * (1 + 1e-6)) { fan(); return true; }

    const ring = [];
    for (let i = 0; i < n; i++) ring.push(i);
    const clipped = [];
    let clippedArea = 0;
    while (ring.length > 3) {
      let best = -1;
      for (let i = 0; i < ring.length; i++) {
        const p = ring[(i + ring.length - 1) % ring.length], q = ring[i], r = ring[(i + 1) % ring.length];
        const area = turn(p, q, r);
        if (area <= tiny) continue;
        let empty = true;
        for (let j = 0; j < ring.length && empty; j++) {
          const s = ring[j];
          if (s === p || s === q || s === r) continue;
          const a = turn(p, q, s), b = turn(q, r, s), c = turn(r, p, s);
          if (a >= -tiny && b >= -tiny && c >= -tiny) {
            // A corner that repeats one of the ear's own (a bridge to a hole) does not block it.
            const at = corners[s] * 3;
            const same = [p, q, r].some(o => {
              const e = corners[o] * 3;
              return xyz[e] === xyz[at] && xyz[e + 1] === xyz[at + 1] && xyz[e + 2] === xyz[at + 2];
            });
            if (!same) empty = false;
          }
        }
        if (empty) { best = i; clippedArea += area; break; }
      }
      if (best < 0) {
        // Only straight corners left to drop: keep them as flat triangles, so edges still pair up.
        best = ring.findIndex((q, i) => Math.abs(turn(ring[(i + ring.length - 1) % ring.length], q, ring[(i + 1) % ring.length])) <= tiny);
        if (best < 0) { fan(); return false; }
      }
      clipped.push(ring[(best + ring.length - 1) % ring.length], ring[best], ring[(best + 1) % ring.length]);
      ring.splice(best, 1);
    }
    clippedArea += turn(ring[0], ring[1], ring[2]);
    clipped.push(ring[0], ring[1], ring[2]);
    if (Math.abs(clippedArea - total) > total * 1e-4) { fan(); return false; }
    for (let i = 0; i < clipped.length; i += 3) emit(clipped[i], clipped[i + 1], clipped[i + 2]);
    return true;
  }

  const CROSSED_FACES = 'Some faces cross over themselves, so their surface is not defined.';

  /** What parseStl, parseObj and parsePly share: the model state read by the pages and the exports. */
  function meshState(fields, analysis, unmeasured) {
    const reasons = unmeasured || [];
    return Object.assign({
      defaultUnit: 'mm',
      unitFixed: false,
      materialGroups: null,
      vertexColors: null,
      materialsCount: 0,
      imagesCount: 0,
      animationsCount: 0,
      compressed: false,
      unmeasured: reasons,
      analysis,
      notes: reasons.length ? reasons.slice() : buildTopologyNotes(analysis, false),
    }, fields);
  }

  // ─── STL Parser ─────────────────────────────────────────────────────────────

  function looksLikeAsciiStl(bytes) {
    const scanLen = Math.min(4096, bytes.length);
    for (let i = 0; i < scanLen; i++) {
      if (bytes[i] === 0) return false;
    }
    const head = decodeText(bytes, scanLen).replace(/^\uFEFF/, '');
    return (/\bfacet\s+normal\b/i.test(head) && /\bvertex\s+/i.test(head)) ||
      (/^\s*solid\b/i.test(head) && /\bouter\s+loop\b/i.test(head));
  }

  /**
   * Whether bytes that do not add up to an STL still look like one: the points of its first
   * triangles are plausible lengths. Text, pictures and archives read as numbers are not.
   */
  function looksLikeBinaryStl(view) {
    if (view.byteLength < 84) return false;
    const present = Math.min(view.getUint32(80, true), Math.floor((view.byteLength - 84) / 50), 200);
    for (let i = 0; i < present; i++) {
      for (let k = 0; k < 9; k++) {
        const value = Math.abs(view.getFloat32(84 + i * 50 + 12 + k * 4, true));
        if (!(value < 1e9) || (value > 0 && value < 1e-20)) return false;
      }
    }
    return present > 0 || view.getUint32(80, true) < 1e8;
  }

  function parseStl(buffer, name, options) {
    const limits = limitsOf(options);
    const buf = toArrayBuffer(buffer);
    const bytes = new Uint8Array(buf);
    const view = new DataView(buf);
    const exactBinary = isBinaryStl(buf);
    const asciiCandidate = !exactBinary && looksLikeAsciiStl(bytes);
    let binary = exactBinary;
    let positions;
    let cutShort = false;

    if (exactBinary) {
      const triangles = view.getUint32(80, true);
      if (!triangles) throw toolError(NO_SHAPE);
      checkTriangleBudget(triangles, limits);
      positions = new Float32Array(triangles * 9);
      for (let i = 0; i < triangles; i++) {
        const off = 84 + i * 50 + 12; // skip 12-byte normal
        const dst = i * 9;
        for (let k = 0; k < 9; k++) {
          positions[dst + k] = view.getFloat32(off + k * 4, true);
        }
      }
    } else if (asciiCandidate) {
      binary = false;
      const coords = new FloatList();
      const text = decodeText(bytes);
      const broken = () => toolError(/\bendsolid\b/i.test(text.slice(-400)) ? DAMAGED : INCOMPLETE);
      let ended = false;
      let last = '';
      eachLine(text, (line) => {
        last = line;
        if (/^vertex\s/i.test(line)) {
          const parts = line.split(/\s+/);
          const x = Number(parts[1]), y = Number(parts[2]), z = Number(parts[3]);
          if (parts.length < 4 || !Number.isFinite(x) || !Number.isFinite(y) || !Number.isFinite(z)) {
            throw broken();
          }
          coords.push3(x, y, z);
          if (coords.length % 9 === 0) checkTriangleBudget(coords.length / 9, limits);
        } else if (/^endsolid\b/i.test(line)) {
          ended = true;
        }
      });
      if (!coords.length || coords.length % 9 !== 0 || (!ended && !/\bendfacet$/i.test(last))) {
        throw broken();
      }
      cutShort = !ended;
      positions = coords.data.slice(0, coords.length);
    } else {
      throw toolError(!looksLikeBinaryStl(view) ? notA('stl')
        : buf.byteLength < 84 + view.getUint32(80, true) * 50 ? INCOMPLETE : DAMAGED);
    }

    const analysis = analyzeTriangleSoup(positions);
    const state = meshState({
      format: binary ? 'STL (Binary)' : 'STL (ASCII)',
      formatId: 'stl',
      name: name || 'model.stl',
      bytes: buf.byteLength,
      upAxis: 'z',
      unitNote: 'An STL stores no unit. Slicers read it in millimeters, and so does this page unless you change it.',
      rawPositions: positions,
    }, analysis);
    if (cutShort) state.notes.push('The file has no closing line, so its end may be missing.');
    return state;
  }

  // ─── OBJ (+ optional MTL) Parser ────────────────────────────────────────────

  function parseMtl(mtlText) {
    const materials = new Map();
    if (!mtlText) return materials;
    let current = null;
    eachLine(mtlText, (rawLine) => {
      const line = rawLine.split('#')[0].trim();
      if (!line) return;
      const parts = line.split(/\s+/);
      const cmd = parts[0].toLowerCase();
      if (cmd === 'newmtl' && parts[1]) {
        current = { name: parts.slice(1).join(' '), color: [0.78, 0.80, 0.84], alpha: 1 };
        materials.set(current.name, current);
      } else if (current && cmd === 'kd' && parts.length >= 4) {
        const r = Number(parts[1]), g = Number(parts[2]), b = Number(parts[3]);
        if ([r, g, b].every(Number.isFinite)) {
          current.color = [Math.min(1, Math.max(0, r)), Math.min(1, Math.max(0, g)), Math.min(1, Math.max(0, b))];
        }
      } else if (current && cmd === 'd' && parts.length >= 2) {
        const a = Number(parts[1]);
        if (Number.isFinite(a)) current.alpha = Math.min(1, Math.max(0, a));
      } else if (current && cmd === 'tr' && parts.length >= 2) {
        const tr = Number(parts[1]);
        if (Number.isFinite(tr)) current.alpha = Math.min(1, Math.max(0, 1 - tr));
      }
    });
    return materials;
  }

  function parseObj(buffer, name, mtlText, options) {
    const limits = limitsOf(options);
    const buf = toArrayBuffer(buffer);
    const vertices = new FloatList();
    const materials = parseMtl(mtlText);
    const groups = new Map();
    let activeMaterial = '__default__';
    let mtllibName = '';
    let triangles = 0;
    let crossed = false;
    let curves = false;
    let pending = '';

    function getGroup(matName) {
      let list = groups.get(matName);
      if (!list) {
        list = new FloatList();
        groups.set(matName, list);
      }
      return list;
    }

    const text = decodeText(new Uint8Array(buf));
    // The first line of an OBJ exported by 3D AR Viewer: it is in meters, and stands along Y.
    const ours = /^\uFEFF?# ARMV OBJ; metres/.test(text);
    eachLine(text, (rawLine) => {
      let line = rawLine.split('#')[0].trim();
      if (line.endsWith('\\')) { pending += line.slice(0, -1) + ' '; return; } // a statement goes on below
      if (pending) { line = pending + line; pending = ''; }
      if (!line) return;
      const parts = line.split(/\s+/);
      const kind = parts[0];
      if (kind === 'v') {
        if (parts.length < 4) throw toolError(DAMAGED);
        const x = Number(parts[1]), y = Number(parts[2]), z = Number(parts[3]);
        if (!Number.isFinite(x) || !Number.isFinite(y) || !Number.isFinite(z)) {
          throw toolError(DAMAGED);
        }
        vertices.push3(x, y, z);
      } else if (kind === 'mtllib' && parts.length >= 2) {
        mtllibName = parts.slice(1).join(' ');
      } else if (kind === 'usemtl' && parts.length >= 2) {
        activeMaterial = parts.slice(1).join(' ');
      } else if (kind === 'curv' || kind === 'surf') {
        curves = true;
      } else if (kind === 'f') {
        if (parts.length < 4) throw toolError(DAMAGED);
        const vCount = vertices.length / 3;
        const face = [];
        for (let i = 1; i < parts.length; i++) {
          const rawIdx = parseInt(parts[i], 10);
          if (!Number.isInteger(rawIdx) || rawIdx === 0) throw toolError(DAMAGED);
          const resolved = rawIdx < 0 ? vCount + rawIdx : rawIdx - 1;
          if (resolved < 0 || resolved >= vCount) throw toolError(DAMAGED);
          face.push(resolved);
        }
        triangles += face.length - 2;
        checkTriangleBudget(triangles, limits);
        const bucket = getGroup(activeMaterial);
        const xyz = vertices.data;
        const whole = triangulateFace(face, xyz, (i, j, k) => {
          for (const corner of [i, j, k]) {
            const at = face[corner] * 3;
            bucket.push3(xyz[at], xyz[at + 1], xyz[at + 2]);
          }
        });
        if (!whole) crossed = true;
      }
    });

    let totalCoords = 0;
    for (const bucket of groups.values()) totalCoords += bucket.length;
    if (!totalCoords) {
      throw toolError(curves
        ? 'This OBJ holds curved surfaces, not triangles. Export it as a mesh first.'
        : vertices.length ? NO_SHAPE : notA('obj'));
    }

    const positions = new Float32Array(totalCoords);
    const materialGroups = [];
    let offsetFloats = 0;
    for (const [matName, bucket] of groups.entries()) {
      if (!bucket.length) continue;
      positions.set(bucket.view(), offsetFloats);
      const matDef = materials.get(matName);
      materialGroups.push({
        name: matName === '__default__' ? 'Default' : matName,
        triStart: offsetFloats / 9,
        triCount: bucket.length / 9,
        color: matDef ? matDef.color : [0.78, 0.80, 0.84],
        alpha: matDef ? matDef.alpha : 1,
      });
      offsetFloats += bucket.length;
    }

    const unmeasured = [];
    if (crossed) unmeasured.push(CROSSED_FACES);
    if (curves) unmeasured.push('Part of this OBJ is made of curved surfaces, which this page does not read.');
    const analysis = analyzeTriangleSoup(positions);
    const state = meshState({
      format: 'OBJ',
      formatId: 'obj',
      name: name || 'model.obj',
      bytes: buf.byteLength,
      defaultUnit: ours ? 'm' : 'mm',
      unitFixed: ours,
      // An OBJ does not say which way is up. Slicers read it with Z up, so its height is along Z here too.
      upAxis: ours ? 'y' : 'z',
      upAxisOpen: !ours,
      unitNote: ours ? 'This OBJ comes from 3D AR Viewer: it is in meters, with Y up.'
        : 'An OBJ stores no unit and no up direction. This page reads it in millimeters with Z up, as slicers do.',
      rawPositions: positions,
      materialGroups: materialGroups.length > 1 || (materialGroups[0] && materialGroups[0].name !== 'Default') ? materialGroups : null,
      materialsCount: materialGroups.length,
    }, analysis, unmeasured);
    if (mtllibName && !mtlText) {
      state.notes.push('Its material file (' + mtllibName + ') was not included, so the shading is neutral.');
    }
    return state;
  }

  // ─── PLY Parser (ASCII + Binary LE/BE, vertex colors) ───────────────────────

  const PLY_TYPES = {
    char: [1, 'getInt8'], int8: [1, 'getInt8'],
    uchar: [1, 'getUint8'], uint8: [1, 'getUint8'],
    short: [2, 'getInt16'], int16: [2, 'getInt16'],
    ushort: [2, 'getUint16'], uint16: [2, 'getUint16'],
    int: [4, 'getInt32'], int32: [4, 'getInt32'],
    uint: [4, 'getUint32'], uint32: [4, 'getUint32'],
    float: [4, 'getFloat32'], float32: [4, 'getFloat32'],
    double: [8, 'getFloat64'], float64: [8, 'getFloat64'],
  };

  function parsePly(buffer, name, options) {
    const limits = limitsOf(options);
    const buf = toArrayBuffer(buffer);
    const bytes = new Uint8Array(buf);
    // Find end_header in ASCII header (scan up to 64 KB)
    const headerScan = decodeText(bytes, Math.min(65536, bytes.length));
    const endMatch = /end_header(?:\r\n|\n|\r)/.exec(headerScan);
    if (!endMatch) throw toolError(headerScan.startsWith('ply') ? INCOMPLETE : notA('ply'));
    const headerText = headerScan.slice(0, endMatch.index);
    const headerByteLen = new TextEncoder().encode(headerScan.slice(0, endMatch.index + endMatch[0].length)).length;

    let format = null;
    const elements = [];
    let currentEl = null;
    const typeOf = (typeName) => {
      const spec = PLY_TYPES[typeName];
      if (!spec) throw toolError(DAMAGED);
      return spec;
    };

    for (const rawLine of headerText.split(/\r\n|\n|\r/)) {
      const line = rawLine.trim();
      if (!line || line.startsWith('comment ') || line.startsWith('obj_info ')) continue;
      const parts = line.split(/\s+/);
      if (parts[0] === 'format') {
        format = parts[1];
      } else if (parts[0] === 'element') {
        currentEl = { name: parts[1], count: /^\d+$/.test(parts[2] || '') ? Number(parts[2]) : NaN, properties: [] };
        elements.push(currentEl);
      } else if (parts[0] === 'property' && currentEl) {
        if (parts[1] === 'list') {
          currentEl.properties.push({ isList: true, countType: typeOf(parts[2]), itemType: typeOf(parts[3]), name: parts[4] });
        } else {
          currentEl.properties.push({ isList: false, type: typeOf(parts[1]), isFloat: /^(float|double)/.test(parts[1]), name: parts[2] });
        }
      }
    }

    if (!['ascii', 'binary_little_endian', 'binary_big_endian'].includes(format)) {
      throw toolError(DAMAGED);
    }
    const vertexEl = elements.find(e => e.name === 'vertex');
    const faceEl = elements.find(e => e.name === 'face');
    if (!vertexEl || !vertexEl.count) throw toolError(NO_SHAPE);
    if (!faceEl || !faceEl.count) {
      throw toolError('This PLY is a point cloud: points with no surface between them. Export it as a mesh first.');
    }

    // The header is only a claim. Every declared row takes a minimum of bytes: a header that
    // promises more rows than the file can hold is refused before anything is allocated for it.
    const bodyBytes = buf.byteLength - headerByteLen;
    let leastBytes = 0;
    for (const el of elements) {
      if (!Number.isSafeInteger(el.count)) throw toolError(DAMAGED);
      let row = 0;
      for (const prop of el.properties) row += format === 'ascii' ? 2 : (prop.isList ? prop.countType : prop.type)[0];
      if (!row && el.count) throw toolError(DAMAGED);
      leastBytes += row * el.count;
    }
    if (leastBytes > bodyBytes + 1) {
      throw toolError(INCOMPLETE);
    }
    checkTriangleBudget(faceEl.count, limits);

    const vCount = vertexEl.count;
    const xyz = new Float32Array(vCount * 3);
    const has = (propName) => vertexEl.properties.some(p => !p.isList && p.name === propName);
    if (!has('x') || !has('y') || !has('z')) throw toolError(DAMAGED);
    const hasRgb = has('red') && has('green') && has('blue');
    const vc = hasRgb ? new Float32Array(vCount * 3) : null;
    const SLOT = { x: 0, y: 1, z: 2 };
    const COLOR_SLOT = { red: 0, green: 1, blue: 2 };

    const positions = new FloatList(Math.min(faceEl.count, limits.maxTriangles) * 9);
    const colors = vc ? new FloatList(positions.data.length) : null;
    let triangles = 0;
    let crossed = false;
    const pendingFaces = [];

    function addFace(face) {
      if (face.length < 3) return;
      for (const at of face) {
        if (!Number.isInteger(at) || at < 0 || at >= vCount) throw toolError(DAMAGED);
      }
      triangles += face.length - 2;
      checkTriangleBudget(triangles, limits);
      const whole = triangulateFace(face, xyz, (i, j, k) => {
        for (const corner of [i, j, k]) {
          const at = face[corner] * 3;
          positions.push3(xyz[at], xyz[at + 1], xyz[at + 2]);
          if (colors) colors.push3(vc[at], vc[at + 1], vc[at + 2]);
        }
      });
      if (!whole) crossed = true;
    }
    function setVertex(i, prop, val) {
      if (prop.name in SLOT) xyz[3 * i + SLOT[prop.name]] = val;
      else if (vc && prop.name in COLOR_SLOT) vc[3 * i + COLOR_SLOT[prop.name]] = srgbToLinear(prop.isFloat ? val : val / 255);
    }
    const isFaceList = (el, prop) => el.name === 'face' && (prop.name === 'vertex_indices' || prop.name === 'vertex_index');

    let read; // (type) => the next value
    let left; // (n, type) => whether n more values can still be there
    if (format === 'ascii') {
      const text = decodeText(bytes.subarray(headerByteLen));
      const token = /\S+/g;
      read = () => {
        const m = token.exec(text);
        if (!m) throw toolError(INCOMPLETE);
        return Number(m[0]);
      };
      left = (n) => n * 2 <= text.length - token.lastIndex + 1;
    } else {
      const little = format === 'binary_little_endian';
      const view = new DataView(buf);
      let off = headerByteLen;
      read = (type) => {
        if (off + type[0] > buf.byteLength) throw toolError(INCOMPLETE);
        const val = view[type[1]](off, little);
        off += type[0];
        return val;
      };
      left = (n, type) => n * type[0] <= buf.byteLength - off;
    }

    let verticesRead = false;
    for (const el of elements) {
      for (let i = 0; i < el.count; i++) {
        for (const prop of el.properties) {
          if (!prop.isList) {
            const val = read(prop.type);
            if (el === vertexEl) setVertex(i, prop, val);
            continue;
          }
          const n = read(prop.countType);
          if (!Number.isInteger(n) || n < 0 || !left(n, prop.itemType)) throw toolError(DAMAGED);
          const keep = isFaceList(el, prop);
          if (keep && n > MAX_FACE_CORNERS) throw toolError('A face of this model has ' + count(n) + ' corners. This page stops at ' + count(MAX_FACE_CORNERS) + '.');
          const face = keep ? [] : null;
          for (let k = 0; k < n; k++) {
            const at = read(prop.itemType);
            if (keep) face.push(at);
          }
          if (!keep) continue;
          if (verticesRead) addFace(face); else pendingFaces.push(face); // faces may come first
        }
      }
      if (el === vertexEl) verticesRead = true;
    }
    pendingFaces.forEach(addFace);
    if (!positions.length) throw toolError(NO_SHAPE);

    const packed = positions.data.slice(0, positions.length);
    const analysis = analyzeTriangleSoup(packed);
    return meshState({
      format: 'PLY (' + format.replaceAll('_', ' ') + ')',
      formatId: 'ply',
      name: name || 'model.ply',
      bytes: buf.byteLength,
      upAxis: 'z',
      upAxisOpen: true,
      unitNote: 'A PLY stores no unit and no up direction. This page reads it in millimeters with Z up.',
      rawPositions: packed,
      vertexColors: colors ? colors.data.slice(0, colors.length) : null,
    }, analysis, crossed ? [CROSSED_FACES] : []);
  }

  // ─── GLB Inspector (pure-JS 4x4 matrix math + uncompressed triangle reader) ─

  function mat4Identity() {
    return [
      1, 0, 0, 0,
      0, 1, 0, 0,
      0, 0, 1, 0,
      0, 0, 0, 1,
    ];
  }

  function mat4Multiply(a, b) {
    const out = new Array(16);
    for (let col = 0; col < 4; col++) {
      const b0 = b[col * 4], b1 = b[col * 4 + 1], b2 = b[col * 4 + 2], b3 = b[col * 4 + 3];
      out[col * 4] = a[0] * b0 + a[4] * b1 + a[8] * b2 + a[12] * b3;
      out[col * 4 + 1] = a[1] * b0 + a[5] * b1 + a[9] * b2 + a[13] * b3;
      out[col * 4 + 2] = a[2] * b0 + a[6] * b1 + a[10] * b2 + a[14] * b3;
      out[col * 4 + 3] = a[3] * b0 + a[7] * b1 + a[11] * b2 + a[15] * b3;
    }
    return out;
  }

  function mat4FromNode(node) {
    if (Array.isArray(node.matrix) && node.matrix.length === 16) return node.matrix.slice();
    const t = node.translation || [0, 0, 0];
    const r = node.rotation || [0, 0, 0, 1];
    const s = node.scale || [1, 1, 1];
    const x = r[0], y = r[1], z = r[2], w = r[3];
    const x2 = x + x, y2 = y + y, z2 = z + z;
    const xx = x * x2, xy = x * y2, xz = x * z2;
    const yy = y * y2, yz = y * z2, zz = z * z2;
    const wx = w * x2, wy = w * y2, wz = w * z2;
    return [
      (1 - (yy + zz)) * s[0], (xy + wz) * s[0], (xz - wy) * s[0], 0,
      (xy - wz) * s[1], (1 - (xx + zz)) * s[1], (yz + wx) * s[1], 0,
      (xz + wy) * s[2], (yz - wx) * s[2], (1 - (xx + yy)) * s[2], 0,
      t[0], t[1], t[2], 1,
    ];
  }

  function transformPoint(m, x, y, z) {
    return [
      m[0] * x + m[4] * y + m[8] * z + m[12],
      m[1] * x + m[5] * y + m[9] * z + m[13],
      m[2] * x + m[6] * y + m[10] * z + m[14],
    ];
  }

  // Extensions that leave the triangles, their place and their size alone. A file that
  // requires anything else may draw a shape this page does not know how to measure.
  const HARMLESS_EXTENSION = /^(KHR_materials_\w+|KHR_texture_\w+|EXT_texture_\w+|KHR_lights_punctual|EXT_lights_\w+|KHR_mesh_quantization|KHR_draco_mesh_compression|(?:EXT|KHR)_meshopt_compression|KHR_animation_pointer|KHR_xmp\w*|EXT_mesh_gpu_instancing)$/;

  function readGlbChunks(buffer) {
    const buf = toArrayBuffer(buffer);
    const view = new DataView(buf);
    if (buf.byteLength < 4 || view.getUint32(0, true) !== 0x46546c67) throw toolError(notA('glb'));
    if (buf.byteLength < 20 || view.getUint32(8, true) > buf.byteLength) throw toolError(INCOMPLETE);
    if (view.getUint32(4, true) === 1) throw toolError('This GLB uses glTF 1, an old version this page does not read. Export it again as glTF 2.');
    const jsonLen = view.getUint32(12, true);
    if (view.getUint32(4, true) !== 2 || view.getUint32(16, true) !== 0x4e4f534a || 20 + jsonLen > buf.byteLength) throw toolError(DAMAGED);
    let doc;
    try {
      doc = JSON.parse(decodeText(new Uint8Array(buf, 20, jsonLen)));
    } catch (_) {
      throw toolError(DAMAGED);
    }
    if (!doc || typeof doc !== 'object') throw toolError(DAMAGED);
    const binHeaderOff = 20 + jsonLen;
    const hasBin = binHeaderOff + 8 <= buf.byteLength && view.getUint32(binHeaderOff + 4, true) === 0x004e4942;
    const binStart = binHeaderOff + 8;
    const binLen = hasBin ? Math.min(view.getUint32(binHeaderOff, true), buf.byteLength - binStart) : 0;
    return { buf, view, doc, hasBin, binStart, binLen };
  }

  /** The files a GLB points to outside itself: the engine would request each one over the network. */
  function externalFilesOf(doc) {
    return [...(Array.isArray(doc.buffers) ? doc.buffers : []), ...(Array.isArray(doc.images) ? doc.images : [])]
      .filter(item => item && typeof item.uri === 'string' && !/^data:/i.test(item.uri))
      .map(item => item.uri);
  }

  /** Whether each axis stays parallel to an axis, so a transformed box is still its own bounding box. */
  function keepsAxes(m) {
    for (let col = 0; col < 3; col++) {
      const c = [Math.abs(m[col * 4]), Math.abs(m[col * 4 + 1]), Math.abs(m[col * 4 + 2])];
      const largest = Math.max(c[0], c[1], c[2]);
      if (c.filter(value => value > largest * 1e-5).length > 1) return false;
    }
    return true;
  }

  function inspectGlb(buffer, name, overrides, options) {
    const limits = limitsOf(options);
    const { buf, view, doc, hasBin, binStart, binLen } = readGlbChunks(buffer);

    const nodes = Array.isArray(doc.nodes) ? doc.nodes : [];
    const accessors = Array.isArray(doc.accessors) ? doc.accessors : [];
    const meshes = Array.isArray(doc.meshes) ? doc.meshes : [];
    const rawMin = [Infinity, Infinity, Infinity];
    const rawMax = [-Infinity, -Infinity, -Infinity];
    const unmeasured = new Set();
    let compressed = false;
    let triangles = 0;

    const COMPONENT_TYPES = {
      5120: [1, 'getInt8', 127],
      5121: [1, 'getUint8', 255],
      5122: [2, 'getInt16', 32767],
      5123: [2, 'getUint16', 65535],
      5125: [4, 'getUint32', 4294967295],
      5126: [4, 'getFloat32', 1],
    };

    function createAccessorReader(accessorIndex, components) {
      const acc = accessors[accessorIndex];
      if (!acc) return null;
      const bv = doc.bufferViews && doc.bufferViews[acc.bufferView];
      if (!hasBin || !bv || (bv.buffer ?? 0) !== 0 || acc.sparse) return null;
      const type = COMPONENT_TYPES[acc.componentType];
      if (!type) return null;
      const stride = bv.byteStride || type[0] * components;
      const base = (bv.byteOffset || 0) + (acc.byteOffset || 0);
      if (!(acc.count > 0) || base + stride * (acc.count - 1) + type[0] * components > binLen) return null;
      return function (i, comp) {
        const val = view[type[1]](binStart + base + stride * i + type[0] * comp, true);
        return acc.normalized && acc.componentType !== 5126 ? Math.max(-1, val / type[2]) : val;
      };
    }

    // KHR_mesh_quantization: `min` and `max` are stored like the vertices, before normalization.
    function declaredBound(acc, bound, k) {
      const type = COMPONENT_TYPES[acc.componentType];
      return acc.normalized && acc.componentType !== 5126 && type ? Math.max(-1, bound[k] / type[2]) : bound[k];
    }

    function includePoint(x, y, z) {
      if (x < rawMin[0]) rawMin[0] = x;
      if (y < rawMin[1]) rawMin[1] = y;
      if (z < rawMin[2]) rawMin[2] = z;
      if (x > rawMax[0]) rawMax[0] = x;
      if (y > rawMax[1]) rawMax[1] = y;
      if (z > rawMax[2]) rawMax[2] = z;
    }

    // 1. Walk the scene and list what it draws, before any triangle is read.
    const draws = [];
    const scene = Array.isArray(doc.scenes) ? doc.scenes[doc.scene ?? 0] : null;
    let roots = scene && Array.isArray(scene.nodes) ? scene.nodes : null;
    if (!roots) {
      const children = new Set(nodes.flatMap(node => (node && Array.isArray(node.children)) ? node.children : []));
      roots = nodes.map((_, i) => i).filter(i => !children.has(i));
    }
    const visited = new Set();
    const stack = roots.map(id => [id, mat4Identity()]);
    while (stack.length) {
      const [nodeId, parentMat] = stack.pop();
      const node = nodes[nodeId];
      if (!node || visited.has(nodeId)) continue;
      visited.add(nodeId);
      const world = mat4Multiply(parentMat, mat4FromNode(node));
      if (Array.isArray(node.children)) for (const child of node.children) stack.push([child, world]);
      const mesh = node.mesh !== undefined ? meshes[node.mesh] : null;
      if (!mesh || !Array.isArray(mesh.primitives)) continue;

      if (node.extensions && node.extensions.EXT_mesh_gpu_instancing) {
        unmeasured.add('This model repeats a part through GPU instancing, which this page draws but does not measure.');
      }
      if (node.skin !== undefined) {
        unmeasured.add('This model is shaped by a skeleton, so its size depends on the pose.');
      }
      const weights = node.weights || mesh.weights;
      if (Array.isArray(weights) && weights.some(w => w) && mesh.primitives.some(prim => prim.targets && prim.targets.length)) {
        unmeasured.add('This model is reshaped by morph targets, which this page draws but does not measure.');
      }

      for (const prim of mesh.primitives) {
        const posIdx = prim.attributes && prim.attributes.POSITION;
        const posAcc = posIdx !== undefined ? accessors[posIdx] : null;
        const mode = prim.mode === undefined ? 4 : prim.mode;
        if (!posAcc || mode < 4) continue; // points and lines have no surface
        const idxAcc = prim.indices !== undefined ? accessors[prim.indices] : null;
        const corners = Number(idxAcc ? idxAcc.count : posAcc.count) || 0;
        const tris = mode === 4 ? Math.floor(corners / 3) : Math.max(0, corners - 2);
        const bufferViewOf = acc => (doc.bufferViews && doc.bufferViews[acc.bufferView]) || {};
        const meshopt = [posAcc, idxAcc].some(acc => {
          const ext = acc && bufferViewOf(acc).extensions;
          return !!(ext && (ext.EXT_meshopt_compression || ext.KHR_meshopt_compression));
        });
        const packed = meshopt || !!(prim.extensions && prim.extensions.KHR_draco_mesh_compression);
        if (packed) compressed = true;
        triangles += tris;
        draws.push({ posIdx, posAcc, idxIdx: idxAcc ? prim.indices : undefined, idxAcc, mode, tris, world, packed });
      }
    }

    for (const ext of Array.isArray(doc.extensionsRequired) ? doc.extensionsRequired : []) {
      if (!HARMLESS_EXTENSION.test(ext)) unmeasured.add('This model needs the glTF extension ' + String(ext).slice(0, 60) + ', which this page does not measure.');
    }
    if (!triangles) unmeasured.add('This model has no triangles to measure.');

    // 2. Read the triangles when all of them can be read. Otherwise the size comes from the bounds
    //    the file declares, which is exact unless a part is turned away from the axes.
    const tooMany = triangles > limits.maxTriangles;
    let rawPositions = null;
    if (!unmeasured.size && !compressed && !tooMany) {
      rawPositions = new Float32Array(triangles * 9);
      let out = 0;
      for (const draw of draws) {
        const posRead = createAccessorReader(draw.posIdx, 3);
        const idxRead = draw.idxAcc ? createAccessorReader(draw.idxIdx, 1) : (i => i);
        if (!posRead || !idxRead) {
          unmeasured.add(draw.posAcc.sparse
            ? 'This model stores its points in a sparse form, which this page draws but does not measure.'
            : 'Part of this model points outside the file, so its shape is incomplete.');
          break;
        }
        const m = draw.world;
        // A mirrored part keeps its outside outside: its triangles are read the other way round.
        const mirrored =
          m[0] * (m[5] * m[10] - m[6] * m[9]) - m[4] * (m[1] * m[10] - m[2] * m[9]) + m[8] * (m[1] * m[6] - m[2] * m[5]) < 0;
        const total = draw.posAcc.count;
        for (let t = 0; t < draw.tris && !unmeasured.size; t++) {
          let i0, i1, i2;
          if (draw.mode === 4) {
            i0 = idxRead(t * 3, 0); i1 = idxRead(t * 3 + 1, 0); i2 = idxRead(t * 3 + 2, 0);
          } else if (draw.mode === 5) {
            const odd = t % 2;
            i0 = idxRead(t + odd, 0); i1 = idxRead(t + 1 - odd, 0); i2 = idxRead(t + 2, 0);
          } else {
            i0 = idxRead(0, 0); i1 = idxRead(t + 1, 0); i2 = idxRead(t + 2, 0);
          }
          if (mirrored) { const swap = i1; i1 = i2; i2 = swap; }
          for (let k = 0; k < 3; k++) {
            const i = k === 0 ? i0 : k === 1 ? i1 : i2;
            if (!(i < total)) {
              unmeasured.add('Part of this model points outside the file, so its shape is incomplete.');
              break;
            }
            const x = posRead(i, 0), y = posRead(i, 1), z = posRead(i, 2);
            const wx = m[0] * x + m[4] * y + m[8] * z + m[12];
            const wy = m[1] * x + m[5] * y + m[9] * z + m[13];
            const wz = m[2] * x + m[6] * y + m[10] * z + m[14];
            includePoint(wx, wy, wz);
            rawPositions[out++] = wx; rawPositions[out++] = wy; rawPositions[out++] = wz;
          }
        }
        if (unmeasured.size) break;
      }
      if (unmeasured.size) rawPositions = null;
    } else if (!unmeasured.size) {
      for (const draw of draws) {
        const { posAcc, world } = draw;
        if (!Array.isArray(posAcc.min) || !Array.isArray(posAcc.max) || !keepsAxes(world)) {
          unmeasured.add(compressed
            ? 'This model is compressed and turned, so its exact size is not known without unpacking it.'
            : 'This model has too many triangles to measure here.');
          break;
        }
        for (let corner = 0; corner < 8; corner++) {
          includePoint(...transformPoint(
            world,
            declaredBound(posAcc, corner & 1 ? posAcc.max : posAcc.min, 0),
            declaredBound(posAcc, corner & 2 ? posAcc.max : posAcc.min, 1),
            declaredBound(posAcc, corner & 4 ? posAcc.max : posAcc.min, 2)
          ));
        }
      }
    }
    if (!unmeasured.size && ![...rawMin, ...rawMax].every(Number.isFinite)) {
      unmeasured.add('This model declares positions that are not numbers.');
      rawPositions = null;
    }

    const reasons = [...unmeasured];
    const analysis = rawPositions ? analyzeTriangleSoup(rawPositions) : {
      triangles,
      uniqueVertices: null,
      rawMin: reasons.length ? null : rawMin,
      rawMax: reasons.length ? null : rawMax,
      surfaceArea: null,
      topologyChecked: false,
      watertight: false,
      shells: null,
      openEdges: null,
      nonManifoldEdges: null,
      zeroAreaTriangles: 0,
      rawVolume: null,
    };
    const animations = Array.isArray(doc.animations) ? doc.animations.length : 0;
    const notes = reasons.length ? reasons.slice() : buildTopologyNotes(analysis, compressed);
    if (!reasons.length && !rawPositions && !compressed) {
      notes.unshift('With more than ' + count(limits.maxTriangles) + ' triangles, the dimensions come from the bounds declared in the file.');
    }
    if (!reasons.length && animations) notes.push('The model is animated: these numbers describe it at rest.');

    return Object.assign({
      format: 'GLB',
      formatId: 'glb',
      name: name || 'model.glb',
      bytes: buf.byteLength,
      defaultUnit: 'm',
      unitFixed: true,
      upAxis: 'y',
      unitNote: 'glTF and GLB files are in meters by definition.',
      rawPositions,
      glbBuffer: buf,
      analysis,
      materialGroups: null,
      vertexColors: null,
      materialsCount: Array.isArray(doc.materials) ? doc.materials.length : 0,
      imagesCount: Array.isArray(doc.images) ? doc.images.length : 0,
      animationsCount: animations,
      compressed,
      unmeasured: reasons,
      notes,
    }, overrides || {});
  }

  function buildTopologyNotes(analysis, compressed) {
    const notes = [];
    if (compressed) {
      notes.push('The mesh is compressed (Draco or Meshopt): it shows in 3D, and its dimensions come from the bounds declared in the file. Volume, printer check and STL export need an uncompressed GLB.');
    } else if (!analysis.topologyChecked) {
      notes.push('With more than 2 million triangles, open edges and volume are not checked.');
    } else if (analysis.watertight) {
      notes.push(analysis.shells > 1
        ? 'Every edge joins two triangles, in ' + count(analysis.shells) + ' separate shells. Their volumes are added up: where shells overlap, that part counts twice. Overlaps are not checked.'
        : 'Every edge joins two triangles, so the surface is closed. Whether it crosses itself is not checked.');
    } else if (analysis.openEdges === 0 && analysis.nonManifoldEdges === 0) {
      notes.push('The triangles close on themselves without enclosing any space, so there is no volume to print.');
    } else {
      const parts = [];
      if (analysis.openEdges > 0) parts.push(count(analysis.openEdges) + ' open edge' + (analysis.openEdges === 1 ? '' : 's'));
      if (analysis.nonManifoldEdges > 0) parts.push(count(analysis.nonManifoldEdges) + ' edge' + (analysis.nonManifoldEdges === 1 ? '' : 's') + ' shared by more than two triangles or facing the wrong way');
      notes.push('Not a closed surface (' + parts.join(', ') + '): a slicer may repair it or warn, and no volume can be given.');
    }
    return notes;
  }

  // ─── ZIP Reader (STORE & DEFLATE via DecompressionStream / injected inflate) ─

  function findEocd(bytes) {
    const minOff = Math.max(0, bytes.length - 65557);
    for (let i = bytes.length - 22; i >= minOff; i--) {
      if (bytes[i] === 0x50 && bytes[i + 1] === 0x4b && bytes[i + 2] === 0x05 && bytes[i + 3] === 0x06) {
        return i;
      }
    }
    return -1;
  }

  async function inflateRawBytes(compressed, declaredSize, inflateRawFn) {
    let out;
    if (typeof inflateRawFn === 'function') {
      const inflated = await inflateRawFn(compressed);
      out = inflated instanceof Uint8Array ? inflated : new Uint8Array(inflated);
    } else {
      if (typeof DecompressionStream !== 'function') {
        throw toolError('This browser cannot unpack ZIP and 3MF files. Update it, or open an STL or GLB instead.');
      }
      out = new Uint8Array(declaredSize);
      let total = 0;
      const ds = new DecompressionStream('deflate-raw');
      const writer = ds.writable.getWriter();
      const written = writer.write(compressed).then(() => writer.close());
      written.catch(() => {}); // the reader below reports the failure
      const reader = ds.readable.getReader();
      try {
        for (let step; !(step = await reader.read()).done;) {
          // Counted as it comes out: nothing past the declared size is ever kept.
          if (total + step.value.byteLength > declaredSize) throw toolError(DAMAGED);
          out.set(step.value, total);
          total += step.value.byteLength;
        }
        await written;
      } catch (err) {
        reader.cancel().catch(() => {});
        throw err && err.forVisitor ? err : toolError(DAMAGED);
      }
      if (total !== declaredSize) throw toolError(DAMAGED);
    }
    if (out.byteLength !== declaredSize) throw toolError(DAMAGED);
    return out;
  }

  /**
   * Read an archive's table of contents, and unpack entries only when asked. Every read counts
   * against one budget for the whole archive.
   */
  function openZip(buffer, options) {
    const buf = toArrayBuffer(buffer);
    const bytes = new Uint8Array(buf);
    const view = new DataView(buf);
    const eocd = findEocd(bytes);
    if (eocd < 0) throw toolError(bytes[0] === 0x50 && bytes[1] === 0x4b ? INCOMPLETE : notA(options && options.kind || 'zip'));
    let entryCount = view.getUint16(eocd + 10, true);
    let cdSize = view.getUint32(eocd + 12, true);
    let cdOffset = view.getUint32(eocd + 16, true);
    // Some apps, OrcaSlicer's own calibration files among them, write 64-bit sizes whatever the size.
    const wide = at => view.getUint32(at, true) + view.getUint32(at + 4, true) * 2 ** 32;
    if (entryCount === 0xffff || cdSize === 0xffffffff || cdOffset === 0xffffffff) {
      const locator = eocd - 20;
      const end64 = locator >= 0 && view.getUint32(locator, true) === 0x07064b50 ? wide(locator + 8) : -1;
      if (end64 < 0 || end64 + 56 > locator || view.getUint32(end64, true) !== 0x06064b50) throw toolError(DAMAGED);
      entryCount = wide(end64 + 32);
      cdSize = wide(end64 + 40);
      cdOffset = wide(end64 + 48);
    }
    if (entryCount > MAX_ZIP_ENTRIES) throw toolError('This archive holds more than ' + count(MAX_ZIP_ENTRIES) + ' files, the most this page opens. Unpack it, then open the model itself.');
    if (cdOffset + cdSize > eocd) throw toolError(DAMAGED);

    const inflateRawFn = options && options.inflateRaw;
    const maxUnpacked = Math.min(MAX_ZIP_BYTES, limitsOf(options).maxFileBytes);
    const table = new Map();
    let at = cdOffset;
    for (let i = 0; i < entryCount; i++) {
      if (at + 46 > eocd || view.getUint32(at, true) !== 0x02014b50) {
        throw toolError(DAMAGED);
      }
      const nameLen = view.getUint16(at + 28, true);
      const extraLen = view.getUint16(at + 30, true);
      const next = at + 46 + nameLen + extraLen + view.getUint16(at + 32, true);
      if (next > eocd) throw toolError(DAMAGED);
      const entryName = decodeText(bytes.subarray(at + 46, at + 46 + nameLen)).replace(/\\/g, '/').replace(/^\.?\//, '');
      if (entryName && !entryName.endsWith('/') && !entryName.startsWith('__MACOSX/')) {
        const entry = {
          flags: view.getUint16(at + 8, true),
          method: view.getUint16(at + 10, true),
          size: view.getUint32(at + 24, true),
          compSize: view.getUint32(at + 20, true),
          localOff: view.getUint32(at + 42, true),
        };
        // The 64-bit values stand in this order, each only when its short field is full.
        const long = ['size', 'compSize', 'localOff'].filter(key => entry[key] === 0xffffffff);
        const extraEnd = at + 46 + nameLen + extraLen;
        for (let field = at + 46 + nameLen; long.length && field + 4 <= extraEnd;) {
          const end = field + 4 + view.getUint16(field + 2, true);
          if (view.getUint16(field, true) === 1) {
            for (let v = field + 4; long.length && v + 8 <= Math.min(end, extraEnd); v += 8) entry[long.shift()] = wide(v);
            break;
          }
          field = end;
        }
        if (long.length) throw toolError(DAMAGED);
        table.set(entryName, entry);
      }
      at = next;
    }

    let unpacked = 0;
    async function read(name) {
      const entry = table.get(name);
      if (!entry) return null;
      if (entry.flags & 1) throw toolError('This archive is locked with a password. Unpack it, then open the model itself.');
      if (unpacked + entry.size > maxUnpacked) {
        throw toolError('This ZIP or 3MF file unpacks to more than ' + Math.round(maxUnpacked / 1048576) + ' MB, the most this page opens' + (maxUnpacked < MAX_ZIP_BYTES ? ' on a phone.' : '.'));
      }
      if (entry.localOff + 30 > cdOffset || view.getUint32(entry.localOff, true) !== 0x04034b50) {
        throw toolError(DAMAGED);
      }
      const dataStart = entry.localOff + 30 + view.getUint16(entry.localOff + 26, true) + view.getUint16(entry.localOff + 28, true);
      const dataEnd = dataStart + entry.compSize;
      if (dataEnd > cdOffset) throw toolError(DAMAGED);
      const packed = bytes.subarray(dataStart, dataEnd);
      unpacked += entry.size;
      if (entry.method === 0) {
        if (entry.compSize !== entry.size) throw toolError(DAMAGED);
        return packed.slice();
      }
      if (entry.method === 8) {
        return inflateRawBytes(packed, entry.size, inflateRawFn);
      }
      throw toolError('This archive is packed in a way this page does not read. Unpack it, then open the model itself.');
    }
    return { names: [...table.keys()], read };
  }

  async function extractZipEntries(buffer, options) {
    const zip = openZip(buffer, options);
    const filterFn = options && options.filter;
    const entries = new Map();
    for (const name of zip.names) {
      if (!filterFn || filterFn(name)) entries.set(name, await zip.read(name));
    }
    return entries;
  }

  // ─── 3MF Reader ─────────────────────────────────────────────────────────────

  const isThreeMfPart = name => /^3d\/.*\.model$/i.test(name);

  // The unit names of the 3MF core specification, as keys of UNIT_TO_MM.
  const THREEMF_UNITS = { micron: 'um', millimeter: 'mm', centimeter: 'cm', inch: 'in', foot: 'ft', meter: 'm' };
  const MAX_THREEMF_COLORS = 64;
  const NO_COLOR = -1;

  /**
   * Walk an XML part tag by tag: onTag(name, attributes, closing), prefixes dropped. No entity,
   * no DTD, no recursion: a 3MF model part needs none of them.
   */
  function eachXmlTag(text, onTag) {
    let at = 0;
    while ((at = text.indexOf('<', at)) >= 0) {
      const c = text.charCodeAt(at + 1);
      if (c === 63) { // <?xml … ?>
        at = text.indexOf('?>', at);
      } else if (text.startsWith('<!--', at)) {
        at = text.indexOf('-->', at + 4);
      } else if (text.startsWith('<![CDATA[', at)) {
        at = text.indexOf(']]>', at);
      } else if (c === 33) {
        throw toolError('This 3MF declares its own document type, which the format does not allow.');
      } else {
        let end = at + 1;
        let quote = 0;
        for (; end < text.length; end++) {
          const k = text.charCodeAt(end);
          if (quote) { if (k === quote) quote = 0; } else if (k === 34 || k === 39) quote = k; else if (k === 62) break;
        }
        if (end >= text.length) at = -1;
        else {
          const closing = c === 47;
          let nameEnd = at + 1 + (closing ? 1 : 0);
          let nameStart = nameEnd;
          for (; nameEnd < end; nameEnd++) {
            const k = text.charCodeAt(nameEnd);
            if (k === 58) nameStart = nameEnd + 1;
            else if (k === 32 || k === 47 || k === 9 || k === 10 || k === 13) break;
          }
          onTag(text.slice(nameStart, nameEnd), closing ? '' : text.slice(nameEnd, end), closing);
          at = end;
          continue;
        }
      }
      if (at < 0) throw toolError(DAMAGED);
    }
  }

  function xmlAttributes(source) {
    const out = {};
    const re = /([^\s=:/]+)\s*=\s*(?:"([^"]*)"|'([^']*)')/g;
    for (let m; (m = re.exec(source));) out[m[1]] = m[2] !== undefined ? m[2] : m[3];
    return out;
  }

  const IDENTITY_3X4 = [1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0];

  function threeMfTransform(value) {
    if (value === undefined) return IDENTITY_3X4;
    const m = value.trim().split(/\s+/).map(Number);
    if (m.length !== 12 || !m.every(Number.isFinite)) throw toolError(DAMAGED);
    return m;
  }

  /** Row vectors, as 3MF writes them: the result applies `a` first, then `b`. */
  function composeThreeMf(a, b) {
    const out = new Array(12);
    for (let row = 0; row < 4; row++) {
      for (let col = 0; col < 3; col++) {
        out[row * 3 + col] = a[row * 3] * b[col] + a[row * 3 + 1] * b[3 + col] + a[row * 3 + 2] * b[6 + col] + (row === 3 ? b[9 + col] : 0);
      }
    }
    return out;
  }

  function srgbToLinear(value) {
    return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
  }

  /** `#RRGGBB` or `#RRGGBBAA`, in the linear space glTF colors are defined in. */
  function threeMfColor(value) {
    const m = /^#?([0-9a-f]{2})([0-9a-f]{2})([0-9a-f]{2})([0-9a-f]{2})?$/i.exec(String(value || '').trim());
    if (!m) return null;
    const channel = hex => srgbToLinear(parseInt(hex, 16) / 255);
    return { color: [channel(m[1]), channel(m[2]), channel(m[3])], alpha: m[4] ? parseInt(m[4], 16) / 255 : 1 };
  }

  /** One `.model` part: its objects with their triangles and colors, its components, its build items. */
  function readThreeMfPart(text, partName, palette, limits) {
    const part = { unit: 'millimeter', objects: new Map(), items: [], requires: [], prefixes: {}, unread: false };
    const colorGroups = new Map();
    let colorGroup = null;
    let object = null;
    let triangles = 0;
    // Bambu Studio and OrcaSlicer write paint_color on a painted triangle, PrusaSlicer mmu_segmentation.
    const painted = text.includes('paint_color') || text.includes('mmu_segmentation');
    const partPath = value => value === undefined ? partName : value.replace(/^\//, '');
    const quick = {
      vertex: /^\s+x="([^"]*)"\s+y="([^"]*)"\s+z="([^"]*)"/,
      triangle: /^\s+v1="([^"]*)"\s+v2="([^"]*)"\s+v3="([^"]*)"/,
    };
    const three = (tag, source, a, b, c) => {
      const m = quick[tag].exec(source);
      if (m) return [Number(m[1]), Number(m[2]), Number(m[3])];
      const attrs = xmlAttributes(source);
      return [Number(attrs[a]), Number(attrs[b]), Number(attrs[c])];
    };
    const colorAt = (group, index) => {
      const colors = colorGroups.get(group);
      return (colors && colors[Number(index) || 0]) ?? NO_COLOR;
    };
    const addColor = (value) => {
      if (!colorGroup) return;
      const read = threeMfColor(value);
      const key = String(value).toUpperCase();
      if (read && !palette.has(key)) palette.set(key, Object.assign({ index: palette.size, name: key }, read));
      colorGroup.push(read ? palette.get(key).index : NO_COLOR);
    };

    eachXmlTag(text, (tag, source, closing) => {
      if (closing) {
        if (tag === 'object') object = null;
        else if (tag === 'basematerials' || tag === 'colorgroup') colorGroup = null;
        return;
      }
      if (tag === 'vertex') {
        if (!object) return;
        const p = three('vertex', source, 'x', 'y', 'z');
        if (!Number.isFinite(p[0]) || !Number.isFinite(p[1]) || !Number.isFinite(p[2])) throw toolError(DAMAGED);
        object.points.push3(p[0], p[1], p[2]);
      } else if (tag === 'triangle') {
        if (!object) return;
        const t = three('triangle', source, 'v1', 'v2', 'v3');
        const total = object.points.length / 3;
        for (const i of t) {
          if (!Number.isInteger(i) || i < 0 || i >= total) throw toolError(DAMAGED);
        }
        checkTriangleBudget(++triangles, limits);
        object.corners.push3(t[0], t[1], t[2]);
        let color = object.color;
        const own = /\sp1\s*=\s*["'](\d+)["']/.exec(source);
        if (own) {
          const group = /\spid\s*=\s*["'](\d+)["']/.exec(source);
          color = colorAt(group ? group[1] : object.pid, own[1]);
          if (color === NO_COLOR) color = object.color;
        }
        // Colors are listed from the first triangle that differs from its object.
        if (color !== object.color && !object.colors) object.colors = new Array(object.corners.length / 3 - 1).fill(object.color);
        if (object.colors) object.colors.push(color);
        const paint = painted && /\s(?:paint_color|(?:[\w.-]+:)?mmu_segmentation)\s*=\s*["']([0-9a-f]+)["']/i.exec(source);
        if (paint) {
          if (!object.paint) object.paint = new Map();
          object.paint.set(object.corners.length / 3 - 1, paint[1]);
        }
      } else if (tag === 'object') {
        const attrs = xmlAttributes(source);
        object = {
          points: new FloatList(1024), corners: new FloatList(1024), components: [],
          pid: attrs.pid, color: attrs.pid === undefined ? NO_COLOR : colorAt(attrs.pid, attrs.pindex), colors: null, paint: null,
        };
        part.objects.set(attrs.id, object);
        if (/\/\s*$/.test(source)) object = null;
      } else if (tag === 'component' && object) {
        const attrs = xmlAttributes(source);
        object.components.push({ part: partPath(attrs.path), id: attrs.objectid, transform: threeMfTransform(attrs.transform) });
        if (object.components.length > MAX_PART_INSTANCES) throw toolError(TOO_MANY_PARTS);
      } else if (tag === 'item') {
        const attrs = xmlAttributes(source);
        part.items.push({ part: partPath(attrs.path), id: attrs.objectid, transform: threeMfTransform(attrs.transform), printable: attrs.printable !== '0' });
        if (part.items.length > MAX_PART_INSTANCES) throw toolError(TOO_MANY_PARTS);
      } else if (tag === 'basematerials' || tag === 'colorgroup') {
        colorGroup = [];
        colorGroups.set(xmlAttributes(source).id, colorGroup);
      } else if (tag === 'base') {
        addColor(xmlAttributes(source).displaycolor);
      } else if (tag === 'color') {
        addColor(xmlAttributes(source).color);
      } else if (tag === 'model') {
        const attrs = xmlAttributes(source);
        const unit = String(attrs.unit || 'millimeter').toLowerCase();
        if (!Object.hasOwn(THREEMF_UNITS, unit)) throw toolError('This 3MF uses an unknown unit (' + unit.slice(0, 40) + ').');
        part.unit = unit;
        for (const m of source.matchAll(/\bxmlns:([\w.-]+)\s*=\s*["']([^"']*)["']/g)) part.prefixes[m[1]] = m[2];
        part.requires = String(attrs.requiredextensions || '').split(/\s+/).filter(Boolean);
      } else if (/^(beamlattice|displacementmesh|slicestack|booleanshape|levelset)$/.test(tag)) {
        part.unread = true;
      }
    });
    return part;
  }

  const TOO_MANY_PARTS = 'This 3MF repeats its parts too many times to open here.';

  /** A name as its author typed it: the XML entities undone. */
  function xmlText(value) {
    const named = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'" };
    return String(value).replace(/&(?:#(\d{1,7})|#x([0-9a-f]{1,6})|(amp|lt|gt|quot|apos));/gi, (whole, dec, hex, name) => {
      if (name) return named[name.toLowerCase()];
      const code = dec ? Number(dec) : parseInt(hex, 16);
      return code > 31 && code <= 0x10ffff ? String.fromCodePoint(code) : ' ';
    }).trim();
  }

  // What a slicer does with one part of an object. Modifiers and support painting change how the
  // part is printed, not its shape; a negative volume is cut out of it.
  const partKind = value => /^(?:normal_part|modelpart)$/i.test(value || 'normal_part') ? 'shape'
    : /^negative/i.test(value) ? 'cut' : 'helper';

  /**
   * What Bambu Studio, OrcaSlicer and PrusaSlicer write next to the shapes: the name, filament and
   * kind of every part, the plates and who stands on them, and the filament colors.
   */
  async function readSlicerProject(zip, byLower) {
    const project = { objects: new Map(), plates: [], filaments: [], changesByHeight: false, unread: false };
    const names = [...byLower.keys()];
    const textOf = async (name) => (byLower.has(name) ? decodeText(await zip.read(byLower.get(name))) : '');
    const add = (id) => {
      const object = { name: '', filament: 0, parts: [], ranges: [] };
      project.objects.set(id, object);
      return object;
    };
    try {
      let object = null;
      let part = null;
      let plate = null;
      let instance = null;
      const bambu = await textOf('metadata/model_settings.config');
      if (bambu) {
        eachXmlTag(bambu, (tag, source, closing) => {
          if (closing) {
            if (tag === 'object') object = null;
            else if (tag === 'part') part = null;
            else if (tag === 'plate') plate = null;
            else if (tag === 'model_instance') {
              if (plate && instance) plate.holds.add(instance.object_id + '/' + (instance.instance_id || 0));
              instance = null;
            }
            return;
          }
          if (tag === 'plate') {
            plate = { number: project.plates.length + 1, name: '', holds: new Set() };
            project.plates.push(plate);
          } else if (tag === 'model_instance') {
            instance = {};
          } else if (tag === 'object') {
            object = add(xmlAttributes(source).id);
          } else if (tag === 'part' && object) {
            const attrs = xmlAttributes(source);
            part = { id: attrs.id, name: '', filament: 0, kind: partKind(attrs.subtype) };
            object.parts.push(part);
          } else if (tag === 'metadata') {
            const { key, value } = xmlAttributes(source);
            if (value === undefined) return;
            if (instance) instance[key] = value;
            else if (plate) {
              if (key === 'plater_id') plate.number = Number(value) || plate.number;
              else if (key === 'plater_name') plate.name = xmlText(value);
            } else if (object) {
              const target = part || object;
              if (key === 'name') target.name = xmlText(value);
              else if (key === 'extruder') target.filament = Number(value) || 0;
            }
          }
        });
      }
      // PrusaSlicer keeps the parts of an object in one mesh, as ranges of triangles.
      const prusa = names.find(name => /^metadata\/(?:slic3r|prusa|superslicer)\w*_model\.config$/.test(name));
      if (prusa) {
        let volume = null;
        eachXmlTag(await textOf(prusa), (tag, source, closing) => {
          if (closing) {
            if (tag === 'object') object = null;
            else if (tag === 'volume') volume = null;
            return;
          }
          const attrs = xmlAttributes(source);
          if (tag === 'object') object = add(attrs.id);
          else if (tag === 'volume' && object) {
            volume = { first: Number(attrs.firstid), last: Number(attrs.lastid), filament: 0, kind: 'shape' };
            object.ranges.push(volume);
          } else if (tag === 'metadata' && object && attrs.value !== undefined) {
            if (attrs.key === 'extruder') (volume || object).filament = Number(attrs.value) || 0;
            else if (attrs.key === 'name' && !volume) object.name = xmlText(attrs.value);
            else if (attrs.key === 'volume_type' && volume) volume.kind = partKind(attrs.value);
            else if (attrs.key === 'modifier' && attrs.value === '1' && volume) volume.kind = 'helper';
          }
        });
      }
    } catch (_) {
      project.unread = true; // without it, a cut-out would be taken for a part
    }
    try {
      const settings = await textOf('metadata/project_settings.config');
      if (settings) {
        const colors = JSON.parse(settings).filament_colour;
        if (Array.isArray(colors)) project.filaments = colors;
      } else {
        const config = await textOf('metadata/slic3r_pe.config');
        const line = key => ((new RegExp('^; ' + key + ' = (.*)$', 'm').exec(config) || [])[1] || '').split(';').map(c => c.trim());
        const own = line('extruder_colour');
        project.filaments = line('filament_colour').map((c, i) => own[i] || c);
        if (!project.filaments.some(Boolean)) project.filaments = [];
      }
    } catch (_) { /* Colors only: the shape does not depend on them. */ }
    const byHeight = names.find(name => /^metadata\/\w*custom_gcode_per_\w+\.xml$/.test(name));
    if (byHeight) project.changesByHeight = /<(?:layer|code)\b[^>]*\stype="[02]"/.test(await textOf(byHeight));
    return project;
  }

  /**
   * Cut one painted triangle along its colors. The code is a tree, one hexadecimal digit a node,
   * last digit first: the low two bits say how many sides are split, the high two which filament a
   * leaf uses, or which corner the split starts from. Calls leaf(triangle, filament), 0 for unpainted.
   */
  function cutPaintedTriangle(code, a, b, c, leaf) {
    let at = code.length;
    let nodes = 0;
    const next = () => (at > 0 ? parseInt(code[--at], 16) : 0);
    const middle = (p, q) => [(p[0] + q[0]) / 2, (p[1] + q[1]) / 2, (p[2] + q[2]) / 2];
    (function walk(t, depth) {
      if (depth > 24 || ++nodes > 200000) throw toolError(DAMAGED);
      const node = next();
      const sides = node & 3;
      const high = node >> 2;
      if (!sides) { leaf(t, high === 3 ? 3 + next() : high); return; }
      const p = t[high % 3], q = t[(high + 1) % 3], r = t[(high + 2) % 3];
      const pq = middle(p, q), qr = middle(q, r), rp = middle(r, p);
      const children = sides === 1 ? [[p, q, qr], [qr, r, p]]
        : sides === 2 ? [[p, pq, rp], [pq, q, rp], [q, r, rp]]
        : [[p, pq, rp], [pq, q, qr], [qr, r, rp], [pq, qr, rp]];
      for (let i = children.length - 1; i >= 0; i--) walk(children[i], depth + 1);
    })([a, b, c], 0);
  }

  /** A part turned on the plate, to save room, stands straight again: [transform, degrees undone]. */
  function straightened(m) {
    const upright = Math.abs(m[2]) + Math.abs(m[5]) + Math.abs(m[6]) + Math.abs(m[7]) < 1e-5;
    const angle = Math.atan2(m[1], m[0]);
    const degrees = angle * 180 / Math.PI;
    if (!upright || Math.abs(degrees - Math.round(degrees / 90) * 90) < 0.05) return [m, 0];
    const cos = Math.cos(angle), sin = Math.sin(angle);
    return [composeThreeMf(m, [cos, -sin, 0, sin, cos, 0, 0, 0, 1, 0, 0, 0]), degrees];
  }

  const MAX_LISTED_PARTS = 500;

  /**
   * Read a 3MF package: every triangle in place, in the file's own unit and Z-up axes, with one
   * color per triangle. A slicer project is read plate by plate, or part by part: `choices` lists
   * them, `selected` is the one returned. `painted` is the same shape cut along the colors painted
   * on it, for the eye and for GLB: `positions` stays the author's mesh. `unmeasured` lists what
   * stands between this page and the whole printed shape. Components are counted before they are
   * expanded, so a small file cannot ask for more than the budget.
   */
  async function readThreeMf(zip, limits, wanted) {
    const byLower = new Map(zip.names.map(n => [n.toLowerCase(), n]));
    const rootName = byLower.get('3d/3dmodel.model') || zip.names.find(isThreeMfPart);
    if (!rootName) throw toolError('This 3MF file holds no 3D model.');
    const palette = new Map();
    const parts = new Map();
    const unmeasured = new Set();
    const notes = [];

    async function readPart(name) {
      const key = name.toLowerCase();
      if (parts.has(key)) return null;
      const real = byLower.get(key);
      const part = real ? readThreeMfPart(decodeText(await zip.read(real)), name, palette, limits) : null;
      parts.set(key, part);
      return part;
    }
    const root = await readPart(rootName);
    const queue = [root];
    for (let part; (part = queue.pop());) {
      for (const ref of [...part.items, ...[...part.objects.values()].flatMap(o => o.components)]) {
        const found = await readPart(ref.part);
        if (found) queue.push(found);
      }
    }
    const known = [...parts.values()].filter(Boolean);
    if (!known.some(part => part.objects.size)) {
      throw toolError(zip.names.some(n => /\.gcode$/i.test(n))
        ? 'This 3MF holds a sliced print (G-code), not a 3D model. Open the project file, or export the part as STL from the slicer.'
        : 'This 3MF file holds no 3D object.');
    }
    const project = await readSlicerProject(zip, byLower);

    // Add up what the file draws once every component is expanded: per object, once.
    const totals = new Map();
    const objectOf = ref => {
      const part = parts.get(ref.part.toLowerCase());
      return part ? part.objects.get(ref.id) : undefined;
    };
    function total(ref, depth) {
      const object = objectOf(ref);
      if (!object) {
        unmeasured.add('This 3MF refers to a part that is not in the file.');
        return { triangles: 0, instances: 0 };
      }
      const done = totals.get(object);
      if (done === 'open') throw toolError(DAMAGED);
      if (done) return done;
      if (depth > MAX_COMPONENT_DEPTH) throw toolError('This 3MF nests its parts too deeply to open here.');
      totals.set(object, 'open');
      const sum = { triangles: object.corners.length / 3, instances: 1 };
      for (const child of object.components) {
        const inside = total(child, depth + 1);
        sum.triangles += inside.triangles;
        sum.instances += inside.instances;
      }
      totals.set(object, sum);
      return sum;
    }
    const items = root.items.length ? root.items
      : [...root.objects.keys()].map(id => ({ part: rootName, id, transform: IDENTITY_3X4, printable: true }));
    const copies = new Map();
    let triangles = 0;
    let instances = 0;
    for (const item of items) {
      const sum = total(item, 0);
      item.triangles = sum.triangles;
      item.copy = copies.get(item.id) || 0; // how the slicers number the copies of an object
      copies.set(item.id, item.copy + 1);
      triangles += sum.triangles;
      instances += sum.instances;
    }
    if (instances > MAX_PART_INSTANCES) throw toolError(TOO_MANY_PARTS);
    const unread = known.some(part => part.unread);
    if (!triangles) {
      throw toolError(unread
        ? 'This 3MF is a lattice or another shape that is not made of triangles, which this page does not draw.'
        : 'This 3MF file holds no triangles.');
    }

    if (unread) unmeasured.add('Part of this 3MF is a lattice or another shape that is not made of triangles, which this page does not draw.');
    if (!root.items.length && root.objects.size > 1) unmeasured.add('This 3MF does not say where its parts go.');
    if (known.some(part => part.objects.size && part.unit !== root.unit)) unmeasured.add('The parts of this 3MF do not share one unit.');
    if (root.requires.some(prefix => !/\/(core|material|production)\//.test(root.prefixes[prefix] || ''))) {
      unmeasured.add('This 3MF needs an extension this page does not read.');
    }
    if (project.unread) unmeasured.add('The slicer settings in this 3MF cannot be read, so a cut-out could pass for a part.');
    if (project.changesByHeight) notes.push('This project also changes filament at some heights. Those changes are not shown.');

    // What there is to look at: each plate, then each of its parts alone.
    const solid = items.filter(item => item.triangles);
    const printed = solid.filter(item => item.printable);
    const kept = printed.length ? printed : solid;
    if (kept.length < solid.length) {
      const left = solid.length - kept.length;
      notes.push(left === 1 ? 'One part is marked as not printed, and left out.' : count(left) + ' parts are marked as not printed, and left out.');
    }
    const plates = project.plates.map(plate => ({
      name: 'Plate ' + plate.number + (plate.name ? ': ' + plate.name : ''),
      items: kept.filter(item => plate.holds.has(item.id + '/' + item.copy)),
    })).filter(plate => plate.items.length);
    const onPlates = new Set(plates.flatMap(plate => plate.items));
    const loose = kept.filter(item => !onPlates.has(item));
    if (loose.length) plates.push({ name: 'Not on a plate', items: loose });

    const settingsOf = item => (item.part === rootName ? project.objects.get(item.id) : undefined);
    const partNames = new Map();
    const taken = new Set();
    for (const item of kept) {
      const id = item.part + '#' + item.id;
      if (partNames.has(id)) continue;
      const settings = settingsOf(item);
      const base = (settings && settings.name) || 'Part ' + (partNames.size + 1);
      let name = base;
      for (let n = 2; taken.has(name); n++) name = base + ' (' + n + ')';
      taken.add(name);
      partNames.set(id, name);
    }
    const nameOf = item => partNames.get(item.part + '#' + item.id);
    const choices = [];
    plates.forEach((plate, p) => {
      const distinct = new Map();
      for (const item of plate.items) distinct.set(nameOf(item), (distinct.get(nameOf(item)) || []).concat(item));
      const group = plates.length > 1 ? plate.name : '';
      const alone = plate.items.length === 1;
      choices.push({
        key: 'plate-' + p, group, items: plate.items, alone,
        label: alone ? nameOf(plate.items[0])
          : group ? group + ' · ' + (plate.items.length === 2 ? 'both parts' : 'all ' + count(plate.items.length) + ' parts')
          : plate.items.length === 2 ? 'Both parts together' : 'All ' + count(plate.items.length) + ' parts together',
        saveAs: alone ? nameOf(plate.items[0]) : group,
      });
      if (alone || partNames.size > MAX_LISTED_PARTS) return;
      let n = 0;
      for (const [name, same] of distinct) {
        choices.push({ key: 'plate-' + p + '-part-' + n++, group, items: [same[0]], alone: true, label: name + (same.length > 1 ? ' (' + count(same.length) + ' copies)' : ''), saveAs: name });
      }
    });
    const weigh = choice => choice.items.reduce((sum, item) => sum + item.triangles, 0);
    const chosen = choices.find(choice => choice.key === wanted) || choices.find(choice => weigh(choice) <= limits.maxTriangles) || choices[0];
    checkTriangleBudget(weigh(chosen), limits);

    const filament = (number) => {
      const read = threeMfColor(String(project.filaments[(number || 1) - 1] || '').slice(0, 7));
      if (!read) return NO_COLOR;
      const key = String(project.filaments[(number || 1) - 1]).slice(0, 7).toUpperCase();
      if (!palette.has(key)) palette.set(key, Object.assign({ index: palette.size, name: key }, read));
      return palette.get(key).index;
    };

    /** Every mesh of `choice` in its place, with the color and the ranges its slicer gives it. */
    function meshesOf(choice) {
      const out = { meshes: [], cut: false, turned: 0 };
      for (const item of choice.items) {
        const settings = settingsOf(item);
        let m = item.transform;
        if (choice.alone) [m, out.turned] = straightened(m);
        const stack = [{ ref: item, m, color: filament(settings && settings.filament), depth: 0 }];
        while (stack.length) {
          const { ref, m: at, color, depth } = stack.pop();
          const object = objectOf(ref);
          if (!object) continue;
          const listed = depth === 0 && settings ? settings.parts : [];
          const only = object.corners.length && listed.length === 1 && !object.components.length ? listed[0] : null;
          if (only && only.kind !== 'shape') { out.cut = out.cut || only.kind === 'cut'; continue; }
          if (object.corners.length) {
            const ranges = depth === 0 && settings && settings.ranges.length ? settings.ranges : null;
            if (ranges && ranges.some(range => range.kind === 'cut')) out.cut = true;
            out.meshes.push({ object, m: at, color: only && only.filament ? filament(only.filament) : color, ranges });
          }
          const oneOfEach = new Set(object.components.map(child => child.id)).size === object.components.length;
          object.components.forEach((child, i) => {
            const part = listed.length ? (oneOfEach ? listed.find(p => p.id === child.id) : listed[i]) : null;
            if (part && part.kind !== 'shape') { out.cut = out.cut || part.kind === 'cut'; return; }
            stack.push({ ref: child, m: composeThreeMf(child.transform, at), color: part && part.filament ? filament(part.filament) : color, depth: depth + 1 });
          });
        }
      }
      return out;
    }

    /** emit(color, triangle index) for every printed triangle of a mesh. */
    function eachShown(mesh, emit) {
      const { object, ranges } = mesh;
      const n = object.corners.length / 3;
      let range = null;
      for (let t = 0; t < n; t++) {
        let color = object.colors ? object.colors[t] : object.color;
        if (ranges) {
          if (!range || t < range.first || t > range.last) range = ranges.find(r => t >= r.first && t <= r.last) || null;
          if (range && range.kind !== 'shape') continue;
          if (color === NO_COLOR && range && range.filament) color = filament(range.filament);
        }
        emit(color === NO_COLOR ? mesh.color : color, t);
      }
    }

    /** What the list says of a choice: its size when it has one, and its colors, the most used first. */
    function summaryOf(choice) {
      const min = [Infinity, Infinity, Infinity];
      const max = [-Infinity, -Infinity, -Infinity];
      const { meshes, cut } = meshesOf(choice);
      const uses = new Map();
      for (const mesh of meshes) {
        const { points: { data }, corners, paint } = mesh.object;
        const m = mesh.m;
        eachShown(mesh, (color, t) => {
          uses.set(color, (uses.get(color) || 0) + 1);
          const code = paint && project.filaments.length ? paint.get(t) : undefined;
          if (code !== undefined) {
            const flat = [0, 0, 0];
            cutPaintedTriangle(code, flat, flat, flat, (_, slot) => { if (slot) uses.set(filament(slot), uses.get(filament(slot)) || 0); });
          }
          for (let k = 0; k < 3; k++) {
            const v = corners.data[t * 3 + k] * 3;
            for (let axis = 0; axis < 3; axis++) {
              const value = data[v] * m[axis] + data[v + 1] * m[3 + axis] + data[v + 2] * m[6 + axis];
              const placed = value + m[9 + axis];
              if (placed < min[axis]) min[axis] = placed;
              if (placed > max[axis]) max[axis] = placed;
            }
          }
        });
      }
      const swatches = [...palette.values()];
      return {
        size: choice.alone && !cut && partsAreSure && max[0] >= min[0] ? max.map((value, axis) => value - min[axis]) : null,
        colors: [...uses].sort((a, b) => b[1] - a[1]).map(([color]) => swatches[color]).filter(Boolean).map(swatch => swatch.name).slice(0, 8),
      };
    }

    const shown = meshesOf(chosen);
    const partsAreSure = !unmeasured.size;
    if (shown.cut) unmeasured.add('The slicer cuts a shape out of this part (a negative volume). This page shows the part without the cut.');

    /** One run of triangles per color, so each becomes one material. `painted` cuts along the paint. */
    function assemble(painted) {
      const perColor = new Map();
      const pieces = (mesh, emit) => eachShown(mesh, (color, t) => {
        const { points: { data }, corners, paint } = mesh.object;
        const code = painted && paint ? paint.get(t) : undefined;
        if (code === undefined) { emit(color, null, t); return; }
        const corner = k => { const v = corners.data[t * 3 + k] * 3; return [data[v], data[v + 1], data[v + 2]]; };
        cutPaintedTriangle(code, corner(0), corner(1), corner(2), (piece, slot) => {
          const paint = slot ? filament(slot) : NO_COLOR;
          emit(paint === NO_COLOR ? color : paint, piece, t);
        });
      });
      let sum = 0;
      for (const mesh of shown.meshes) {
        pieces(mesh, (color) => {
          perColor.set(color, (perColor.get(color) || 0) + 1);
          sum++;
        });
        if (painted && sum > limits.maxTriangles) return null;
      }
      const colored = perColor.size <= MAX_THREEMF_COLORS && (perColor.size > 1 || !perColor.has(NO_COLOR));
      const swatches = [...palette.values()];
      const groups = [];
      const cursor = new Map();
      let start = 0;
      if (colored) {
        for (const [color, n] of perColor) {
          const swatch = swatches[color];
          groups.push({ name: swatch ? swatch.name : 'Default', triStart: start, triCount: n, color: swatch ? swatch.color : [0.78, 0.80, 0.84], alpha: swatch ? swatch.alpha : 1 });
          cursor.set(color, start * 9);
          start += n;
        }
      }
      const positions = new Float32Array(sum * 9);
      let at = 0;
      for (const mesh of shown.meshes) {
        const { points: { data }, corners } = mesh.object;
        const m = mesh.m;
        const mirrored = m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6]) < 0;
        const order = mirrored ? [0, 2, 1] : [0, 1, 2];
        pieces(mesh, (color, piece, t) => {
          if (colored) at = cursor.get(color);
          for (const k of order) {
            const v = piece ? 0 : corners.data[t * 3 + k] * 3;
            const x = piece ? piece[k][0] : data[v], y = piece ? piece[k][1] : data[v + 1], z = piece ? piece[k][2] : data[v + 2];
            positions[at++] = x * m[0] + y * m[3] + z * m[6] + m[9];
            positions[at++] = x * m[1] + y * m[4] + z * m[7] + m[10];
            positions[at++] = x * m[2] + y * m[5] + z * m[8] + m[11];
          }
          if (colored) cursor.set(color, at);
        });
      }
      return { positions, materialGroups: colored ? groups : null };
    }

    const plain = assemble(false);
    if (!plain.positions.length) throw toolError('This 3MF file holds no printed shape.');
    let painted = null;
    if (project.filaments.length && shown.meshes.some(mesh => mesh.object.paint)) {
      painted = assemble(true);
      if (!painted) notes.push('The colors painted on this model are too fine to show here.');
    }
    if (chosen.items.length > 1 && !unmeasured.size) notes.push('This is the size of ' + count(chosen.items.length) + ' parts together, as they are laid out. Choose one part to measure it alone.');
    if (shown.turned && !unmeasured.size) notes.push('Measured straight, without the ' + Math.round(Math.abs(shown.turned)) + '° turn it has on the plate.');
    const lookAtAll = choices.length > 1 && triangles <= limits.maxTriangles;
    return {
      unit: root.unit,
      positions: plain.positions,
      materialGroups: plain.materialGroups,
      painted,
      unmeasured: [...unmeasured],
      notes,
      choices: choices.length > 1 ? choices.map(choice => Object.assign({ key: choice.key, group: choice.group, label: choice.label }, lookAtAll ? summaryOf(choice) : { size: null, colors: [] })) : null,
      selected: chosen.key,
      saveAs: choices.length > 1 ? chosen.saveAs : '',
    };
  }

  // ─── glTF Packing & Binary GLB Builder ──────────────────────────────────────

  function pad4(n) {
    return (n + 3) & ~3;
  }

  function decodeDataUri(uri) {
    const m = /^data:([^;,]*)((?:;[^;,]*)*?)(;base64)?,(.*)$/i.exec(uri);
    if (!m) throw toolError(DAMAGED);
    if (!m[3]) return new TextEncoder().encode(decodeURIComponent(m[4]));
    const bin = atob(m[4]);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  function detectImageMime(bytes, fallback) {
    if (bytes.length >= 4 && bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47) return 'image/png';
    if (bytes.length >= 2 && bytes[0] === 0xff && bytes[1] === 0xd8) return 'image/jpeg';
    if (bytes.length >= 4 && bytes[0] === 0x52 && bytes[1] === 0x49 && bytes[2] === 0x46 && bytes[3] === 0x46) return 'image/webp';
    if (bytes.length >= 4 && bytes[0] === 0xab && bytes[1] === 0x4b && bytes[2] === 0x54 && bytes[3] === 0x58) return 'image/ktx2';
    return fallback || 'image/png';
  }

  function encodeGlb(json, bin) {
    const jsonBytes = new TextEncoder().encode(JSON.stringify(json));
    const jsonLen = pad4(jsonBytes.length);
    const glb = new Uint8Array(20 + jsonLen + (bin.length ? 8 + bin.length : 0));
    const dv = new DataView(glb.buffer);
    dv.setUint32(0, 0x46546c67, true);
    dv.setUint32(4, 2, true);
    dv.setUint32(8, glb.length, true);
    dv.setUint32(12, jsonLen, true);
    dv.setUint32(16, 0x4e4f534a, true);
    glb.fill(0x20, 20, 20 + jsonLen);
    glb.set(jsonBytes, 20);
    if (bin.length) {
      dv.setUint32(20 + jsonLen, bin.length, true);
      dv.setUint32(24 + jsonLen, 0x004e4942, true);
      glb.set(bin, 28 + jsonLen);
    }
    return glb;
  }

  /**
   * Put every buffer and image of a glTF inside one GLB. `ownBin` is the binary chunk when the
   * document comes from a GLB that points to outside files. A file that resolveUri cannot give
   * is an error here, so the engine never has to ask the network for it.
   */
  async function packDocument(json, ownBin, resolveUri) {
    const buffers = Array.isArray(json.buffers) ? json.buffers : [];
    const images = Array.isArray(json.images) ? json.images : [];
    const imagesToPack = images.filter(img => img && typeof img.uri === 'string');
    const missing = [];

    const getBytes = async (uri) => {
      if (/^data:/i.test(uri)) return decodeDataUri(uri);
      const res = await resolveUri(uri);
      if (!res) { missing.push(uri); return new Uint8Array(0); }
      return res instanceof Uint8Array ? res : new Uint8Array(toArrayBuffer(res));
    };

    const bufferBytes = await Promise.all(buffers.map((b, i) => {
      if (b && typeof b.uri === 'string') return getBytes(b.uri);
      if (i === 0 && ownBin) return ownBin;
      throw toolError(DAMAGED);
    }));
    const imageBytes = await Promise.all(imagesToPack.map(img => getBytes(img.uri)));
    if (missing.length) {
      const names = missing.slice(0, 3).map(uri => '“' + String(uri).slice(0, 80) + '”').join(', ');
      throw toolError(
        'This model needs ' + (missing.length === 1 ? 'another file' : count(missing.length) + ' other files') + ' to open: ' + names +
        (missing.length > 3 ? '…' : '') + '. Choose ' + (missing.length === 1 ? 'it' : 'them') + ' together with the model, or use a single .glb with everything inside.'
      );
    }

    let total = 0;
    const place = bytes => { const at = total; total = pad4(total + bytes.length); return at; };
    const bufferOffsets = bufferBytes.map(place);
    const imageOffsets = imageBytes.map(place);
    const bin = new Uint8Array(total);
    bufferBytes.forEach((bytes, i) => bin.set(bytes, bufferOffsets[i]));
    imageBytes.forEach((bytes, i) => bin.set(bytes, imageOffsets[i]));

    json.bufferViews = json.bufferViews || [];
    json.bufferViews.forEach(view => {
      if (!view) return;
      const moved = item => {
        if (typeof item.buffer !== 'number' || item.buffer >= bufferOffsets.length) return;
        item.byteOffset = (item.byteOffset || 0) + bufferOffsets[item.buffer];
        item.buffer = 0;
      };
      moved(view);
      for (const ext of ['EXT_meshopt_compression', 'KHR_meshopt_compression']) {
        if (view.extensions && view.extensions[ext]) moved(view.extensions[ext]);
      }
    });
    imagesToPack.forEach((img, i) => {
      const bytes = imageBytes[i];
      json.bufferViews.push({ buffer: 0, byteOffset: imageOffsets[i], byteLength: bytes.length });
      img.bufferView = json.bufferViews.length - 1;
      img.mimeType = detectImageMime(bytes, img.mimeType);
      delete img.uri;
    });
    if (total > 0) json.buffers = [{ byteLength: total }];
    else delete json.buffers;
    return encodeGlb(json, bin);
  }

  async function packGltfToGlb(buffer, resolveUri) {
    let json;
    try {
      json = JSON.parse(decodeText(new Uint8Array(toArrayBuffer(buffer))));
    } catch (_) {
      throw toolError(DAMAGED);
    }
    if (!json || typeof json !== 'object' || !json.asset) {
      throw toolError(notA('gltf'));
    }
    return packDocument(json, null, resolveUri);
  }

  /** Whether these bytes are a GLB that needs no other file, so a viewer can show them as they are. */
  function isSelfContainedGlb(buffer) {
    if (sniffFormat(buffer, '') !== 'glb') return false;
    try { return !externalFilesOf(readGlbChunks(buffer).doc).length; } catch (_) { return false; }
  }

  /** A GLB with nothing left outside: the same bytes when it already is, else a packed copy. */
  async function selfContainedGlb(buffer, resolveUri) {
    const { buf, doc, hasBin, binStart, binLen } = readGlbChunks(buffer);
    if (!externalFilesOf(doc).length) return new Uint8Array(buf);
    return packDocument(doc, hasBin ? new Uint8Array(buf, binStart, binLen) : null, resolveUri);
  }

  function buildGlbFromTriangles(rawPositions, options) {
    const opts = options || {};
    const unitScale = opts.unitScale ?? 1;
    const zUpToYUp = !!opts.zUpToYUp;
    const centerAndGround = !!opts.centerAndGround;
    const triCount = Math.floor(rawPositions.length / 9);
    const vertCount = triCount * 3;

    const positions = new Float32Array(vertCount * 3);
    const normals = new Float32Array(vertCount * 3);
    const min = [Infinity, Infinity, Infinity];
    const max = [-Infinity, -Infinity, -Infinity];

    for (let v = 0; v < vertCount; v++) {
      const s = v * 3;
      const rx = rawPositions[s] * unitScale;
      const ry = rawPositions[s + 1] * unitScale;
      const rz = rawPositions[s + 2] * unitScale;
      const x = rx;
      const y = zUpToYUp ? rz : ry;
      const z = zUpToYUp ? -ry : rz;
      positions[s] = x;
      positions[s + 1] = y;
      positions[s + 2] = z;
      if (x < min[0]) min[0] = x;
      if (y < min[1]) min[1] = y;
      if (z < min[2]) min[2] = z;
      if (x > max[0]) max[0] = x;
      if (y > max[1]) max[1] = y;
      if (z > max[2]) max[2] = z;
    }

    if (centerAndGround && vertCount > 0) {
      const cx = (min[0] + max[0]) * 0.5;
      const cy = min[1];
      const cz = (min[2] + max[2]) * 0.5;
      min[0] -= cx; max[0] -= cx;
      min[1] -= cy; max[1] -= cy;
      min[2] -= cz; max[2] -= cz;
      for (let v = 0; v < vertCount; v++) {
        const s = v * 3;
        positions[s] -= cx;
        positions[s + 1] -= cy;
        positions[s + 2] -= cz;
      }
    }

    for (let t = 0; t < triCount; t++) {
      const s = t * 9;
      const abx = positions[s + 3] - positions[s];
      const aby = positions[s + 4] - positions[s + 1];
      const abz = positions[s + 5] - positions[s + 2];
      const acx = positions[s + 6] - positions[s];
      const acy = positions[s + 7] - positions[s + 1];
      const acz = positions[s + 8] - positions[s + 2];
      let nx = aby * acz - abz * acy;
      let ny = abz * acx - abx * acz;
      let nz = abx * acy - aby * acx;
      const len = Math.hypot(nx, ny, nz);
      if (len > 0) {
        nx /= len; ny /= len; nz /= len;
      } else {
        nx = 0; ny = 1; nz = 0;
      }
      for (let k = 0; k < 3; k++) {
        normals[s + k * 3] = nx;
        normals[s + k * 3 + 1] = ny;
        normals[s + k * 3 + 2] = nz;
      }
    }

    const posBytes = positions.byteLength;
    const normBytes = normals.byteLength;
    const colorBytes = opts.vertexColors ? opts.vertexColors.byteLength : 0;
    const totalBin = pad4(posBytes + normBytes + colorBytes);
    const bin = new Uint8Array(totalBin);
    bin.set(new Uint8Array(positions.buffer, positions.byteOffset, posBytes), 0);
    bin.set(new Uint8Array(normals.buffer, normals.byteOffset, normBytes), posBytes);
    if (opts.vertexColors) {
      bin.set(new Uint8Array(opts.vertexColors.buffer, opts.vertexColors.byteOffset, colorBytes), posBytes + normBytes);
    }

    const bufferViews = [
      { buffer: 0, byteOffset: 0, byteLength: posBytes, target: 34962 },
      { buffer: 0, byteOffset: posBytes, byteLength: normBytes, target: 34962 },
    ];
    const accessors = [
      { bufferView: 0, componentType: 5126, count: vertCount, type: 'VEC3', min: [min[0], min[1], min[2]], max: [max[0], max[1], max[2]] },
      { bufferView: 1, componentType: 5126, count: vertCount, type: 'VEC3' },
    ];
    if (opts.vertexColors) {
      bufferViews.push({ buffer: 0, byteOffset: posBytes + normBytes, byteLength: colorBytes, target: 34962 });
      accessors.push({ bufferView: 2, componentType: 5126, count: vertCount, type: 'VEC3' });
    }

    const materials = [];
    const primitives = [];
    const groups = opts.materialGroups && opts.materialGroups.length ? opts.materialGroups : [{
      name: 'Default',
      triStart: 0,
      triCount,
      color: opts.vertexColors ? [1, 1, 1] : [0.78, 0.80, 0.84], // multiplied with the vertex colors
      alpha: 1,
    }];

    groups.forEach((grp, idx) => {
      materials.push({
        name: grp.name || 'Material_' + idx,
        doubleSided: true,
        alphaMode: grp.alpha < 1 ? 'BLEND' : 'OPAQUE',
        pbrMetallicRoughness: {
          baseColorFactor: [grp.color[0], grp.color[1], grp.color[2], grp.alpha ?? 1],
          metallicFactor: 0.05,
          roughnessFactor: 0.55,
        },
      });
      const vStart = grp.triStart * 3;
      const vLen = grp.triCount * 3;
      const posAccIdx = materials.length === 1 && groups.length === 1 ? 0 : accessors.length;
      let normAccIdx = materials.length === 1 && groups.length === 1 ? 1 : accessors.length + 1;
      if (groups.length > 1) {
        const subMin = [Infinity, Infinity, Infinity];
        const subMax = [-Infinity, -Infinity, -Infinity];
        for (let v = vStart; v < vStart + vLen; v++) {
          const off = v * 3;
          for (let k = 0; k < 3; k++) {
            subMin[k] = Math.min(subMin[k], positions[off + k]);
            subMax[k] = Math.max(subMax[k], positions[off + k]);
          }
        }
        accessors.push({
          bufferView: 0,
          byteOffset: vStart * 12,
          componentType: 5126,
          count: vLen,
          type: 'VEC3',
          min: subMin,
          max: subMax,
        });
        accessors.push({
          bufferView: 1,
          byteOffset: vStart * 12,
          componentType: 5126,
          count: vLen,
          type: 'VEC3',
        });
      }
      const attributes = { POSITION: posAccIdx, NORMAL: normAccIdx };
      if (opts.vertexColors && groups.length === 1) attributes.COLOR_0 = 2;
      primitives.push({ attributes, material: idx, mode: 4 });
    });

    const gltf = {
      asset: { version: '2.0', generator: 'SceneView browser converter' },
      scene: 0,
      scenes: [{ nodes: [0] }],
      nodes: [{ mesh: 0, name: baseNameOf(opts.name || 'model') }],
      meshes: [{ primitives }],
      materials,
      accessors,
      bufferViews,
      buffers: [{ byteLength: totalBin }],
    };

    return encodeGlb(gltf, bin);
  }

  function scaleGlbRootNodes(glbBuffer, scaleFactor) {
    const buf = toArrayBuffer(glbBuffer);
    if (scaleFactor === 1) return new Uint8Array(buf);
    const dv = new DataView(buf);
    const jsonLen = dv.getUint32(12, true);
    const doc = JSON.parse(decodeText(new Uint8Array(buf, 20, jsonLen)));
    const binHeaderOff = 20 + jsonLen;
    const binSlice = binHeaderOff < buf.byteLength ? new Uint8Array(buf, binHeaderOff) : new Uint8Array(0);

    doc.nodes = doc.nodes || [];
    const scene = doc.scenes && doc.scenes[doc.scene ?? 0];
    const inside = new Set(doc.nodes.flatMap(node => node.children || []));
    const rootIndices = (scene && scene.nodes) || doc.nodes.map((_, i) => i).filter(i => !inside.has(i));
    const scaledWrapperIdx = doc.nodes.length;
    doc.nodes.push({
      name: 'ScaledRoot',
      scale: [scaleFactor, scaleFactor, scaleFactor],
      children: rootIndices.slice(),
    });
    if (scene) scene.nodes = [scaledWrapperIdx];
    else { doc.scenes = [{ nodes: [scaledWrapperIdx] }]; doc.scene = 0; }

    const newJson = new TextEncoder().encode(JSON.stringify(doc));
    const newJsonLen = pad4(newJson.length);
    const out = new Uint8Array(12 + 8 + newJsonLen + binSlice.length);
    const outDv = new DataView(out.buffer);
    outDv.setUint32(0, 0x46546c67, true);
    outDv.setUint32(4, 2, true);
    outDv.setUint32(8, out.byteLength, true);
    outDv.setUint32(12, newJsonLen, true);
    outDv.setUint32(16, 0x4e4f534a, true);
    out.fill(0x20, 20, 20 + newJsonLen);
    out.set(newJson, 20);
    if (binSlice.length) out.set(binSlice, 20 + newJsonLen);
    return out;
  }

  const NOT_EXPORTED = 'This page cannot rebuild the whole shape of this model, so it does not export it.';

  function exportGlbBytes(modelState, opts) {
    if (!modelState) throw toolError('No model is loaded.');
    if (!isMeasured(modelState)) throw toolError(NOT_EXPORTED);
    const scaleFactor = Number(opts && opts.scaleFactor) > 0 ? Number(opts.scaleFactor) : 1;
    if (modelState.glbBuffer) {
      return scaleGlbRootNodes(modelState.glbBuffer, scaleFactor);
    }
    if (!modelState.rawPositions) throw toolError('No triangle data available to export.');
    const sourceUnit = (opts && opts.sourceUnit) || modelState.defaultUnit || 'mm';
    const convertToMeters = !(opts && opts.keepRawUnits);
    const baseScale = convertToMeters ? (UNIT_TO_MM[sourceUnit] || 1) / 1000 : 1;
    // GLB carries the painted colors; STL keeps the author's mesh, which is the one that prints.
    const drawn = modelState.painted || { positions: modelState.rawPositions, materialGroups: modelState.materialGroups };
    return buildGlbFromTriangles(drawn.positions, {
      name: modelState.name,
      unitScale: baseScale * scaleFactor,
      zUpToYUp: modelState.upAxis === 'z',
      centerAndGround: !!(opts && opts.centerAndGround),
      materialGroups: drawn.materialGroups,
      vertexColors: modelState.vertexColors,
    });
  }

  function exportBinaryStlBytes(modelState, opts) {
    if (!modelState) throw toolError('No model is loaded.');
    if (!isMeasured(modelState)) throw toolError(NOT_EXPORTED);
    if (modelState.compressed) {
      throw toolError('This model uses Draco or Meshopt geometry compression, which this page does not unpack to STL.');
    }
    if (!modelState.rawPositions) throw toolError('This model has too many triangles to export as STL here.');
    const sourceUnit = (opts && opts.sourceUnit) || modelState.defaultUnit || 'm';
    const scaleFactor = Number(opts && opts.scaleFactor) > 0 ? Number(opts.scaleFactor) : 1;
    // Standard STL convention is millimeters and Z-up for 3D printers/slicers.
    const toMm = (opts && opts.outputInMillimeters === false) ? 1 : (UNIT_TO_MM[sourceUnit] || 1);
    const factor = toMm * scaleFactor;
    const yUpToZUp = modelState.upAxis === 'y';

    const src = modelState.rawPositions;
    const triCount = Math.floor(src.length / 9);
    const out = new Uint8Array(84 + triCount * 50);
    const header = new TextEncoder().encode('SceneView local browser converter (https://sceneview.dev/convert/)');
    out.set(header.subarray(0, Math.min(80, header.length)), 0);
    const dv = new DataView(out.buffer);
    dv.setUint32(80, triCount, true);

    const p = new Float32Array(9);
    for (let t = 0; t < triCount; t++) {
      const s = t * 9;
      for (let k = 0; k < 3; k++) {
        const x = src[s + k * 3] * factor;
        const y = src[s + k * 3 + 1] * factor;
        const z = src[s + k * 3 + 2] * factor;
        p[k * 3] = x;
        p[k * 3 + 1] = yUpToZUp ? -z : y;
        p[k * 3 + 2] = yUpToZUp ? y : z;
      }
      const abx = p[3] - p[0], aby = p[4] - p[1], abz = p[5] - p[2];
      const acx = p[6] - p[0], acy = p[7] - p[1], acz = p[8] - p[2];
      let nx = aby * acz - abz * acy;
      let ny = abz * acx - abx * acz;
      let nz = abx * acy - aby * acx;
      const len = Math.hypot(nx, ny, nz);
      if (len > 0) { nx /= len; ny /= len; nz /= len; }
      const dst = 84 + t * 50;
      dv.setFloat32(dst, nx, true);
      dv.setFloat32(dst + 4, ny, true);
      dv.setFloat32(dst + 8, nz, true);
      for (let k = 0; k < 9; k++) {
        dv.setFloat32(dst + 12 + k * 4, p[k], true);
      }
    }
    return out;
  }

  // ─── Measurements & Print Bed Readiness ────────────────────────────────────

  /** Whether the whole geometry is known, so that numbers and exports made from it are true. */
  function isMeasured(modelState) {
    return !(modelState.unmeasured && modelState.unmeasured.length);
  }

  /**
   * Real size of a model. `sourceUnit` is what one unit of the FILE is worth, for the formats that
   * do not say (STL, OBJ, PLY); a GLB or 3MF ignores it. How the numbers are displayed is a
   * separate choice: every result comes in mm, cm, m and in, and none of them changes the part.
   */
  function computeMeasurements(modelState, sourceUnit, scalePct) {
    const unit = modelState.unitFixed || !UNIT_LABELS[sourceUnit] ? (modelState.defaultUnit || 'mm') : sourceUnit;
    const scale = (Number(scalePct) > 0 ? Number(scalePct) : 100) / 100;
    const a = modelState.analysis;
    const known = isMeasured(modelState) && a.rawMin && a.rawMax;
    const extent = k => known ? Math.max(0, a.rawMax[k] - a.rawMin[k]) * scale : NaN;

    // Normalize axes to Width (X), Depth (front-to-back horizontal), Height (vertical up)
    const zUp = modelState.upAxis === 'z';
    const factorToMm = UNIT_TO_MM[unit] || 1;
    const mm = { w: extent(0) * factorToMm, d: extent(zUp ? 1 : 2) * factorToMm, h: extent(zUp ? 2 : 1) * factorToMm };
    const as = divisor => ({ w: mm.w / divisor, d: mm.d / divisor, h: mm.h / divisor });

    return {
      measured: !!known,
      sourceUnit: unit,
      scalePct: scale * 100,
      mm,
      cm: as(10),
      m: as(1000),
      in: as(25.4),
      volumeCm3: known && a.rawVolume !== null ? a.rawVolume * Math.pow(scale, 3) * Math.pow(factorToMm / 10, 3) : null,
      areaCm2: known && a.surfaceArea !== null ? a.surfaceArea * Math.pow(scale, 2) * Math.pow(factorToMm / 10, 2) : null,
    };
  }

  /** One length in `unit`, with the decimals it deserves: a 0.4 mm wall is not "0.0 mm". */
  function formatLength(value, unit) {
    if (!Number.isFinite(value)) return '—';
    if (value > 0 && value < 0.1) return String(Number(value.toPrecision(2)));
    if (unit === 'm') return value.toFixed(value >= 10 ? 2 : 3);
    if (unit === 'mm') return value.toFixed(value >= 1000 ? 0 : value >= 10 ? 1 : 2);
    return value.toFixed(value >= 100 ? 1 : 2);
  }

  /** The unit a person would read this size in: meters for furniture, millimeters for a part. */
  function displayUnitFor(measurements) {
    return Math.max(measurements.mm.w, measurements.mm.d, measurements.mm.h) >= 1000 ? 'm' : 'mm';
  }

  /** One line for a page without an inspector: format, size, triangles. */
  function describeModel(modelState) {
    const parts = [modelState.format];
    const m = computeMeasurements(modelState, null, 100);
    if (m.measured) {
      const unit = displayUnitFor(m);
      parts.push([m[unit].w, m[unit].d, m[unit].h].map(v => formatLength(v, unit)).join(' × ') + ' ' + unit + (modelState.unitFixed ? '' : ' if the file is in millimeters' + (modelState.upAxisOpen ? ' with Z up' : '')));
    } else {
      parts.push('size not measured');
    }
    if (modelState.analysis.triangles) parts.push(count(modelState.analysis.triangles) + ' triangles');
    return parts.join(' · ');
  }

  /**
   * Does the overall size fit the build volume, straight or turned 90°? `scalePct` is the scale
   * `dimsMm` already includes: `maxScalePctToFit` is the percentage to type in the scale field,
   * so it always refers to the original part.
   */
  function evaluatePrintReadiness(dimsMm, presetId, scalePct) {
    const plate = PRINTER_PRESETS.find(p => p.id === presetId) || PRINTER_PRESETS.find(p => p.id === 'bambu-p1s');
    const { w, d, h } = dimsMm;
    const current = Number(scalePct) > 0 ? Number(scalePct) : 100;

    // A rectangle clears a reserved corner by sliding past it one way or the other.
    const whole = [{ x: plate.x, y: plate.y }];
    const clear = plate.reserved
      ? [{ x: plate.x - plate.reserved.x, y: plate.y }, { x: plate.x, y: plate.y - plate.reserved.y }]
      : whole;
    const margin = (area, turned) => Math.min(area.x - (turned ? d : w), area.y - (turned ? w : d), plate.z - h);
    const best = (areas, turned) => Math.max(...areas.map(area => margin(area, turned)));
    const fitsWhole = Math.max(best(whole, false), best(whole, true)) >= -FIT_TOLERANCE_MM;
    const marginStraight = best(clear, false);
    const marginTurned = best(clear, true);
    const fits = Math.max(marginStraight, marginTurned) >= -FIT_TOLERANCE_MM;

    const ratio = (room, size) => size > 0 ? room / size : Infinity;
    let bestScale = 0;
    for (const area of clear) {
      for (const [x, y] of [[w, d], [d, w]]) {
        bestScale = Math.max(bestScale, Math.min(ratio(area.x, x), ratio(area.y, y), ratio(plate.z, h)));
      }
    }
    // Rounded down to a tenth of a percent: the suggested scale must fit once applied.
    const maxScalePctToFit = Number.isFinite(bestScale) ? Math.floor(bestScale * current * 10 + 1e-4) / 10 : current;

    return {
      plate,
      fits,
      cornerConflict: !fits && fitsWhole,
      rotatedToFit: fits && marginStraight < -FIT_TOLERANCE_MM,
      // Small in the file itself: one scaled down on purpose is not a mistake about its unit.
      suspiciouslySmall: Math.max(w, d, h) * Math.max(1, 100 / current) <= TINY_PART_MM + FIT_TOLERANCE_MM,
      minMarginMm: Math.max(0, fits ? Math.max(marginStraight, marginTurned) : 0),
      maxScalePctToFit,
    };
  }

  // ─── Multi-File & Archive Resolver + Full Entry Point ───────────────────────

  /** `../textures/a%20b.png` next to `scene/model.gltf` → `textures/a b.png`. */
  function companionPath(basePath, relUri) {
    let clean = String(relUri || '');
    try { clean = decodeURIComponent(clean); } catch (_) { /* a stray % is part of the name */ }
    clean = clean.replace(/\\/g, '/');
    const out = basePath.includes('/') ? basePath.slice(0, basePath.lastIndexOf('/')).split('/') : [];
    for (const step of clean.split('/')) {
      if (step === '..') out.pop();
      else if (step && step !== '.') out.push(step);
    }
    return out.join('/');
  }

  /** A companion among the dropped files or the archive's entries: same path, else the only file of that name. */
  async function readCompanion(source, basePath, relUri) {
    const wanted = companionPath(basePath, relUri);
    if (source.names.includes(wanted)) return source.read(wanted);
    const lower = wanted.toLowerCase();
    const hit = source.names.find(n => n.toLowerCase() === lower);
    if (hit) return source.read(hit);
    const tail = lower.slice(lower.lastIndexOf('/') + 1);
    const sameName = source.names.filter(n => n.toLowerCase() === tail || n.toLowerCase().endsWith('/' + tail));
    return tail && sameName.length === 1 ? source.read(sameName[0]) : null;
  }

  async function readDroppedFile(file, limits) {
    if (!file) return null;
    if (file.buffer) {
      checkFileSize(file.buffer.byteLength, limits);
      return new Uint8Array(toArrayBuffer(file.buffer));
    }
    if (Number.isFinite(file.size)) checkFileSize(file.size, limits);
    let buffer;
    try {
      buffer = await file.arrayBuffer();
    } catch (_) {
      throw toolError('The browser could not read this file. It may have moved, or be a folder.');
    }
    checkFileSize(buffer.byteLength, limits);
    return new Uint8Array(buffer);
  }

  // Which model of an archive opens first. An STL before a 3MF: the 3MF next to it is usually the
  // slicer project, with every part laid out on a plate.
  const CANDIDATE_ORDER = ['glb', 'stl', '3mf', 'obj', 'gltf', 'ply'];

  /**
   * Inspect and prepare a model from:
   * - a single file (name, buffer)
   * - or a collection of dropped files (for gltf + bin + textures, or obj + mtl)
   * - or a .zip archive containing one or more 3D files.
   *
   * `files` holds File objects, or { name, buffer }. Helpers: `limits`, `inflateRaw`, and
   * `fetchCompanion(uri)`, given only for a model the visitor opened from a web address: without
   * it nothing is ever requested over the network.
   *
   * Returns {
   *   modelState,          // parsed dimensions, topology, notes, raw buffer
   *   previewGlbBytes,     // Uint8Array ready to pass as Blob URL to Filament SceneView
   *   archiveModels,       // when a ZIP or a drop holds several 3D files, the list of their names
   *   selectedEntry,       // the one that was opened
   *   projectParts,        // when a 3MF holds several parts or plates: { key, group, label, size }
   *   selectedPart,        // the key of the one that was opened: `input.selectedPart` asks for another
   * }
   * An error carries `archiveModels` and `selectedEntry` too: the next file may well open.
   */
  async function inspectAndPrepare(input, helpers) {
    const choice = { archiveModels: null, selectedEntry: null, projectParts: null, selectedPart: null };
    try {
      return await prepareModel(input, helpers || {}, choice);
    } catch (err) {
      if (err && err.forVisitor) throw Object.assign(err, choice);
      const friendly = toolError(err instanceof RangeError
        ? 'This file needs more memory than the browser can give it.'
        : 'This file could not be read. It is damaged, or uses a feature this page does not support.');
      friendly.cause = err;
      throw Object.assign(friendly, choice);
    }
  }

  /** Sites answer a download with their sign-in page, saved under the name of the model. */
  function refuseWebPage(buffer) {
    if (/^\uFEFF?\s*<(?:!doctype\s+html|html)\b/i.test(decodeText(new Uint8Array(buffer), 512))) {
      throw toolError('This is a web page, not a 3D file. Download the model again: the site may ask you to sign in first.');
    }
  }

  /** The GLB the stage shows for a mesh read by this page: in meters, standing on the floor. */
  function buildPreview(modelState) {
    const drawn = modelState.painted || { positions: modelState.rawPositions, materialGroups: modelState.materialGroups };
    return buildGlbFromTriangles(drawn.positions, {
      name: modelState.name,
      unitScale: UNIT_TO_MM[modelState.defaultUnit] / 1000,
      zUpToYUp: modelState.upAxis === 'z',
      centerAndGround: true,
      materialGroups: drawn.materialGroups,
      vertexColors: modelState.vertexColors,
    });
  }

  async function prepareModel(input, h, choice) {
    const limits = limitsOf(h);
    let source = { names: [], read: async () => null };
    let primaryName = input.name || 'model';
    let primary = null;
    let archived = false;

    if (Array.isArray(input.files) && input.files.length) {
      const byName = new Map(input.files.map(f => [f.name, f]));
      source = { names: [...byName.keys()], read: name => readDroppedFile(byName.get(name), limits) };
      const models = source.names.filter(n => MODEL_EXTENSIONS.has(extOf(n)));
      primaryName = byName.has(input.selectedEntry) ? input.selectedEntry
        : models[0] || source.names.find(n => extOf(n) === 'zip') || source.names[0];
      if (models.length > 1) {
        choice.archiveModels = models;
        choice.selectedEntry = primaryName;
      }
      primary = await source.read(primaryName);
    } else {
      primary = await readDroppedFile(input, limits);
    }

    let primaryBuffer = toArrayBuffer(primary);
    if (!primaryBuffer.byteLength) throw toolError('This file is empty.');
    refuseWebPage(primaryBuffer);
    let fmt = sniffFormat(primaryBuffer, primaryName);
    if (fmt === 'zip') {
      const zip = openZip(primaryBuffer, h);
      const candidates = zip.names.filter(n => MODEL_EXTENSIONS.has(extOf(n)));
      if (zip.names.some(isThreeMfPart) && zip.names.some(n => /^(\[content_types\]\.xml|_rels\/\.rels)$/i.test(n))) {
        fmt = '3mf'; // a 3MF whose name or link does not say so
      } else {
        if (!candidates.length) {
          throw toolError('This ZIP archive does not contain a .glb, .gltf, .3mf, .stl, .obj, or .ply file.');
        }
        candidates.sort((a, b) => CANDIDATE_ORDER.indexOf(extOf(a)) - CANDIDATE_ORDER.indexOf(extOf(b)));
        primaryName = candidates.includes(input.selectedEntry) ? input.selectedEntry : candidates[0];
        choice.archiveModels = candidates;
        choice.selectedEntry = primaryName;
        source = zip;
        archived = true;
        primaryBuffer = toArrayBuffer(await zip.read(primaryName));
        refuseWebPage(primaryBuffer);
        fmt = sniffFormat(primaryBuffer, primaryName);
      }
    }

    const companion = async (uri) => {
      const local = await readCompanion(source, primaryName, uri);
      if (local) return local;
      return typeof h.fetchCompanion === 'function' && !archived ? h.fetchCompanion(uri) : null;
    };

    // What cannot be measured cannot be exported either: its triangles stay out of reach.
    const done = (modelState, previewGlbBytes) => {
      if (!isMeasured(modelState)) {
        modelState.rawPositions = null;
        modelState.painted = null;
        modelState.vertexColors = null;
        modelState.glbBuffer = null;
      }
      return { modelState, previewGlbBytes, ...choice };
    };

    if (fmt === 'stl') {
      const modelState = parseStl(primaryBuffer, primaryName, h);
      return done(modelState, buildPreview(modelState));
    }

    if (fmt === 'obj') {
      const mtlMatch = /^[ \t]*mtllib[ \t]+(.+)$/mi.exec(decodeText(new Uint8Array(primaryBuffer), 8192));
      let mtl = mtlMatch ? await readCompanion(source, primaryName, mtlMatch[1].trim()) : null;
      const sheets = source.names.filter(n => extOf(n) === 'mtl');
      if (!mtl && sheets.length === 1) mtl = await source.read(sheets[0]);
      const modelState = parseObj(primaryBuffer, primaryName, mtl ? decodeText(mtl) : '', h);
      return done(modelState, buildPreview(modelState));
    }

    if (fmt === 'ply') {
      const modelState = parsePly(primaryBuffer, primaryName, h);
      return done(modelState, buildPreview(modelState));
    }

    if (fmt === '3mf') {
      const read = await readThreeMf(openZip(primaryBuffer, { ...h, kind: '3mf' }), limits, input.selectedPart);
      choice.projectParts = read.choices;
      choice.selectedPart = read.selected;
      const drawn = read.painted || read;
      const modelState = meshState({
        format: '3MF',
        formatId: '3mf',
        name: primaryName,
        bytes: primaryBuffer.byteLength,
        defaultUnit: THREEMF_UNITS[read.unit],
        unitFixed: true,
        upAxis: 'z',
        unitNote: 'This 3MF states its own unit: ' + read.unit + '.',
        rawPositions: read.positions,
        materialGroups: read.materialGroups,
        painted: read.painted,
        materialsCount: drawn.materialGroups ? drawn.materialGroups.length : 0,
        saveAs: read.saveAs,
      }, read.unmeasured.length ? unknownAnalysis(read.positions.length / 9) : analyzeTriangleSoup(read.positions), read.unmeasured);
      modelState.notes = read.unmeasured.concat(read.notes, read.unmeasured.length ? [] : modelState.notes);
      return done(modelState, buildPreview(modelState));
    }

    if (fmt === 'gltf') {
      const packed = await packGltfToGlb(primaryBuffer, companion);
      const modelState = inspectGlb(packed, primaryName, { format: 'glTF', formatId: 'gltf', bytes: primaryBuffer.byteLength }, h);
      return done(modelState, packed);
    }

    if (fmt === 'glb') {
      const glb = await selfContainedGlb(primaryBuffer, companion);
      return done(inspectGlb(glb, primaryName, { bytes: primaryBuffer.byteLength }, h), glb);
    }

    throw toolError('Format not supported. Choose a .glb, .gltf, .3mf, .stl, .obj, .ply, or .zip file.');
  }

  // ─── Opening a file from a page: in a Worker, one at a time ─────────────────

  function deviceLimits() {
    const nav = typeof navigator !== 'undefined' ? navigator : {};
    const phone = /Android|iPhone|iPad|iPod|Mobile/i.test(nav.userAgent || '') ||
      (nav.platform === 'MacIntel' && nav.maxTouchPoints > 1) || (nav.deviceMemory && nav.deviceMemory <= 4);
    return phone ? COMPACT_LIMITS : LIMITS;
  }

  /** Files a web model names next to itself, for a model opened from a web address only. */
  function companionFetcher(baseUrl) {
    return async (uri) => {
      let url;
      try { url = new URL(uri, baseUrl); } catch (_) { return null; }
      const fileName = url.pathname.slice(url.pathname.lastIndexOf('/') + 1);
      if (url.protocol !== 'https:' && url.origin !== location.origin) {
        throw toolError('This model points to a file over plain http, which the browser refuses to load.');
      }
      const response = await fetch(url.href, { mode: 'cors', credentials: 'omit', referrerPolicy: 'no-referrer' }).catch(() => null);
      if (!response || !response.ok) {
        throw toolError('This model refers to “' + fileName.slice(0, 80) + '”, which could not be downloaded next to it. Check that every .bin and texture is online, or share a single .glb instead.');
      }
      return new Uint8Array(await response.arrayBuffer());
    };
  }

  let activeOpen = null;

  /**
   * Open `input` (see inspectAndPrepare) off the page's thread. Starting another one stops the one
   * before it. Returns { promise, cancel }; a stopped promise rejects with `cancelled`.
   * Options: `baseUrl` for a model opened from a web address. Where the Worker cannot start, the
   * work happens in the page, with a phone's limits.
   */
  function openModel(input, options) {
    const o = options || {};
    if (activeOpen) activeOpen.cancel();
    let worker = null;
    let timer = null;
    let stop = null;
    const opening = {};
    opening.promise = new Promise((resolve, reject) => {
      const settle = (how, value) => {
        clearTimeout(timer);
        if (worker) worker.terminate();
        worker = null;
        if (activeOpen === opening) activeOpen = null;
        how(value);
      };
      stop = () => {
        const err = new Error('Another file was opened.');
        err.cancelled = true;
        settle(reject, err);
      };
      const inPage = () => {
        if (worker) worker.terminate();
        worker = null;
        inspectAndPrepare(input, {
          limits: o.limits || COMPACT_LIMITS,
          fetchCompanion: o.baseUrl ? companionFetcher(o.baseUrl) : undefined,
        }).then(value => settle(resolve, value), err => settle(reject, err));
      };
      if (typeof Worker !== 'function') { inPage(); return; }
      try { worker = new Worker(SELF_URL); } catch (_) { inPage(); return; }
      let ready = false;
      worker.onmessage = (event) => {
        const answer = event.data || {};
        if (answer.ready) ready = true;
        else if (answer.result) settle(resolve, answer.result);
        else settle(reject, Object.assign(toolError(answer.message), answer.choice));
      };
      worker.onerror = (event) => {
        if (event && event.preventDefault) event.preventDefault();
        if (ready) settle(reject, toolError('This file needs more memory than the browser can give it.'));
        else inPage();
      };
      timer = setTimeout(() => settle(reject, toolError('This file took more than two minutes to read, so the page stopped. Simplify the mesh and try again.')), WORKER_TIMEOUT_MS);
      try {
        worker.postMessage({ input, limits: o.limits || deviceLimits(), baseUrl: o.baseUrl || null });
      } catch (_) { inPage(); }
    });
    opening.cancel = () => stop();
    activeOpen = opening;
    return opening;
  }

  /** The other end of openModel(): this file, loaded as a Worker. */
  function serveAsWorker(scope) {
    scope.onmessage = async (event) => {
      const { input, limits, baseUrl } = event.data;
      try {
        const result = await inspectAndPrepare(input, {
          limits, fetchCompanion: baseUrl ? companionFetcher(baseUrl) : undefined,
        });
        const s = result.modelState;
        const buffers = [result.previewGlbBytes, s.glbBuffer, s.rawPositions, s.vertexColors, s.painted && s.painted.positions]
          .filter(Boolean).map(item => item.buffer || item);
        scope.postMessage({ result }, [...new Set(buffers)]);
      } catch (err) {
        scope.postMessage({ message: err.message, choice: { archiveModels: err.archiveModels, selectedEntry: err.selectedEntry, projectParts: err.projectParts, selectedPart: err.selectedPart } });
      }
    };
    scope.postMessage({ ready: true });
  }

  // ─── Built-in Watertight Sample STL (40 x 30 x 20 mm L-Bracket, 14.40 cm³) ───

  function createSampleBracketStl() {
    // 2D L-profile in (Y, Z), extruded X in [0, 40]. Zero T-junctions -> 100% manifold.
    const P = [
      [0, 0], [30, 0], [30, 20], [20, 20], [20, 8], [0, 8],
    ];
    const tris = [];
    const addTri = (a, b, c) => tris.push(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2]);

    // End caps at X=0 (outward normal -X) and X=40 (outward normal +X)
    const capFaces = [[0, 1, 4], [0, 4, 5], [1, 2, 4], [2, 3, 4]];
    for (const [i, j, k] of capFaces) {
      addTri([0, P[i][0], P[i][1]], [0, P[k][0], P[k][1]], [0, P[j][0], P[j][1]]);
      addTri([40, P[i][0], P[i][1]], [40, P[j][0], P[j][1]], [40, P[k][0], P[k][1]]);
    }
    // Perimeter walls
    for (let i = 0; i < P.length; i++) {
      const n = (i + 1) % P.length;
      const a0 = [0, P[i][0], P[i][1]];
      const b0 = [0, P[n][0], P[n][1]];
      const a1 = [40, P[i][0], P[i][1]];
      const b1 = [40, P[n][0], P[n][1]];
      addTri(a0, b0, b1);
      addTri(a0, b1, a1);
    }

    const triCount = tris.length / 9;
    const out = new Uint8Array(84 + triCount * 50);
    const dv = new DataView(out.buffer);
    out.set(new TextEncoder().encode('SceneView 40x30x20mm calibration bracket sample'), 0);
    dv.setUint32(80, triCount, true);
    for (let t = 0; t < triCount; t++) {
      const s = t * 9;
      const dst = 84 + t * 50;
      const abx = tris[s + 3] - tris[s], aby = tris[s + 4] - tris[s + 1], abz = tris[s + 5] - tris[s + 2];
      const acx = tris[s + 6] - tris[s], acy = tris[s + 7] - tris[s + 1], acz = tris[s + 8] - tris[s + 2];
      let nx = aby * acz - abz * acy;
      let ny = abz * acx - abx * acz;
      let nz = abx * acy - aby * acx;
      const len = Math.hypot(nx, ny, nz) || 1;
      dv.setFloat32(dst, nx / len, true);
      dv.setFloat32(dst + 4, ny / len, true);
      dv.setFloat32(dst + 8, nz / len, true);
      for (let k = 0; k < 9; k++) dv.setFloat32(dst + 12 + k * 4, tris[s + k], true);
    }
    return out.buffer;
  }

  return {
    UNIT_TO_MM,
    PRINTER_PRESETS,
    MODEL_EXTENSIONS,
    sniffFormat,
    analyzeTriangleSoup,
    parseStl,
    parseObj,
    parsePly,
    inspectGlb,
    extractZipEntries,
    packGltfToGlb,
    isSelfContainedGlb,
    buildGlbFromTriangles,
    exportGlbBytes,
    exportBinaryStlBytes,
    isMeasured,
    computeMeasurements,
    evaluatePrintReadiness,
    formatLength,
    displayUnitFor,
    describeModel,
    buildPreview,
    inspectAndPrepare,
    openModel,
    serveAsWorker,
    createSampleBracketStl,
  };
});

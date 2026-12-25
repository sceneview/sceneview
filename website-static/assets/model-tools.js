/**
 * SceneView client-side 3D inspector, print readiness checker, and converter.
 * Pure JavaScript, zero external dependencies, runs 100% locally in the browser
 * (and in Node for unit tests). Visitor files never leave the device.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.SVModelTools = api;
  }
})(typeof globalThis !== 'undefined' ? globalThis : this, function () {
  'use strict';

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

  const THREEMF_UNIT_MAP = {
    micron: { unit: 'mm', factorToMm: 0.001, label: 'micron' },
    millimeter: { unit: 'mm', factorToMm: 1, label: 'millimeter' },
    centimeter: { unit: 'cm', factorToMm: 10, label: 'centimeter' },
    inch: { unit: 'in', factorToMm: 25.4, label: 'inch' },
    foot: { unit: 'in', factorToMm: 304.8, label: 'foot' },
    meter: { unit: 'm', factorToMm: 1000, label: 'meter' },
  };

  const PRINTER_PRESETS = [
    { id: 'bambu-a1-mini', name: 'Bambu Lab A1 Mini', x: 180, y: 180, z: 180 },
    { id: 'ender-3', name: 'Creality Ender 3 / V3', x: 220, y: 220, z: 250 },
    { id: 'prusa-mk4', name: 'Prusa MK4 / CORE One', x: 250, y: 210, z: 220 },
    { id: 'bambu-p1s', name: 'Bambu Lab A1 / P1S / X1C', x: 256, y: 256, z: 256 },
    { id: 'large-300', name: 'Large format (300 mm)', x: 300, y: 300, z: 300 },
  ];

  const MAX_TOPOLOGY_TRIS = 2000000;
  const MAX_ZIP_ENTRIES = 2000;
  const MAX_ZIP_BYTES = 250 * 1024 * 1024;
  const MODEL_EXTENSIONS = new Set(['glb', 'gltf', '3mf', 'stl', 'obj', 'ply']);

  function toArrayBuffer(input) {
    if (input instanceof ArrayBuffer) return input;
    if (ArrayBuffer.isView(input)) {
      return input.buffer.slice(input.byteOffset, input.byteOffset + input.byteLength);
    }
    throw new Error('Expected binary buffer.');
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

  // ─── Typed-Array Topology & Volume Analyzer ─────────────────────────────────

  function mixHash(h, k) {
    k = Math.imul(k, 0xcc9e2d51);
    k = (k << 15) | (k >>> 17);
    k = Math.imul(k, 0x1b873593);
    h ^= k;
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

  /**
   * Analyze a flat Float32Array/Float64Array of triangle vertices (9 floats/triangle).
   * Returns bounding box, surface area, vertex count, watertightness, and exact
   * closed-mesh volume (when every edge is shared by two oppositely wound facets).
   *
   * Uses relative spatial-hash vertex welding (matching real 3D slicers such as
   * Bambu Studio / PrusaSlicer) so floating-point rounding seams (e.g. pole vertices
   * differing by 1e-9 mm) are stitched cleanly while genuine gaps remain open.
   */
  function analyzeTriangleSoup(positions, opts) {
    const triCount = Math.floor(positions.length / 9);
    const min = [Infinity, Infinity, Infinity];
    const max = [-Infinity, -Infinity, -Infinity];
    let surfaceArea = 0;
    let signedVolume = 0;
    let zeroAreaTriangles = 0;
    let ox = 0, oy = 0, oz = 0, hasOrigin = false;

    for (let i = 0; i < triCount * 9; i += 3) {
      const x = positions[i], y = positions[i + 1], z = positions[i + 2];
      if (!Number.isFinite(x) || !Number.isFinite(y) || !Number.isFinite(z)) {
        throw new Error('Model contains non-finite vertex coordinates.');
      }
      if (x < min[0]) min[0] = x;
      if (y < min[1]) min[1] = y;
      if (z < min[2]) min[2] = z;
      if (x > max[0]) max[0] = x;
      if (y > max[1]) max[1] = y;
      if (z > max[2]) max[2] = z;
    }

    const maxExtent = triCount > 0
      ? Math.max(max[0] - min[0], max[1] - min[1], max[2] - min[2])
      : 0;
    const eps = (opts && typeof opts.weldEpsilon === 'number' && opts.weldEpsilon >= 0)
      ? opts.weldEpsilon
      : Math.max(maxExtent * 1e-5, 1e-6);
    const epsSq = eps * eps;
    const cell = eps > 0 ? eps * 2 : 1;
    const invCell = 1 / cell;

    const checkTopology = !(opts && opts.skipTopology) && triCount > 0 && triCount <= MAX_TOPOLOGY_TRIS;
    let bucketCount = checkTopology ? nextPow2(Math.max(1024, Math.ceil(triCount * 1.2))) : 0;
    let buckets = checkTopology ? new Int32Array(bucketCount) : null;
    let vCap = checkTopology ? Math.max(1024, Math.ceil(triCount * 0.7)) : 0;
    let vNext = checkTopology ? new Int32Array(vCap) : null;
    let vXYZ = checkTopology ? new Float64Array(3 * vCap) : null;
    let vCount = 0;

    let eCap = checkTopology ? nextPow2(Math.max(2048, triCount * 2.2)) : 0;
    let eSlots = checkTopology ? new Int32Array(2 * eCap) : null;
    let eCount = 0;
    let openEdges = 0;
    let nonManifoldEdges = 0;

    function hashCell(cx, cy, cz) {
      return finishHash(mixHash(mixHash(mixHash(0, cx | 0), cy | 0), cz | 0));
    }

    function hashEdge(lo, hi) {
      return finishHash(mixHash(mixHash(0, lo), hi));
    }

    function findInCell(cx, cy, cz, x, y, z) {
      let id1 = buckets[hashCell(cx, cy, cz) & (bucketCount - 1)];
      while (id1 > 0) {
        const id = id1 - 1;
        const dx = vXYZ[3 * id] - x;
        const dy = vXYZ[3 * id + 1] - y;
        const dz = vXYZ[3 * id + 2] - z;
        if (dx * dx + dy * dy + dz * dz <= epsSq) return id;
        id1 = vNext[id];
      }
      return -1;
    }

    function vertexId(x, y, z) {
      const fx = x * invCell, fy = y * invCell, fz = z * invCell;
      const cx = Math.floor(fx), cy = Math.floor(fy), cz = Math.floor(fz);

      let hit = findInCell(cx, cy, cz, x, y, z);
      if (hit >= 0) return hit;

      if (eps > 0) {
        const sx = (fx - cx) < 0.5 ? -1 : 1;
        const sy = (fy - cy) < 0.5 ? -1 : 1;
        const sz = (fz - cz) < 0.5 ? -1 : 1;
        if ((hit = findInCell(cx + sx, cy, cz, x, y, z)) >= 0) return hit;
        if ((hit = findInCell(cx, cy + sy, cz, x, y, z)) >= 0) return hit;
        if ((hit = findInCell(cx, cy, cz + sz, x, y, z)) >= 0) return hit;
        if ((hit = findInCell(cx + sx, cy + sy, cz, x, y, z)) >= 0) return hit;
        if ((hit = findInCell(cx + sx, cy, cz + sz, x, y, z)) >= 0) return hit;
        if ((hit = findInCell(cx, cy + sy, cz + sz, x, y, z)) >= 0) return hit;
        if ((hit = findInCell(cx + sx, cy + sy, cz + sz, x, y, z)) >= 0) return hit;
      }

      const id = vCount++;
      if (vCount > vCap) {
        vCap *= 2;
        const grownXYZ = new Float64Array(3 * vCap);
        grownXYZ.set(vXYZ);
        vXYZ = grownXYZ;
        const grownNext = new Int32Array(vCap);
        grownNext.set(vNext);
        vNext = grownNext;
      }
      vXYZ[3 * id] = x;
      vXYZ[3 * id + 1] = y;
      vXYZ[3 * id + 2] = z;

      const bIdx = hashCell(cx, cy, cz) & (bucketCount - 1);
      vNext[id] = buckets[bIdx];
      buckets[bIdx] = id + 1;

      if (vCount > bucketCount) {
        bucketCount *= 2;
        buckets = new Int32Array(bucketCount);
        const mask = bucketCount - 1;
        for (let k = 0; k < vCount; k++) {
          const kx = Math.floor(vXYZ[3 * k] * invCell);
          const ky = Math.floor(vXYZ[3 * k + 1] * invCell);
          const kz = Math.floor(vXYZ[3 * k + 2] * invCell);
          const slot = hashCell(kx, ky, kz) & mask;
          vNext[k] = buckets[slot];
          buckets[slot] = k + 1;
        }
      }
      return id;
    }

    function walkEdge(a, b) {
      const mask = eCap - 1;
      let slot = (a < b ? hashEdge(a, b) : hashEdge(b, a)) & mask;
      for (let from; (from = eSlots[2 * slot] - 1) >= 0; slot = (slot + 1) & mask) {
        const to = eSlots[2 * slot + 1];
        const end = (to < 0 ? -to : to) - 1;
        if ((from === a && end === b) || (from === b && end === a)) {
          if (to > 0 && from === b) {
            eSlots[2 * slot + 1] = -to;
            openEdges--;
          } else {
            nonManifoldEdges++;
          }
          return;
        }
      }
      eSlots[2 * slot] = a + 1;
      eSlots[2 * slot + 1] = b + 1;
      openEdges++;
      if (4 * ++eCount > 3 * eCap) {
        const old = eSlots;
        eCap *= 2;
        eSlots = new Int32Array(2 * eCap);
        const grownMask = eCap - 1;
        for (let at = 0; at < old.length; at += 2) {
          if (!old[at]) continue;
          const from = old[at] - 1;
          const end = Math.abs(old[at + 1]) - 1;
          let next = (from < end ? hashEdge(from, end) : hashEdge(end, from)) & grownMask;
          while (eSlots[2 * next]) next = (next + 1) & grownMask;
          eSlots[2 * next] = old[at];
          eSlots[2 * next + 1] = old[at + 1];
        }
      }
    }

    for (let t = 0; t < triCount; t++) {
      const base = t * 9;
      const x0 = positions[base], y0 = positions[base + 1], z0 = positions[base + 2];
      const x1 = positions[base + 3], y1 = positions[base + 4], z1 = positions[base + 5];
      const x2 = positions[base + 6], y2 = positions[base + 7], z2 = positions[base + 8];

      const abx = x1 - x0, aby = y1 - y0, abz = z1 - z0;
      const acx = x2 - x0, acy = y2 - y0, acz = z2 - z0;
      const nx = aby * acz - abz * acy;
      const ny = abz * acx - abx * acz;
      const nz = abx * acy - aby * acx;
      const area2 = Math.hypot(nx, ny, nz);
      if (area2 === 0) {
        zeroAreaTriangles++;
        continue;
      }
      surfaceArea += 0.5 * area2;

      if (!hasOrigin) {
        ox = x0; oy = y0; oz = z0;
        hasOrigin = true;
      }
      signedVolume += ((x0 - ox) * nx + (y0 - oy) * ny + (z0 - oz) * nz) / 6;

      if (checkTopology) {
        const a = vertexId(x0, y0, z0);
        const b = vertexId(x1, y1, z1);
        const c = vertexId(x2, y2, z2);
        // Ignore degenerate micro-sliver triangles collapsed by welding (e.g. UV sphere poles)
        if (a === b || b === c || c === a) {
          zeroAreaTriangles++;
          continue;
        }
        walkEdge(a, b);
        walkEdge(b, c);
        walkEdge(c, a);
      }
    }

    const topologyChecked = checkTopology;
    const watertight = topologyChecked && nonManifoldEdges === 0 && openEdges === 0 && triCount > zeroAreaTriangles;
    const rawVolume = watertight && Number.isFinite(signedVolume) && Math.abs(signedVolume) > 0
      ? Math.abs(signedVolume)
      : null;

    return {
      triangles: triCount,
      uniqueVertices: topologyChecked ? vCount : null,
      rawMin: triCount ? min : [0, 0, 0],
      rawMax: triCount ? max : [0, 0, 0],
      surfaceArea,
      topologyChecked,
      watertight,
      openEdges: topologyChecked ? openEdges : null,
      nonManifoldEdges: topologyChecked ? nonManifoldEdges : null,
      zeroAreaTriangles,
      rawVolume,
    };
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

  function parseStl(buffer, name) {
    const buf = toArrayBuffer(buffer);
    const bytes = new Uint8Array(buf);
    const view = new DataView(buf);
    const exactBinary = isBinaryStl(buf);
    const asciiCandidate = !exactBinary && looksLikeAsciiStl(bytes);
    let binary = exactBinary;
    let positions;

    if (exactBinary) {
      const count = view.getUint32(80, true);
      if (!count) throw new Error('This binary STL file declares 0 triangles.');
      positions = new Float32Array(count * 9);
      for (let i = 0; i < count; i++) {
        const off = 84 + i * 50 + 12; // skip 12-byte normal
        const dst = i * 9;
        for (let k = 0; k < 9; k++) {
          positions[dst + k] = view.getFloat32(off + k * 4, true);
        }
      }
    } else if (asciiCandidate) {
      binary = false;
      const text = decodeText(bytes);
      const coords = [];
      const re = /^\s*vertex\s+([+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?)\s+([+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?)\s+([+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?)/gm;
      let match;
      while ((match = re.exec(text)) !== null) {
        coords.push(Number(match[1]), Number(match[2]), Number(match[3]));
      }
      if (!coords.length || coords.length % 9 !== 0) {
        throw new Error('This ASCII STL file is incomplete or contains malformed triangle vertices.');
      }
      positions = new Float32Array(coords);
    } else {
      if (buf.byteLength < 84) {
        throw new Error('This binary STL file is truncated (fewer than 84 bytes for the STL header).');
      }
      const declaredCount = view.getUint32(80, true);
      if (declaredCount === 0) {
        throw new Error('This binary STL file declares 0 triangles.');
      }
      const expectedBytes = 84 + declaredCount * 50;
      if (buf.byteLength < expectedBytes) {
        if (expectedBytes > 2e9 && buf.byteLength < 1024) {
          throw new Error('This file does not appear to be a valid binary or ASCII STL.');
        }
        throw new Error(
          'This binary STL file is truncated (header declares ' +
          declaredCount.toLocaleString('en-US') + ' triangles / ' +
          expectedBytes.toLocaleString('en-US') + ' bytes, but only ' +
          buf.byteLength.toLocaleString('en-US') + ' bytes are present).'
        );
      }
      throw new Error(
        'This binary STL file size does not match its header (header declares ' +
        declaredCount.toLocaleString('en-US') + ' triangles / ' +
        expectedBytes.toLocaleString('en-US') + ' bytes, file is ' +
        buf.byteLength.toLocaleString('en-US') + ' bytes).'
      );
    }

    const analysis = analyzeTriangleSoup(positions);
    return {
      format: binary ? 'STL (Binary)' : 'STL (ASCII)',
      formatId: 'stl',
      name: name || 'model.stl',
      bytes: buf.byteLength,
      defaultUnit: 'mm',
      upAxis: 'z',
      unitNote: 'STL files store no unit; 3D printing slicers default to millimeters.',
      rawPositions: positions,
      analysis,
      materialGroups: null,
      vertexColors: null,
      materialsCount: 0,
      imagesCount: 0,
      animationsCount: 0,
      compressed: false,
      notes: buildTopologyNotes(analysis, false),
    };
  }

  // ─── OBJ (+ optional MTL) Parser ────────────────────────────────────────────

  function parseMtl(mtlText) {
    const materials = new Map();
    if (!mtlText) return materials;
    let current = null;
    for (const rawLine of mtlText.split(/\r?\n/)) {
      const line = rawLine.split('#')[0].trim();
      if (!line) continue;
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
    }
    return materials;
  }

  function parseObj(buffer, name, mtlText) {
    const buf = toArrayBuffer(buffer);
    const text = decodeText(new Uint8Array(buf));
    const vertices = [];
    const materials = parseMtl(mtlText);
    const groups = new Map();
    let activeMaterial = '__default__';
    let mtllibName = '';

    function getGroup(matName) {
      let arr = groups.get(matName);
      if (!arr) {
        arr = [];
        groups.set(matName, arr);
      }
      return arr;
    }

    for (const rawLine of text.split(/\r?\n/)) {
      const line = rawLine.split('#')[0].trim();
      if (!line) continue;
      const parts = line.split(/\s+/);
      const kind = parts[0];
      if (kind === 'v') {
        if (parts.length < 4) throw new Error('Invalid OBJ vertex.');
        const x = Number(parts[1]), y = Number(parts[2]), z = Number(parts[3]);
        if (!Number.isFinite(x) || !Number.isFinite(y) || !Number.isFinite(z)) {
          throw new Error('Invalid OBJ vertex coordinates.');
        }
        vertices.push(x, y, z);
      } else if (kind === 'mtllib' && parts.length >= 2) {
        mtllibName = parts.slice(1).join(' ');
      } else if (kind === 'usemtl' && parts.length >= 2) {
        activeMaterial = parts.slice(1).join(' ');
      } else if (kind === 'f') {
        if (parts.length < 4) throw new Error('Incomplete OBJ face.');
        const vCount = vertices.length / 3;
        const faceIdx = [];
        for (let i = 1; i < parts.length; i++) {
          const rawIdx = parseInt(parts[i].split('/')[0], 10);
          if (!Number.isInteger(rawIdx) || rawIdx === 0) throw new Error('Invalid OBJ face index.');
          const resolved = rawIdx < 0 ? vCount + rawIdx : rawIdx - 1;
          if (resolved < 0 || resolved >= vCount) throw new Error('OBJ face index out of range.');
          faceIdx.push(resolved);
        }
        const bucket = getGroup(activeMaterial);
        for (let i = 1; i < faceIdx.length - 1; i++) {
          const ia = faceIdx[0] * 3, ib = faceIdx[i] * 3, ic = faceIdx[i + 1] * 3;
          bucket.push(
            vertices[ia], vertices[ia + 1], vertices[ia + 2],
            vertices[ib], vertices[ib + 1], vertices[ib + 2],
            vertices[ic], vertices[ic + 1], vertices[ic + 2]
          );
        }
      }
    }

    let totalCoords = 0;
    for (const bucket of groups.values()) totalCoords += bucket.length;
    if (!totalCoords) throw new Error('No measurable OBJ triangles found.');

    const positions = new Float32Array(totalCoords);
    const materialGroups = [];
    let offsetFloats = 0;
    for (const [matName, bucket] of groups.entries()) {
      if (!bucket.length) continue;
      positions.set(bucket, offsetFloats);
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

    const analysis = analyzeTriangleSoup(positions);
    const notes = buildTopologyNotes(analysis, false);
    if (mtllibName && !mtlText) {
      notes.push('Sidecar material file (' + mtllibName + ') was not included — showing neutral shading.');
    }
    return {
      format: 'OBJ',
      formatId: 'obj',
      name: name || 'model.obj',
      bytes: buf.byteLength,
      defaultUnit: 'mm',
      upAxis: 'y',
      unitNote: 'OBJ files depend on the exporting app; switch between mm, cm, m, and in below.',
      rawPositions: positions,
      analysis,
      materialGroups: materialGroups.length > 1 || (materialGroups[0] && materialGroups[0].name !== 'Default') ? materialGroups : null,
      vertexColors: null,
      materialsCount: materialGroups.length,
      imagesCount: 0,
      animationsCount: 0,
      compressed: false,
      notes,
    };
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

  function parsePly(buffer, name) {
    const buf = toArrayBuffer(buffer);
    const bytes = new Uint8Array(buf);
    // Find end_header in ASCII header (scan up to 64 KB)
    const headerScan = decodeText(bytes, Math.min(65536, bytes.length));
    const endMatch = /end_header(?:\r\n|\n|\r)/.exec(headerScan);
    if (!endMatch) throw new Error('Invalid PLY header (missing end_header).');
    const headerText = headerScan.slice(0, endMatch.index);
    const headerByteLen = new TextEncoder().encode(headerScan.slice(0, endMatch.index + endMatch[0].length)).length;

    let format = null;
    const elements = [];
    let currentEl = null;

    for (const rawLine of headerText.split(/\r?\n/)) {
      const line = rawLine.trim();
      if (!line || line.startsWith('comment ') || line.startsWith('obj_info ')) continue;
      const parts = line.split(/\s+/);
      if (parts[0] === 'format') {
        format = parts[1];
      } else if (parts[0] === 'element') {
        currentEl = { name: parts[1], count: parseInt(parts[2], 10), properties: [] };
        elements.push(currentEl);
      } else if (parts[0] === 'property' && currentEl) {
        if (parts[1] === 'list') {
          currentEl.properties.push({ isList: true, countType: parts[2], itemType: parts[3], name: parts[4] });
        } else {
          currentEl.properties.push({ isList: false, type: parts[1], name: parts[2] });
        }
      }
    }

    if (!['ascii', 'binary_little_endian', 'binary_big_endian'].includes(format)) {
      throw new Error('Unsupported PLY format.');
    }
    const vertexEl = elements.find(e => e.name === 'vertex');
    const faceEl = elements.find(e => e.name === 'face');
    if (!vertexEl || !vertexEl.count) throw new Error('PLY has no vertices.');
    if (!faceEl || !faceEl.count) {
      throw new Error('This PLY is a point cloud with no triangle faces. Mesh inspection and conversion require triangle faces.');
    }

    const vCount = vertexEl.count;
    const vx = new Float32Array(vCount);
    const vy = new Float32Array(vCount);
    const vz = new Float32Array(vCount);
    const propNames = vertexEl.properties.map(p => p.name);
    const hasRgb = propNames.includes('red') && propNames.includes('green') && propNames.includes('blue');
    const vc = hasRgb ? new Float32Array(vCount * 3) : null;

    const faces = [];

    if (format === 'ascii') {
      const body = decodeText(bytes.subarray(headerByteLen)).split(/\r?\n/);
      let cursor = 0;
      const nextTokens = () => {
        while (cursor < body.length) {
          const line = body[cursor++].trim();
          if (line) return line.split(/\s+/);
        }
        return null;
      };
      for (const el of elements) {
        for (let i = 0; i < el.count; i++) {
          const toks = nextTokens();
          if (!toks) throw new Error('Unexpected end of ASCII PLY data.');
          if (el.name === 'vertex') {
            let r = 0.78, g = 0.80, b = 0.84;
            for (let p = 0; p < el.properties.length; p++) {
              const prop = el.properties[p];
              const val = Number(toks[p]);
              if (prop.name === 'x') vx[i] = val;
              else if (prop.name === 'y') vy[i] = val;
              else if (prop.name === 'z') vz[i] = val;
              else if (hasRgb && prop.name === 'red') r = prop.type.includes('float') ? val : val / 255;
              else if (hasRgb && prop.name === 'green') g = prop.type.includes('float') ? val : val / 255;
              else if (hasRgb && prop.name === 'blue') b = prop.type.includes('float') ? val : val / 255;
            }
            if (vc) {
              vc[3 * i] = r; vc[3 * i + 1] = g; vc[3 * i + 2] = b;
            }
          } else if (el.name === 'face') {
            const idxProp = el.properties.findIndex(p => p.isList && (p.name === 'vertex_indices' || p.name === 'vertex_index'));
            if (idxProp >= 0) {
              const n = parseInt(toks[idxProp], 10);
              const poly = [];
              for (let k = 0; k < n; k++) poly.push(parseInt(toks[idxProp + 1 + k], 10));
              faces.push(poly);
            }
          }
        }
      }
    } else {
      const little = format === 'binary_little_endian';
      const view = new DataView(buf);
      let off = headerByteLen;
      const readScalar = (typeName) => {
        const spec = PLY_TYPES[typeName];
        if (!spec) throw new Error('Unsupported PLY property type: ' + typeName);
        if (off + spec[0] > buf.byteLength) throw new Error('Truncated binary PLY file.');
        const val = view[spec[1]](off, little);
        off += spec[0];
        return val;
      };
      for (const el of elements) {
        for (let i = 0; i < el.count; i++) {
          if (el.name === 'vertex') {
            let r = 0.78, g = 0.80, b = 0.84;
            for (const prop of el.properties) {
              if (prop.isList) {
                const n = readScalar(prop.countType);
                for (let k = 0; k < n; k++) readScalar(prop.itemType);
                continue;
              }
              const val = readScalar(prop.type);
              if (prop.name === 'x') vx[i] = val;
              else if (prop.name === 'y') vy[i] = val;
              else if (prop.name === 'z') vz[i] = val;
              else if (hasRgb && prop.name === 'red') r = prop.type.includes('float') ? val : val / 255;
              else if (hasRgb && prop.name === 'green') g = prop.type.includes('float') ? val : val / 255;
              else if (hasRgb && prop.name === 'blue') b = prop.type.includes('float') ? val : val / 255;
            }
            if (vc) {
              vc[3 * i] = r; vc[3 * i + 1] = g; vc[3 * i + 2] = b;
            }
          } else if (el.name === 'face') {
            for (const prop of el.properties) {
              if (!prop.isList) {
                readScalar(prop.type);
                continue;
              }
              const n = readScalar(prop.countType);
              const keep = prop.name === 'vertex_indices' || prop.name === 'vertex_index';
              const poly = keep ? [] : null;
              for (let k = 0; k < n; k++) {
                const idx = readScalar(prop.itemType);
                if (poly) poly.push(idx);
              }
              if (poly && poly.length >= 3) faces.push(poly);
            }
          } else {
            for (const prop of el.properties) {
              if (prop.isList) {
                const n = readScalar(prop.countType);
                for (let k = 0; k < n; k++) readScalar(prop.itemType);
              } else {
                readScalar(prop.type);
              }
            }
          }
        }
      }
    }

    let triTotal = 0;
    for (const poly of faces) {
      if (poly.length >= 3) triTotal += poly.length - 2;
    }
    if (!triTotal) throw new Error('PLY has no measurable triangles.');

    const positions = new Float32Array(triTotal * 9);
    const vertexColors = vc ? new Float32Array(triTotal * 9) : null;
    let pOut = 0;
    for (const poly of faces) {
      for (let k = 1; k < poly.length - 1; k++) {
        const a = poly[0], b = poly[k], c = poly[k + 1];
        if (a < 0 || a >= vCount || b < 0 || b >= vCount || c < 0 || c >= vCount) {
          throw new Error('PLY face index out of range.');
        }
        positions[pOut] = vx[a]; positions[pOut + 1] = vy[a]; positions[pOut + 2] = vz[a];
        positions[pOut + 3] = vx[b]; positions[pOut + 4] = vy[b]; positions[pOut + 5] = vz[b];
        positions[pOut + 6] = vx[c]; positions[pOut + 7] = vy[c]; positions[pOut + 8] = vz[c];
        if (vertexColors) {
          vertexColors[pOut] = vc[3 * a]; vertexColors[pOut + 1] = vc[3 * a + 1]; vertexColors[pOut + 2] = vc[3 * a + 2];
          vertexColors[pOut + 3] = vc[3 * b]; vertexColors[pOut + 4] = vc[3 * b + 1]; vertexColors[pOut + 5] = vc[3 * b + 2];
          vertexColors[pOut + 6] = vc[3 * c]; vertexColors[pOut + 7] = vc[3 * c + 1]; vertexColors[pOut + 8] = vc[3 * c + 2];
        }
        pOut += 9;
      }
    }

    const analysis = analyzeTriangleSoup(positions);
    return {
      format: 'PLY (' + format.replaceAll('_', ' ') + ')',
      formatId: 'ply',
      name: name || 'model.ply',
      bytes: buf.byteLength,
      defaultUnit: 'mm',
      upAxis: 'z',
      unitNote: 'PLY files do not declare physical units; defaulted to millimeters.',
      rawPositions: positions,
      analysis,
      materialGroups: null,
      vertexColors,
      materialsCount: 0,
      imagesCount: 0,
      animationsCount: 0,
      compressed: false,
      notes: buildTopologyNotes(analysis, false),
    };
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

  function inspectGlb(buffer, name, overrides) {
    const buf = toArrayBuffer(buffer);
    const view = new DataView(buf);
    if (buf.byteLength < 20 || view.getUint32(0, true) !== 0x46546c67 ||
        view.getUint32(4, true) !== 2 || view.getUint32(16, true) !== 0x4e4f534a) {
      throw new Error('Expected a valid binary glTF 2.0 (.glb) file.');
    }
    const jsonLen = view.getUint32(12, true);
    if (20 + jsonLen > buf.byteLength) throw new Error('Truncated GLB JSON chunk.');
    const doc = JSON.parse(decodeText(new Uint8Array(buf, 20, jsonLen)));
    const binHeaderOff = 20 + jsonLen;
    const hasBin = binHeaderOff + 8 <= buf.byteLength && view.getUint32(binHeaderOff + 4, true) === 0x004e4942;
    const binLen = hasBin ? view.getUint32(binHeaderOff, true) : 0;
    const binStart = binHeaderOff + 8;

    const nodes = doc.nodes || [];
    const scene = doc.scenes && doc.scenes[doc.scene ?? 0];
    const visited = new Set();
    const rawMin = [Infinity, Infinity, Infinity];
    const rawMax = [-Infinity, -Infinity, -Infinity];
    const triChunks = [];
    let compressed = false;
    let estTris = 0;
    let instanced = false;

    const COMPONENT_TYPES = {
      5120: [1, 'getInt8', 127],
      5121: [1, 'getUint8', 255],
      5122: [2, 'getInt16', 32767],
      5123: [2, 'getUint16', 65535],
      5125: [4, 'getUint32', 4294967295],
      5126: [4, 'getFloat32', 1],
    };

    function createAccessorReader(accessorIndex, components) {
      const acc = doc.accessors && doc.accessors[accessorIndex];
      if (!acc) return null;
      const bv = doc.bufferViews && doc.bufferViews[acc.bufferView];
      if (!hasBin || !bv || (bv.buffer ?? 0) !== 0 || acc.sparse || (bv.extensions && bv.extensions.EXT_meshopt_compression)) {
        return null;
      }
      const type = COMPONENT_TYPES[acc.componentType];
      if (!type) return null;
      const stride = bv.byteStride || type[0] * components;
      const base = (bv.byteOffset || 0) + (acc.byteOffset || 0);
      if (acc.count === 0) return () => 0;
      const end = base + stride * (acc.count - 1) + type[0] * components;
      if (end > binLen || binStart + end > buf.byteLength) return null;
      return function (i, comp) {
        const val = view[type[1]](binStart + base + stride * i + type[0] * comp, true);
        return acc.normalized && acc.componentType !== 5126 ? Math.max(-1, val / type[2]) : val;
      };
    }

    function includePoint(pt) {
      for (let k = 0; k < 3; k++) {
        if (Number.isFinite(pt[k])) {
          if (pt[k] < rawMin[k]) rawMin[k] = pt[k];
          if (pt[k] > rawMax[k]) rawMax[k] = pt[k];
        }
      }
    }

    function visit(nodeId, parentMat) {
      const node = nodes[nodeId];
      if (!node || visited.has(nodeId)) return;
      visited.add(nodeId);
      const worldMat = mat4Multiply(parentMat, mat4FromNode(node));
      if (node.extensions && node.extensions.EXT_mesh_gpu_instancing) instanced = true;

      const mesh = node.mesh !== undefined && doc.meshes && doc.meshes[node.mesh];
      if (mesh && Array.isArray(mesh.primitives)) {
        for (const prim of mesh.primitives) {
          const posIdx = prim.attributes && prim.attributes.POSITION;
          const posAcc = posIdx !== undefined && doc.accessors && doc.accessors[posIdx];
          if (!posAcc) continue;
          const idxAcc = prim.indices !== undefined && doc.accessors && doc.accessors[prim.indices];
          const count = idxAcc ? idxAcc.count : posAcc.count;
          const mode = prim.mode === undefined ? 4 : prim.mode;
          const primTris = mode === 4 ? Math.floor(count / 3) : (mode === 5 || mode === 6) ? Math.max(0, count - 2) : 0;
          estTris += primTris;

          const hasDraco = !!(prim.extensions && prim.extensions.KHR_draco_mesh_compression);
          const posRead = !hasDraco ? createAccessorReader(posIdx, 3) : null;
          const idxRead = !hasDraco && idxAcc ? createAccessorReader(prim.indices, 1) : (i => i);

          if (posRead && idxRead && primTris > 0 && !instanced) {
            const chunk = new Float32Array(primTris * 9);
            let out = 0;
            for (let t = 0; t < primTris; t++) {
              let i0, i1, i2;
              if (mode === 4) {
                i0 = idxRead(t * 3, 0); i1 = idxRead(t * 3 + 1, 0); i2 = idxRead(t * 3 + 2, 0);
              } else if (mode === 5) {
                if (t % 2 === 0) {
                  i0 = idxRead(t, 0); i1 = idxRead(t + 1, 0); i2 = idxRead(t + 2, 0);
                } else {
                  i0 = idxRead(t + 1, 0); i1 = idxRead(t, 0); i2 = idxRead(t + 2, 0);
                }
              } else {
                i0 = idxRead(0, 0); i1 = idxRead(t + 1, 0); i2 = idxRead(t + 2, 0);
              }
              const p0 = transformPoint(worldMat, posRead(i0, 0), posRead(i0, 1), posRead(i0, 2));
              const p1 = transformPoint(worldMat, posRead(i1, 0), posRead(i1, 1), posRead(i1, 2));
              const p2 = transformPoint(worldMat, posRead(i2, 0), posRead(i2, 1), posRead(i2, 2));
              includePoint(p0); includePoint(p1); includePoint(p2);
              chunk[out++] = p0[0]; chunk[out++] = p0[1]; chunk[out++] = p0[2];
              chunk[out++] = p1[0]; chunk[out++] = p1[1]; chunk[out++] = p1[2];
              chunk[out++] = p2[0]; chunk[out++] = p2[1]; chunk[out++] = p2[2];
            }
            triChunks.push(chunk);
          } else {
            compressed = compressed || hasDraco || !posRead;
            if (Array.isArray(posAcc.min) && Array.isArray(posAcc.max)) {
              for (let corner = 0; corner < 8; corner++) {
                includePoint(transformPoint(
                  worldMat,
                  (corner & 1 ? posAcc.max : posAcc.min)[0],
                  (corner & 2 ? posAcc.max : posAcc.min)[1],
                  (corner & 4 ? posAcc.max : posAcc.min)[2]
                ));
              }
            }
          }
        }
      }
      for (const childId of node.children || []) visit(childId, worldMat);
    }

    const roots = (scene && scene.nodes) || (nodes.length ? [0] : []);
    for (const rootId of roots) visit(rootId, mat4Identity());

    if (!Number.isFinite(rawMin[0])) {
      throw new Error('No measurable geometry found in the default scene.');
    }

    let rawPositions = null;
    let analysis;
    if (!compressed && triChunks.length) {
      let totalLen = 0;
      for (const c of triChunks) totalLen += c.length;
      rawPositions = new Float32Array(totalLen);
      let at = 0;
      for (const c of triChunks) {
        rawPositions.set(c, at);
        at += c.length;
      }
      analysis = analyzeTriangleSoup(rawPositions);
    } else {
      analysis = {
        triangles: estTris,
        uniqueVertices: null,
        rawMin,
        rawMax,
        surfaceArea: null,
        topologyChecked: false,
        watertight: false,
        openEdges: null,
        nonManifoldEdges: null,
        zeroAreaTriangles: 0,
        rawVolume: null,
      };
    }

    const notes = buildTopologyNotes(analysis, compressed);
    if (instanced) notes.push('Uses GPU instancing; bounds show base mesh.');

    return Object.assign({
      format: 'GLB',
      formatId: 'glb',
      name: name || 'model.glb',
      bytes: buf.byteLength,
      defaultUnit: 'm',
      unitFixed: true,
      upAxis: 'y',
      unitNote: 'glTF / GLB defines 1 unit as 1 meter; switch display units above at any time.',
      rawPositions,
      glbBuffer: buf,
      analysis,
      materialGroups: null,
      vertexColors: null,
      materialsCount: Array.isArray(doc.materials) ? doc.materials.length : 0,
      imagesCount: Array.isArray(doc.images) ? doc.images.length : 0,
      animationsCount: Array.isArray(doc.animations) ? doc.animations.length : 0,
      compressed,
      notes,
    }, overrides || {});
  }

  function buildTopologyNotes(analysis, compressed) {
    const notes = [];
    if (compressed) {
      notes.push('Draco or Meshopt compressed geometry: renders in 3D via Filament; uncompressed triangle inspection and STL export require an uncompressed GLB.');
    } else if (!analysis.topologyChecked) {
      notes.push('Mesh exceeds 2M triangles: topology and watertight volume check skipped to stay responsive.');
    } else if (analysis.watertight) {
      notes.push('Watertight closed mesh: every edge is shared by two oppositely oriented triangles.');
    } else {
      const parts = [];
      if (analysis.openEdges > 0) parts.push(analysis.openEdges.toLocaleString('en-US') + ' open boundary edge' + (analysis.openEdges === 1 ? '' : 's'));
      if (analysis.nonManifoldEdges > 0) parts.push(analysis.nonManifoldEdges.toLocaleString('en-US') + ' non-manifold edge' + (analysis.nonManifoldEdges === 1 ? '' : 's'));
      notes.push('Not watertight (' + (parts.join(', ') || 'open shell') + '): slicers may repair or warn before printing, and volume cannot be measured reliably.');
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

  async function inflateRawBytes(compressed, expectedSize, inflateRawFn) {
    if (typeof inflateRawFn === 'function') {
      const out = await inflateRawFn(compressed);
      return out instanceof Uint8Array ? out : new Uint8Array(out);
    }
    if (typeof DecompressionStream !== 'function') {
      throw new Error('This browser does not support built-in DEFLATE decompression for ZIP/3MF files.');
    }
    const ds = new DecompressionStream('deflate-raw');
    const writer = ds.writable.getWriter();
    const writePromise = writer.write(compressed).then(() => writer.close());
    const reader = ds.readable.getReader();
    const chunks = [];
    let total = 0;
    while (true) {
      const step = await reader.read();
      if (step.done) break;
      total += step.value.byteLength;
      if (total > MAX_ZIP_BYTES || (expectedSize > 0 && total > Math.max(expectedSize * 2, 1024 * 1024))) {
        throw new Error('ZIP entry exceeds safe uncompressed size limit.');
      }
      chunks.push(step.value);
    }
    await writePromise;
    const out = new Uint8Array(total);
    let offset = 0;
    for (const c of chunks) {
      out.set(c, offset);
      offset += c.byteLength;
    }
    return out;
  }

  async function extractZipEntries(buffer, options) {
    const buf = toArrayBuffer(buffer);
    const bytes = new Uint8Array(buf);
    const view = new DataView(buf);
    const eocd = findEocd(bytes);
    if (eocd < 0) throw new Error('Invalid or truncated ZIP archive.');
    const entryCount = view.getUint16(eocd + 10, true);
    const cdSize = view.getUint32(eocd + 12, true);
    const cdOffset = view.getUint32(eocd + 16, true);
    if (entryCount > MAX_ZIP_ENTRIES) throw new Error('ZIP archive contains too many entries.');
    if (cdOffset + cdSize > eocd) throw new Error('Corrupt ZIP central directory.');

    const inflateRawFn = options && options.inflateRaw;
    const filterFn = options && options.filter;
    const entries = new Map();
    let totalOut = 0;
    let at = cdOffset;

    for (let i = 0; i < entryCount; i++) {
      if (at + 46 > eocd || view.getUint32(at, true) !== 0x02014b50) {
        throw new Error('Invalid ZIP central directory header.');
      }
      const flags = view.getUint16(at + 8, true);
      const method = view.getUint16(at + 10, true);
      const compSize = view.getUint32(at + 20, true);
      const uncompSize = view.getUint32(at + 24, true);
      const nameLen = view.getUint16(at + 28, true);
      const extraLen = view.getUint16(at + 30, true);
      const commentLen = view.getUint16(at + 32, true);
      const localOff = view.getUint32(at + 42, true);
      const entryName = decodeText(bytes.subarray(at + 46, at + 46 + nameLen));
      at += 46 + nameLen + extraLen + commentLen;

      if (entryName.endsWith('/') || entryName.startsWith('__MACOSX/')) continue;
      if (filterFn && !filterFn(entryName)) continue;
      if (flags & 1) throw new Error('Encrypted ZIP archives are not supported.');
      if (totalOut + uncompSize > MAX_ZIP_BYTES) throw new Error('ZIP archive exceeds 250 MB uncompressed limit.');

      if (localOff + 30 > cdOffset || view.getUint32(localOff, true) !== 0x04034b50) {
        throw new Error('Corrupt ZIP local file header.');
      }
      const lNameLen = view.getUint16(localOff + 26, true);
      const lExtraLen = view.getUint16(localOff + 28, true);
      const dataStart = localOff + 30 + lNameLen + lExtraLen;
      const dataEnd = dataStart + compSize;
      if (dataEnd > cdOffset) throw new Error('Truncated ZIP entry data.');

      const rawSlice = bytes.subarray(dataStart, dataEnd);
      let decoded;
      if (method === 0) {
        decoded = rawSlice.slice();
      } else if (method === 8) {
        decoded = await inflateRawBytes(rawSlice, uncompSize, inflateRawFn);
      } else {
        throw new Error('Unsupported ZIP compression method (' + method + ').');
      }
      totalOut += decoded.byteLength;
      entries.set(entryName.replace(/^\.?\//, ''), decoded);
    }
    return entries;
  }

  async function readThreeMfUnit(buffer, options) {
    try {
      const entries = await extractZipEntries(buffer, {
        inflateRaw: options && options.inflateRaw,
        filter: name => name.toLowerCase() === '3d/3dmodel.model' || name.toLowerCase().endsWith('.model'),
      });
      const xmlEntry = entries.get('3D/3dmodel.model') || [...entries.values()][0];
      if (!xmlEntry) return null;
      const xmlHead = decodeText(xmlEntry, 2048);
      const match = /<model\b[^>]*\bunit\s*=\s*["']([a-z]+)["']/i.exec(xmlHead);
      const key = match ? match[1].toLowerCase() : 'millimeter';
      return THREEMF_UNIT_MAP[key] || THREEMF_UNIT_MAP.millimeter;
    } catch (_) {
      return null;
    }
  }

  // ─── glTF Packing & Binary GLB Builder ──────────────────────────────────────

  function pad4(n) {
    return (n + 3) & ~3;
  }

  function decodeDataUri(uri) {
    const m = /^data:([^;,]*)((?:;[^;,]*)*?)(;base64)?,(.*)$/i.exec(uri);
    if (!m) throw new Error('Invalid data URI in glTF.');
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

  async function packGltfToGlb(buffer, resolveUri) {
    const buf = toArrayBuffer(buffer);
    let json;
    try {
      json = JSON.parse(decodeText(new Uint8Array(buf)));
    } catch (_) {
      throw new Error('Could not parse glTF JSON.');
    }
    if (!json || typeof json !== 'object' || !json.asset) {
      throw new Error('Invalid glTF 2.0 document.');
    }
    const buffers = Array.isArray(json.buffers) ? json.buffers : [];
    const images = Array.isArray(json.images) ? json.images : [];
    const imagesToPack = images.filter(img => img && typeof img.uri === 'string');

    const getBytes = async (uri) => {
      if (/^data:/i.test(uri)) return decodeDataUri(uri);
      const res = await resolveUri(uri);
      if (!res) throw new Error('Missing companion file: ' + uri);
      return res instanceof Uint8Array ? res : new Uint8Array(toArrayBuffer(res));
    };

    const bufferBytes = await Promise.all(buffers.map(b => {
      if (!b || typeof b.uri !== 'string') throw new Error('glTF buffer is missing its uri.');
      return getBytes(b.uri);
    }));
    const imageBytes = await Promise.all(imagesToPack.map(img => getBytes(img.uri)));

    let total = 0;
    const bufferOffsets = bufferBytes.map(bytes => { const at = total; total = pad4(total + bytes.length); return at; });
    const imageOffsets = imageBytes.map(bytes => { const at = total; total = pad4(total + bytes.length); return at; });
    const bin = new Uint8Array(total);
    bufferBytes.forEach((bytes, i) => bin.set(bytes, bufferOffsets[i]));
    imageBytes.forEach((bytes, i) => bin.set(bytes, imageOffsets[i]));

    json.bufferViews = json.bufferViews || [];
    json.bufferViews.forEach(view => {
      if (!view || typeof view.buffer !== 'number' || view.buffer >= bufferOffsets.length) return;
      view.byteOffset = (view.byteOffset || 0) + bufferOffsets[view.buffer];
      view.buffer = 0;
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

    const jsonBytes = new TextEncoder().encode(JSON.stringify(json));
    const jsonLen = pad4(jsonBytes.length);
    const glbLen = 12 + 8 + jsonLen + (total > 0 ? 8 + total : 0);
    const glb = new Uint8Array(glbLen);
    const dv = new DataView(glb.buffer);
    dv.setUint32(0, 0x46546c67, true);
    dv.setUint32(4, 2, true);
    dv.setUint32(8, glbLen, true);
    dv.setUint32(12, jsonLen, true);
    dv.setUint32(16, 0x4e4f534a, true);
    glb.fill(0x20, 20, 20 + jsonLen);
    glb.set(jsonBytes, 20);
    if (total > 0) {
      dv.setUint32(20 + jsonLen, total, true);
      dv.setUint32(24 + jsonLen, 0x004e4942, true);
      glb.set(bin, 28 + jsonLen);
    }
    return glb;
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
      color: [0.78, 0.80, 0.84],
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

    const jsonBytes = new TextEncoder().encode(JSON.stringify(gltf));
    const jsonLen = pad4(jsonBytes.length);
    const totalLen = 12 + 8 + jsonLen + 8 + totalBin;
    const glb = new Uint8Array(totalLen);
    const dv = new DataView(glb.buffer);
    dv.setUint32(0, 0x46546c67, true);
    dv.setUint32(4, 2, true);
    dv.setUint32(8, totalLen, true);
    dv.setUint32(12, jsonLen, true);
    dv.setUint32(16, 0x4e4f534a, true);
    glb.fill(0x20, 20, 20 + jsonLen);
    glb.set(jsonBytes, 20);
    dv.setUint32(20 + jsonLen, totalBin, true);
    dv.setUint32(24 + jsonLen, 0x004e4942, true);
    glb.set(bin, 28 + jsonLen);
    return glb;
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
    const rootIndices = (scene && scene.nodes) || [];
    const scaledWrapperIdx = doc.nodes.length;
    doc.nodes.push({
      name: 'ScaledRoot',
      scale: [scaleFactor, scaleFactor, scaleFactor],
      children: rootIndices.slice(),
    });
    if (scene) scene.nodes = [scaledWrapperIdx];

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

  function exportGlbBytes(modelState, opts) {
    if (!modelState) throw new Error('No model is loaded.');
    const scaleFactor = Number(opts && opts.scaleFactor) > 0 ? Number(opts.scaleFactor) : 1;
    if (modelState.glbBuffer) {
      return scaleGlbRootNodes(modelState.glbBuffer, scaleFactor);
    }
    if (!modelState.rawPositions) throw new Error('No triangle data available to export.');
    const sourceUnit = (opts && opts.sourceUnit) || modelState.defaultUnit || 'mm';
    const convertToMeters = !(opts && opts.keepRawUnits);
    const baseScale = convertToMeters ? (UNIT_TO_MM[sourceUnit] || 1) / 1000 : 1;
    return buildGlbFromTriangles(modelState.rawPositions, {
      name: modelState.name,
      unitScale: baseScale * scaleFactor,
      zUpToYUp: modelState.upAxis === 'z',
      centerAndGround: !!(opts && opts.centerAndGround),
      materialGroups: modelState.materialGroups,
      vertexColors: modelState.vertexColors,
    });
  }

  function exportBinaryStlBytes(modelState, opts) {
    if (!modelState) throw new Error('No model is loaded.');
    if (modelState.compressed || !modelState.rawPositions) {
      throw new Error('This model uses Draco or Meshopt geometry compression, which cannot be unpacked to STL in the browser.');
    }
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

    for (let t = 0; t < triCount; t++) {
      const s = t * 9;
      const p = new Float32Array(9);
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

  function computeMeasurements(modelState, unitOverride, scalePct) {
    const unit = UNIT_LABELS[unitOverride] || modelState.defaultUnit || 'mm';
    const sourceUnit = modelState.unitFixed ? (modelState.defaultUnit || 'm') : unit;
    const scale = (Number(scalePct) > 0 ? Number(scalePct) : 100) / 100;
    const rawMin = modelState.analysis.rawMin;
    const rawMax = modelState.analysis.rawMax;
    const dx = Math.max(0, rawMax[0] - rawMin[0]) * scale;
    const dy = Math.max(0, rawMax[1] - rawMin[1]) * scale;
    const dz = Math.max(0, rawMax[2] - rawMin[2]) * scale;

    // Normalize axes to Width (X), Depth (front-to-back horizontal), Height (vertical up)
    const rawW = dx;
    const rawD = modelState.upAxis === 'z' ? dy : dz;
    const rawH = modelState.upAxis === 'z' ? dz : dy;

    const factorToMm = UNIT_TO_MM[sourceUnit] || 1;
    const mm = { w: rawW * factorToMm, d: rawD * factorToMm, h: rawH * factorToMm };
    const cm = { w: mm.w / 10, d: mm.d / 10, h: mm.h / 10 };
    const m = { w: mm.w / 1000, d: mm.d / 1000, h: mm.h / 1000 };
    const inches = { w: mm.w / 25.4, d: mm.d / 25.4, h: mm.h / 25.4 };

    const rawVol = modelState.analysis.rawVolume;
    const volumeCm3 = rawVol !== null ? rawVol * Math.pow(scale, 3) * Math.pow(factorToMm / 10, 3) : null;
    const rawArea = modelState.analysis.surfaceArea;
    const areaCm2 = rawArea !== null ? rawArea * Math.pow(scale, 2) * Math.pow(factorToMm / 10, 2) : null;

    return {
      unit,
      scalePct: scale * 100,
      mm,
      cm,
      m,
      in: inches,
      volumeCm3,
      areaCm2,
    };
  }

  function evaluatePrintReadiness(dimsMm, presetId) {
    const plate = PRINTER_PRESETS.find(p => p.id === presetId) || PRINTER_PRESETS[3];
    const w = dimsMm.w, d = dimsMm.d, h = dimsMm.h;
    const fitsDirect = w <= plate.x && d <= plate.y && h <= plate.z;
    const fitsRotated = d <= plate.x && w <= plate.y && h <= plate.z;
    const fits = fitsDirect || fitsRotated;

    const marginDirect = Math.min(plate.x - w, plate.y - d, plate.z - h);
    const marginRotated = Math.min(plate.x - d, plate.y - w, plate.z - h);
    const minMarginMm = Math.max(marginDirect, marginRotated);

    const scaleDirect = Math.min(
      w > 0 ? plate.x / w : Infinity,
      d > 0 ? plate.y / d : Infinity,
      h > 0 ? plate.z / h : Infinity
    );
    const scaleRotated = Math.min(
      d > 0 ? plate.x / d : Infinity,
      w > 0 ? plate.y / w : Infinity,
      h > 0 ? plate.z / h : Infinity
    );
    const bestScale = Math.max(scaleDirect, scaleRotated);
    const maxScalePctToFit = Number.isFinite(bestScale) ? Math.floor(bestScale * 1000) / 10 : 100;

    return {
      plate,
      fits,
      rotatedToFit: !fitsDirect && fitsRotated,
      minMarginMm,
      maxScalePctToFit,
    };
  }

  // ─── Multi-File & Archive Resolver + Full Entry Point ───────────────────────

  function indexFileMap(fileMap) {
    const byLower = new Map();
    for (const [key, val] of fileMap.entries()) {
      const norm = key.replace(/^\.?\//, '');
      byLower.set(norm.toLowerCase(), { key: norm, val });
    }
    return byLower;
  }

  function lookupCompanion(basePath, relUri, fileMap, byLower) {
    const cleanRel = decodeURIComponent(String(relUri || '')).replace(/^\.?\//, '').replace(/\\/g, '/');
    const dir = basePath.includes('/') ? basePath.slice(0, basePath.lastIndexOf('/') + 1) : '';
    const joined = (dir + cleanRel).replace(/\/\.\//g, '/');
    if (fileMap.has(joined)) return fileMap.get(joined);
    const hit = byLower.get(joined.toLowerCase());
    if (hit) return hit.val;
    const baseOnly = cleanRel.slice(cleanRel.lastIndexOf('/') + 1).toLowerCase();
    for (const entry of byLower.values()) {
      if (entry.key.toLowerCase().endsWith('/' + baseOnly) || entry.key.toLowerCase() === baseOnly) {
        return entry.val;
      }
    }
    return null;
  }

  /**
   * Inspect and prepare a model from:
   * - a single file (name, buffer)
   * - or a collection of dropped files (for gltf + bin + textures, or obj + mtl)
   * - or a .zip archive containing one or more 3D files.
   *
   * Returns {
   *   modelState,          // parsed dimensions, topology, notes, raw buffer
   *   previewGlbBytes,     // Uint8Array ready to pass as Blob URL to Filament SceneView
   *   archiveModels,       // when a ZIP holds multiple 3D files, list of entry names
   *   selectedEntry,       // selected entry name inside archive
   * }
   */
  async function inspectAndPrepare(input, helpers) {
    const h = helpers || {};
    let fileMap = new Map();
    let primaryName = input.name || 'model';
    let primaryBuffer = input.buffer ? toArrayBuffer(input.buffer) : null;
    let archiveModels = null;
    let selectedEntry = null;

    if (Array.isArray(input.files) && input.files.length > 0) {
      for (const f of input.files) {
        fileMap.set(f.name, new Uint8Array(toArrayBuffer(f.buffer)));
      }
      if (input.files.length === 1 && extOf(input.files[0].name) === 'zip') {
        primaryName = input.files[0].name;
        primaryBuffer = toArrayBuffer(input.files[0].buffer);
      } else {
        const picked = input.selectedEntry
          ? input.files.find(f => f.name === input.selectedEntry)
          : input.files.find(f => MODEL_EXTENSIONS.has(extOf(f.name))) || input.files[0];
        primaryName = picked.name;
        primaryBuffer = toArrayBuffer(picked.buffer);
      }
    }

    let fmt = sniffFormat(primaryBuffer, primaryName);
    if (fmt === 'zip') {
      const zipEntries = await extractZipEntries(primaryBuffer, { inflateRaw: h.inflateRaw });
      const candidates = [...zipEntries.keys()].filter(k => MODEL_EXTENSIONS.has(extOf(k)));
      if (!candidates.length) {
        throw new Error('This ZIP archive does not contain a .glb, .gltf, .3mf, .stl, .obj, or .ply file.');
      }
      candidates.sort((a, b) => {
        const score = (n) => ({ glb: 0, '3mf': 1, stl: 2, obj: 3, gltf: 4, ply: 5 }[extOf(n)] ?? 9);
        return score(a) - score(b);
      });
      archiveModels = candidates;
      selectedEntry = (input.selectedEntry && zipEntries.has(input.selectedEntry)) ? input.selectedEntry : candidates[0];
      fileMap = zipEntries;
      primaryName = selectedEntry;
      primaryBuffer = toArrayBuffer(zipEntries.get(selectedEntry));
      fmt = sniffFormat(primaryBuffer, primaryName);
    }

    const byLower = indexFileMap(fileMap);

    if (fmt === 'stl') {
      const modelState = parseStl(primaryBuffer, primaryName);
      const previewGlbBytes = buildGlbFromTriangles(modelState.rawPositions, {
        name: primaryName,
        unitScale: 0.001,
        zUpToYUp: true,
        centerAndGround: true,
      });
      return { modelState, previewGlbBytes, archiveModels, selectedEntry };
    }

    if (fmt === 'obj') {
      const objText = decodeText(new Uint8Array(primaryBuffer), 8192);
      const mtlMatch = /^\s*mtllib\s+(.+)$/mi.exec(objText);
      let mtlText = '';
      if (mtlMatch) {
        const mtlBytes = lookupCompanion(primaryName, mtlMatch[1].trim(), fileMap, byLower);
        if (mtlBytes) mtlText = decodeText(mtlBytes);
      } else {
        const fallbackMtl = [...byLower.values()].find(e => e.key.toLowerCase().endsWith('.mtl'));
        if (fallbackMtl) mtlText = decodeText(fallbackMtl.val);
      }
      const modelState = parseObj(primaryBuffer, primaryName, mtlText);
      const previewGlbBytes = buildGlbFromTriangles(modelState.rawPositions, {
        name: primaryName,
        unitScale: 0.001,
        zUpToYUp: false,
        centerAndGround: true,
        materialGroups: modelState.materialGroups,
      });
      return { modelState, previewGlbBytes, archiveModels, selectedEntry };
    }

    if (fmt === 'ply') {
      const modelState = parsePly(primaryBuffer, primaryName);
      const previewGlbBytes = buildGlbFromTriangles(modelState.rawPositions, {
        name: primaryName,
        unitScale: 0.001,
        zUpToYUp: true,
        centerAndGround: true,
        vertexColors: modelState.vertexColors,
      });
      return { modelState, previewGlbBytes, archiveModels, selectedEntry };
    }

    if (fmt === '3mf') {
      if (typeof h.threeMfToGlb !== 'function') {
        throw new Error('3MF converter is not available.');
      }
      const unitInfo = await readThreeMfUnit(primaryBuffer, { inflateRaw: h.inflateRaw });
      const rawGlb = h.threeMfToGlb(primaryBuffer);
      const glbBuf = toArrayBuffer(rawGlb);
      const glbBytes = new Uint8Array(glbBuf);
      // ThreeMfLoader converts authored units -> meters & Z-up -> Y-up
      const modelState = inspectGlb(glbBuf, primaryName, {
        format: '3MF',
        formatId: '3mf',
        bytes: primaryBuffer.byteLength,
        unitNote: unitInfo
          ? '3MF declares ' + unitInfo.label + ' units; converted locally to meters and Y-up via SceneView ThreeMfLoader.'
          : 'Converted locally from 3MF to GLB in your browser via SceneView ThreeMfLoader.',
      });
      return { modelState, previewGlbBytes: glbBytes, archiveModels, selectedEntry };
    }

    if (fmt === 'gltf') {
      const packedBytes = await packGltfToGlb(primaryBuffer, async (uri) => {
        const local = lookupCompanion(primaryName, uri, fileMap, byLower);
        if (local) return local;
        if (typeof h.fetchCompanion === 'function') return h.fetchCompanion(uri);
        return null;
      });
      const glbBuf = toArrayBuffer(packedBytes);
      const modelState = inspectGlb(glbBuf, primaryName, {
        format: 'glTF',
        formatId: 'gltf',
        bytes: primaryBuffer.byteLength,
      });
      return { modelState, previewGlbBytes: packedBytes, archiveModels, selectedEntry };
    }

    if (fmt === 'glb') {
      const glbBytes = new Uint8Array(primaryBuffer);
      const modelState = inspectGlb(primaryBuffer, primaryName);
      return { modelState, previewGlbBytes: glbBytes, archiveModels, selectedEntry };
    }

    throw new Error('Format not supported. Choose a .glb, .gltf, .3mf, .stl, .obj, .ply, or .zip file.');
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
    buildGlbFromTriangles,
    exportGlbBytes,
    exportBinaryStlBytes,
    computeMeasurements,
    evaluatePrintReadiness,
    inspectAndPrepare,
    createSampleBracketStl,
  };
});

// Recompute crease-aware smooth normals on the given materials (in place, before join).
export async function smoothNormals(doc, materialNames, creaseDeg = 40) {
  const cosT = Math.cos(creaseDeg * Math.PI / 180);
  for (const mesh of doc.getRoot().listMeshes()) for (const prim of mesh.listPrimitives()) {
    if (!materialNames.includes(prim.getMaterial()?.getName())) continue;
    const pos = prim.getAttribute('POSITION'), idx = prim.getIndices();
    const n = idx ? idx.getCount() : pos.getCount();
    const P = i => pos.getElement(i, []);
    const corners = []; // [vertexIndex] per corner
    for (let t = 0; t < n; t++) corners.push(idx ? idx.getScalar(t) : t);
    const fn = [], fa = [];
    for (let f = 0; f < n / 3; f++) {
      const a = P(corners[3*f]), b = P(corners[3*f+1]), c = P(corners[3*f+2]);
      const u = [b[0]-a[0], b[1]-a[1], b[2]-a[2]], v = [c[0]-a[0], c[1]-a[1], c[2]-a[2]];
      const x = [u[1]*v[2]-u[2]*v[1], u[2]*v[0]-u[0]*v[2], u[0]*v[1]-u[1]*v[0]];
      const l = Math.hypot(...x) || 1e-12; fn.push([x[0]/l, x[1]/l, x[2]/l]); fa.push(l);
    }
    const key = p => p.map(v => Math.round(v * 1e5)).join(',');
    const byPos = new Map();
    for (let k = 0; k < n; k++) { const kk = key(P(corners[k])); if (!byPos.has(kk)) byPos.set(kk, []); byPos.get(kk).push(Math.floor(k / 3)); }
    const out = new Float32Array(n * 3);
    for (let k = 0; k < n; k++) {
      const f0 = Math.floor(k / 3), n0 = fn[f0]; const s = [0, 0, 0];
      for (const f of byPos.get(key(P(corners[k])))) { const nf = fn[f]; if (nf[0]*n0[0]+nf[1]*n0[1]+nf[2]*n0[2] >= cosT) { s[0] += nf[0]*fa[f]; s[1] += nf[1]*fa[f]; s[2] += nf[2]*fa[f]; } }
      const l = Math.hypot(...s) || 1; out.set([s[0]/l, s[1]/l, s[2]/l], k * 3);
    }
    // per-corner attributes: expand every attribute to one vertex per corner
    for (const sem of prim.listSemantics()) {
      const acc = prim.getAttribute(sem), size = acc.getElementSize(), src = acc.getArray();
      const dst = new src.constructor(n * size);
      for (let k = 0; k < n; k++) for (let c = 0; c < size; c++) dst[k*size+c] = src[corners[k]*size+c];
      const copy = doc.createAccessor().setType(acc.getType()).setArray(dst).setNormalized(acc.getNormalized()).setBuffer(acc.getBuffer());
      prim.setAttribute(sem, copy);
    }
    const normal = doc.createAccessor().setType('VEC3').setArray(out).setBuffer(pos.getBuffer());
    prim.setAttribute('NORMAL', normal);
    if (idx) prim.setIndices(null);
  }
}

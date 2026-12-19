// Run from repository root: node --test tools/test-16kb-analyzer.cjs
// Exercises the pure-JS browser 16 KB ELF64/RELRO/ZIP/BundleConfig + Gradle analyzer
// against real binary ELF64 headers, ZIP/APK/AAB/AAR archives, and Gradle/TOML configs.
const assert = require("node:assert/strict");
const { test } = require("node:test");
const { deflateRawSync } = require("node:zlib");
const {
  parseElf64Alignment,
  parseBundleConfig,
  analyzeArchive,
  analyzeGradleText,
  formatMarkdownReport,
} = require("../website-static/assets/16kb-analyzer.js");

/**
 * Build a minimal ELF64 little-endian shared library.
 * `loads` can be numbers (p_align) or objects `{ align, flags, vaddr, memsz }`.
 * Optional `relro: { vaddr, memsz }`.
 */
function makeElf64(loads, { bits = 64, relro = null } = {}) {
  const phoff = 64;
  const phentsize = 56;
  const phnum = loads.length + (relro ? 1 : 0);
  const buf = Buffer.alloc(phoff + phnum * phentsize + 64);
  buf[0] = 0x7f;
  buf[1] = 0x45;
  buf[2] = 0x4c;
  buf[3] = 0x46;
  buf[4] = bits === 64 ? 2 : 1;
  buf[5] = 1; // LE
  buf[6] = 1;
  if (bits === 64) {
    buf.writeUInt16LE(3, 16); // ET_DYN
    buf.writeUInt16LE(183, 18); // EM_AARCH64
    buf.writeBigUInt64LE(BigInt(phoff), 32);
    buf.writeUInt16LE(phentsize, 54);
    buf.writeUInt16LE(phnum, 56);
    for (let i = 0; i < loads.length; i++) {
      const spec =
        typeof loads[i] === "number"
          ? { align: loads[i], flags: 5, vaddr: i * 0x4000, memsz: 0x1000 }
          : loads[i];
      const off = phoff + i * phentsize;
      buf.writeUInt32LE(1, off); // PT_LOAD
      buf.writeUInt32LE(spec.flags ?? 5, off + 4);
      buf.writeBigUInt64LE(BigInt(spec.offset ?? spec.vaddr), off + 8);
      buf.writeBigUInt64LE(BigInt(spec.vaddr), off + 16);
      buf.writeBigUInt64LE(BigInt(spec.memsz), off + 40);
      buf.writeBigUInt64LE(BigInt(spec.align), off + 48);
    }
    if (relro) {
      const off = phoff + loads.length * phentsize;
      buf.writeUInt32LE(0x6474e552, off); // PT_GNU_RELRO
      buf.writeUInt32LE(4, off + 4); // PF_R
      buf.writeBigUInt64LE(BigInt(relro.vaddr), off + 8);
      buf.writeBigUInt64LE(BigInt(relro.vaddr), off + 16);
      buf.writeBigUInt64LE(BigInt(relro.memsz), off + 40);
      buf.writeBigUInt64LE(1n, off + 48);
    }
  }
  return new Uint8Array(buf);
}

/** Encode a protobuf varint. */
function pbVarint(n) {
  const out = [];
  let v = n;
  while (v >= 0x80) {
    out.push((v & 0x7f) | 0x80);
    v = Math.floor(v / 128);
  }
  out.push(v);
  return Buffer.from(out);
}
function pbBytes(fieldNum, buf) {
  return Buffer.concat([pbVarint((fieldNum << 3) | 2), pbVarint(buf.length), buf]);
}
function pbVarField(fieldNum, val) {
  return Buffer.concat([pbVarint((fieldNum << 3) | 0), pbVarint(val)]);
}

/** Build a realistic BundleConfig.pb binary protobuf matching google/bundletool config.proto. */
function makeBundleConfig({ bundletoolVersion, uncompressEnabled, alignment } = {}) {
  const parts = [];
  if (bundletoolVersion) {
    parts.push(pbBytes(1, pbBytes(2, Buffer.from(bundletoolVersion, "utf8"))));
  }
  if (uncompressEnabled !== undefined || alignment !== undefined) {
    const uncomp = [];
    if (uncompressEnabled !== undefined) {
      uncomp.push(pbVarField(1, uncompressEnabled ? 1 : 0));
    }
    if (alignment !== undefined) {
      uncomp.push(pbVarField(2, alignment));
    }
    const opts = pbBytes(2, Buffer.concat(uncomp));
    parts.push(pbBytes(2, opts));
  }
  return new Uint8Array(Buffer.concat(parts));
}

/** Build a valid ZIP archive with optional 16 KB padding or forced 4 KB misalignment. */
function makeZip(items) {
  const parts = [];
  const cdEntries = [];
  let offset = 0;

  for (const item of items) {
    const nameBuf = Buffer.from(item.name, "utf8");
    const rawData = Buffer.from(item.data);
    const compressed = Boolean(item.compress);
    const payload = compressed ? deflateRawSync(rawData) : rawData;
    const method = compressed ? 8 : 0;

    let extraLen = 0;
    if (item.alignTo && !compressed) {
      const baseDataOffset = offset + 30 + nameBuf.length;
      const rem = baseDataOffset % item.alignTo;
      extraLen = rem === 0 ? 0 : item.alignTo - rem;
    } else if (item.forceMisaligned16k && !compressed) {
      const baseDataOffset = offset + 30 + nameBuf.length;
      const rem4k = baseDataOffset % 4096;
      extraLen = rem4k === 0 ? 0 : 4096 - rem4k;
      if ((baseDataOffset + extraLen) % 16384 === 0) extraLen += 4096;
    }

    const lfh = Buffer.alloc(30 + nameBuf.length + extraLen);
    lfh.writeUInt32LE(0x04034b50, 0);
    lfh.writeUInt16LE(20, 4);
    lfh.writeUInt16LE(method, 8);
    lfh.writeUInt32LE(payload.length, 18);
    lfh.writeUInt32LE(rawData.length, 22);
    lfh.writeUInt16LE(nameBuf.length, 26);
    lfh.writeUInt16LE(extraLen, 28);
    nameBuf.copy(lfh, 30);

    const localOffset = offset;
    parts.push(lfh, payload);
    offset += lfh.length + payload.length;

    const cd = Buffer.alloc(46 + nameBuf.length);
    cd.writeUInt32LE(0x02014b50, 0);
    cd.writeUInt16LE(20, 4);
    cd.writeUInt16LE(20, 6);
    cd.writeUInt16LE(method, 10);
    cd.writeUInt32LE(payload.length, 20);
    cd.writeUInt32LE(rawData.length, 24);
    cd.writeUInt16LE(nameBuf.length, 28);
    cd.writeUInt32LE(localOffset, 42);
    nameBuf.copy(cd, 46);
    cdEntries.push(cd);
  }

  const cdOffset = offset;
  const cdBuf = Buffer.concat(cdEntries);
  parts.push(cdBuf);
  offset += cdBuf.length;

  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(items.length, 8);
  eocd.writeUInt16LE(items.length, 10);
  eocd.writeUInt32LE(cdBuf.length, 12);
  eocd.writeUInt32LE(cdOffset, 16);
  parts.push(eocd);

  return new Uint8Array(Buffer.concat(parts));
}

// ─── ELF64 + RELRO tests ─────────────────────────────────────────────────────

test("parseElf64Alignment distinguishes 4 KB vs 16 KB PT_LOAD segments and 32-bit ELF", () => {
  const elf4k = parseElf64Alignment(makeElf64([4096, 4096]));
  assert.equal(elf4k.ok, true);
  assert.equal(elf4k.aligned16k, false);
  assert.equal(elf4k.minLoadAlign, 4096);

  const elfMixed = parseElf64Alignment(makeElf64([16384, 4096]));
  assert.equal(elfMixed.ok, true);
  assert.equal(elfMixed.aligned16k, false);

  const elf16k = parseElf64Alignment(makeElf64([16384, 65536]));
  assert.equal(elf16k.ok, true);
  assert.equal(elf16k.aligned16k, true);
  assert.equal(elf16k.relroAligned16k, true);

  const elf32 = parseElf64Alignment(makeElf64([], { bits: 32 }));
  assert.equal(elf32.ok, true);
  assert.equal(elf32.isElf64, false);
  assert.equal(elf32.bits, 32);
});

test("parseElf64Alignment catches misaligned GNU_RELRO sharing writable LOAD page, while accepting AndroidX end-of-LOAD RELRO", () => {
  // Real bug: single RW LOAD segment 0x4000..0x6500, GNU_RELRO ends at 0x5000 (not 16 KB aligned, writable data follows!)
  const badRelro = parseElf64Alignment(
    makeElf64([{ align: 16384, flags: 6, vaddr: 0x4000, memsz: 0x2500 }], {
      relro: { vaddr: 0x4000, memsz: 0x1000 },
    })
  );
  assert.equal(badRelro.ok, true);
  assert.equal(badRelro.aligned16k, true);
  assert.equal(badRelro.relroAligned16k, false);

  // AndroidX libandroidx.graphics.path.so pattern: RW LOAD ends at 0x5fd0, RELRO rounded up to 0x6000 (>= load end), separate RW LOAD at 0x9fd0
  const androidXOk = parseElf64Alignment(
    makeElf64(
      [
        { align: 16384, flags: 5, vaddr: 0x0, memsz: 0x1c40 },
        { align: 16384, flags: 6, vaddr: 0x5c40, memsz: 0x390 },
        { align: 16384, flags: 6, vaddr: 0x9fd0, memsz: 0x10 },
      ],
      { relro: { vaddr: 0x5c40, memsz: 0x3c0 } }
    )
  );
  assert.equal(androidXOk.ok, true);
  assert.equal(androidXOk.aligned16k, true);
  assert.equal(androidXOk.relroAligned16k, true);
});

// ─── BundleConfig.pb + AAB tests (Codex finding #1) ──────────────────────────

test("parseBundleConfig + analyzeArchive catches AGP 8.3-8.5 AAB with 16 KB .so but 4 KB BundleConfig.pb", async () => {
  const bcAgp84 = makeBundleConfig({ bundletoolVersion: "1.15.7" });
  const parsed = parseBundleConfig(bcAgp84);
  assert.equal(parsed.ok, true);
  assert.equal(parsed.effectiveUncompress, true);
  assert.equal(parsed.effectiveAlignment, "PAGE_ALIGNMENT_4K");
  assert.equal(parsed.status, "fail");

  const aabFail = makeZip([
    { name: "BundleConfig.pb", data: bcAgp84, compress: true },
    { name: "base/manifest/AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "base/lib/arm64-v8a/libfilament-jni.so", data: makeElf64([16384]), compress: true },
  ]);
  const resFail = await analyzeArchive(aabFail, { fileName: "agp84-release.aab" });
  assert.equal(resFail.archiveKind, "aab");
  assert.equal(resFail.verdict, "fail");
  assert.equal(resFail.summary.aabAlignFail, true);
  assert.match(resFail.recommendations.headline, /PAGE_ALIGNMENT_4K/);
});

test("analyzeArchive passes AAB with bundletool 1.17.1 (PAGE_ALIGNMENT_16K) or compressed native libs", async () => {
  const bcAgp851 = makeBundleConfig({ bundletoolVersion: "1.17.1", uncompressEnabled: true, alignment: 2 });
  const aabOk = makeZip([
    { name: "BundleConfig.pb", data: bcAgp851, compress: true },
    { name: "base/manifest/AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "base/lib/arm64-v8a/libfilament-jni.so", data: makeElf64([16384]), compress: true },
  ]);
  const resOk = await analyzeArchive(aabOk, { fileName: "agp87-release.aab" });
  assert.equal(resOk.verdict, "pass");
  assert.equal(resOk.bundleConfig.effectiveAlignment, "PAGE_ALIGNMENT_16K");

  // Compressed native libs (useLegacyPackaging=true) on older bundletool passes AAB alignment
  const bcCompressed = makeBundleConfig({ bundletoolVersion: "1.15.7", uncompressEnabled: false });
  const aabComp = makeZip([
    { name: "BundleConfig.pb", data: bcCompressed, compress: true },
    { name: "base/manifest/AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "base/lib/arm64-v8a/libfilament-jni.so", data: makeElf64([16384]), compress: true },
  ]);
  const resComp = await analyzeArchive(aabComp, { fileName: "legacy-compressed.aab" });
  assert.equal(resComp.verdict, "pass");
  assert.equal(resComp.bundleConfig.status, "compressed");
});

test("analyzeArchive warns honestly when AAB lacks BundleConfig.pb", async () => {
  const aabNoConfig = makeZip([
    { name: "base/manifest/AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "base/lib/arm64-v8a/libfilament-jni.so", data: makeElf64([16384]), compress: true },
  ]);
  const res = await analyzeArchive(aabNoConfig, { fileName: "stripped.aab" });
  assert.equal(res.verdict, "warning");
  assert.match(res.recommendations.headline, /could not be confirmed/i);
  assert.match(res.recommendations.bullets.join(" "), /bundletool dump config/);
});

// ─── APK / AAR / Edge-case archive tests (Codex finding #6 + new) ────────────

test("analyzeArchive passes a properly 16 KB ELF + 16 KB ZIP aligned APK", async () => {
  const apk = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "lib/arm64-v8a/libfilament-jni.so", data: makeElf64([16384, 16384]), alignTo: 16384 },
    { name: "lib/arm64-v8a/libarcore_sdk_jni.so", data: makeElf64([16384]), alignTo: 16384 },
    { name: "lib/armeabi-v7a/libfilament-jni.so", data: makeElf64([], { bits: 32 }) },
  ]);

  const res = await analyzeArchive(apk, { fileName: "app-release.apk" });
  assert.equal(res.verdict, "pass");
  assert.equal(res.summary.libs64Count, 2);
  assert.equal(res.summary.passed64Count, 2);
  assert.equal(res.libraries.find((l) => l.abi === "armeabi-v7a").status, "exempt-32bit");
});

test("analyzeArchive catches archived Google Sceneform 4 KB .so + .sfb inside compressed APK", async () => {
  const apk = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "assets/models/chair.sfb", data: Buffer.from("sfbdata") },
    { name: "lib/arm64-v8a/libconverter_jni.so", data: makeElf64([4096]), compress: true },
    { name: "lib/arm64-v8a/libfilament-jni.so", data: makeElf64([4096]), compress: true },
  ]);

  const res = await analyzeArchive(apk, { fileName: "retail-ar.apk" });
  assert.equal(res.verdict, "fail");
  assert.equal(res.summary.elfFailCount, 2);
  assert.equal(res.summary.sfbCount, 1);
  assert.equal(res.recommendations.path, "sceneform-1.24-free");
  assert.equal(res.recommendations.showPaidMigration, true);
  assert.match(res.recommendations.bullets.join(" "), /1\.24\.1/);
  assert.match(res.recommendations.bullets.join(" "), /sfb2glb\.py/);

  const md = formatMarkdownReport(res);
  assert.match(md, /libconverter_jni\.so/);
  assert.match(md, /developer\.android\.com\/guide\/practices\/page-sizes/);
});

test("analyzeArchive catches AGP < 8.5.1 trap: 16 KB ELF binary stored at 4 KB ZIP offset in APK", async () => {
  const apk = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    {
      name: "lib/arm64-v8a/libfilament-jni.so",
      data: makeElf64([16384]),
      forceMisaligned16k: true,
    },
  ]);

  const res = await analyzeArchive(apk, { fileName: "agp83-release.apk" });
  assert.equal(res.verdict, "fail");
  assert.equal(res.summary.elfFailCount, 0);
  assert.equal(res.summary.zipAlignFailCount, 1);
  assert.equal(res.recommendations.path, "upgrade-agp");
});

test("analyzeArchive reports unreadable .so honestly as warning instead of false Play rejection (Codex #6)", async () => {
  const apk = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "lib/arm64-v8a/libcorrupt.so", data: Buffer.from("not-an-elf-binary"), alignTo: 16384 },
  ]);
  const res = await analyzeArchive(apk, { fileName: "broken-so.apk" });
  assert.equal(res.verdict, "warning");
  assert.equal(res.summary.parseErrorCount, 1);
  assert.doesNotMatch(res.recommendations.headline, /Fails Feb 1|0 64-bit/);
  assert.match(res.recommendations.headline, /Could not inspect 1 of 1/);
});

test("analyzeArchive does not falsely declare a random non-Android ZIP or 32-bit-only APK as 16 KB ready", async () => {
  const randomZip = makeZip([{ name: "README.txt", data: Buffer.from("hello") }]);
  const resZip = await analyzeArchive(randomZip, { fileName: "notes.zip" });
  assert.equal(resZip.verdict, "not-android-archive");

  const split32 = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "lib/armeabi-v7a/libfoo.so", data: makeElf64([], { bits: 32 }) },
  ]);
  const res32 = await analyzeArchive(split32, { fileName: "split-armeabi-v7a.apk" });
  assert.equal(res32.verdict, "warning");
  assert.match(res32.recommendations.headline, /Only 1 32-bit native library found/);
});

test("analyzeArchive inspects AAR archives (jni/<abi>/*.so) accurately", async () => {
  const aar = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "jni/arm64-v8a/libfilament-jni.so", data: makeElf64([4096]), compress: true },
  ]);

  const res = await analyzeArchive(aar, { fileName: "filament-android-1.21.1.aar" });
  assert.equal(res.archiveKind, "aar");
  assert.equal(res.verdict, "fail");
  assert.equal(res.summary.elfFailCount, 1);
  assert.equal(res.summary.zipAlignFailCount, 0);
});

// ─── Gradle / Version Catalog tests (Codex findings #3, #4, #5) ──────────────

test("analyzeGradleText flags Google Sceneform 1.17.1 + AGP 8.3.2 with free 1.24.1 upgrade path and SceneView 4.x option", () => {
  const gradle = `
    plugins { id("com.android.application") version "8.3.2" }
    android { compileSdk = 35 }
    dependencies {
      implementation("com.google.ar.sceneform.ux:sceneform-ux:1.17.1")
      implementation("com.google.ar.sceneform:assets:1.17.1")
    }
  `;
  const res = analyzeGradleText(gradle);
  assert.equal(res.verdict, "fail");
  assert.equal(res.agpVersion, "8.3.2");
  assert.equal(res.recommendations.path, "sceneform-1.24-free");
  assert.match(res.recommendations.snippet, /1\.24\.1/);
  assert.match(res.recommendations.bullets.join(" "), /sfb2glb\.py/);
  assert.ok(res.findings.some((f) => f.category === "google-sceneform" && f.status === "fail"));
  assert.ok(res.findings.some((f) => f.category === "agp" && f.status === "fail"));
});

test("analyzeGradleText gives SceneView 2.0.1-2.2.1 the free 2.3.4 upgrade, and sends older releases to 4.x", () => {
  const upgrade = (coordinate) => analyzeGradleText(`dependencies { implementation("${coordinate}") }`);

  for (const version of ["2.0.1", "2.0.4", "2.1.1", "2.2.1"]) {
    const res = upgrade(`io.github.sceneview:arsceneview:${version}`);
    assert.equal(res.verdict, "fail", version);
    assert.equal(res.findings[0].category, "sceneview-20-22", version);
    assert.equal(res.recommendations.path, "sceneview-2.3.4-free", version);
    assert.equal(res.recommendations.snippet, 'implementation("io.github.sceneview:arsceneview:2.3.4")');
  }
  assert.match(upgrade("io.github.sceneview:sceneview:2.2.1").recommendations.snippet, /:sceneview:2\.3\.4/);

  for (const version of ["0.10.2", "1.2.6", "2.0.0"]) {
    const res = upgrade(`io.github.sceneview:arsceneview:${version}`);
    assert.equal(res.verdict, "fail", version);
    assert.equal(res.recommendations.path, "migrate-sceneview-4x", version);
    assert.equal(res.recommendations.snippet, "");
  }
  assert.equal(upgrade("io.github.sceneview:arsceneview:2.3.4").verdict, "verify-apk");
});

test("analyzeGradleText does NOT duplicate SceneView 2.3.0 TOML module as unresolved (Codex #3)", () => {
  const toml = `
    [versions]
    sceneview = "2.3.0"

    [libraries]
    arsceneview = { module = "io.github.sceneview:arsceneview", version.ref = "sceneview" }
  `;
  const res = analyzeGradleText(toml);
  assert.equal(res.findings.length, 1);
  assert.equal(res.findings[0].version, "2.3.0");
  assert.equal(res.findings[0].status, "ok-dep");
  // Gradle text NEVER claims full-app pass: always asks to verify APK/AAB
  assert.equal(res.verdict, "verify-apk");
});

test("analyzeGradleText treats version ranges like [2.2,2.3[ as unresolved (Codex #1) and strips trailing comments (Codex #3)", () => {
  const rangeToml = `
    [versions]
    sceneview = "[2.2,2.3["

    [libraries]
    arsceneview = { module = "io.github.sceneview:arsceneview", version.ref = "sceneview" }
  `;
  const resRange = analyzeGradleText(rangeToml);
  assert.equal(resRange.verdict, "verify-apk");
  assert.equal(resRange.findings.length, 1);
  assert.equal(resRange.findings[0].version, null);
  assert.equal(resRange.findings[0].status, "warning");
  assert.match(resRange.findings[0].reason, /range|variable|not resolved/i);

  // Trailing end-of-line comments (// and #) mentioning an old version must NOT trigger a false failure
  const commentedGradle = `
    dependencies {
      implementation("io.github.sceneview:arsceneview:4.82.0") // migrated from "io.github.sceneview:arsceneview:2.2.1"
    }
  `;
  const resComment = analyzeGradleText(commentedGradle);
  assert.equal(resComment.verdict, "verify-apk");
  assert.equal(resComment.findings.length, 1);
  assert.equal(resComment.findings[0].version, "4.82.0");
  assert.equal(resComment.findings[0].status, "ok-dep");

  const commentedToml = `
    [libraries]
    sceneview = "io.github.sceneview:arsceneview:4.82.0" # replaced "com.google.ar.sceneform:core:1.17.1"
  `;
  const resTomlComment = analyzeGradleText(commentedToml);
  assert.equal(resTomlComment.verdict, "verify-apk");
  assert.equal(resTomlComment.findings.length, 1);
  assert.equal(resTomlComment.findings[0].version, "4.82.0");
});

test("analyzeArchive rejects corrupted or truncated ZIP Central Directory instead of claiming no native code (Codex #7)", async () => {
  const validApk = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "lib/arm64-v8a/libfilament-jni.so", data: makeElf64([4096]), compress: true },
  ]);
  // Corrupt the signature of the 2nd Central Directory entry (so entry #1 AndroidManifest.xml reads, entry #2 is corrupted)
  const corrupted = new Uint8Array(validApk);
  let cdSigCount = 0;
  for (let i = 0; i < corrupted.length - 4; i++) {
    if (
      corrupted[i] === 0x50 &&
      corrupted[i + 1] === 0x4b &&
      corrupted[i + 2] === 0x01 &&
      corrupted[i + 3] === 0x02
    ) {
      cdSigCount++;
      if (cdSigCount === 2) {
        corrupted[i] = 0x00; // corrupt 2nd CD entry signature
        break;
      }
    }
  }
  assert.equal(cdSigCount, 2);
  await assert.rejects(() => analyzeArchive(corrupted, { fileName: "corrupted.apk" }), /Corrupted ZIP Central Directory/);
});

test("recommendations use clean singular/plural grammar and accurate 'below' table direction", async () => {
  const apkOneFail = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    { name: "lib/arm64-v8a/libcustom.so", data: makeElf64([4096]), alignTo: 16384 },
  ]);
  const res = await analyzeArchive(apkOneFail, { fileName: "one-fail.apk" });
  assert.doesNotMatch(res.recommendations.headline, /\(ies\)|\(s\)/);
  assert.match(res.recommendations.headline, /1 64-bit native library is not 16 KB compliant/);
  assert.match(res.recommendations.bullets.join(" "), /red \.so file below/);
  assert.doesNotMatch(res.recommendations.bullets.join(" "), /red \.so file above/);
});

test("analyzeGradleText supports TOML shorthand string form and rich version tables (Codex #4)", () => {
  const toml = `
    [versions]
    sf = { strictly = "1.24.0" }

    [libraries]
    sceneview = "io.github.sceneview:arsceneview:2.2.1"
    sceneform = { module = "com.gorisse.thomas.sceneform:sceneform", version.ref = "sf" }

    [plugins]
    android-app = "com.android.application:8.7.2"
  `;
  const res = analyzeGradleText(toml);
  assert.equal(res.verdict, "fail");
  assert.equal(res.agpVersion, "8.7.2");
  assert.ok(res.findings.some((f) => f.coordinate === "io.github.sceneview:arsceneview:2.2.1" && f.status === "fail"));
  assert.ok(res.findings.some((f) => f.coordinate === "com.gorisse.thomas.sceneform:sceneform:1.24.0" && f.status === "ok-dep"));
});

test("analyzeGradleText does not mark AGP 8.3.2 as hard blocker when useLegacyPackaging = true (Codex #5)", () => {
  const gradle = `
    plugins { id("com.android.application") version "8.3.2" }
    android {
      packaging { jniLibs { useLegacyPackaging = true } }
    }
    dependencies {
      implementation("com.gorisse.thomas.sceneform:sceneform:1.24.0")
    }
  `;
  const res = analyzeGradleText(gradle);
  assert.equal(res.legacyPackaging, true);
  assert.equal(res.verdict, "verify-apk");
  const agp = res.findings.find((f) => f.group === "com.android.tools.build");
  assert.equal(agp.status, "warning");
  assert.match(agp.reason, /useLegacyPackaging = true/);
});

test("analyzeGradleText marks unresolved $sceneformVersion as warning, never fail", () => {
  const gradle = `
    dependencies {
      implementation("com.gorisse.thomas.sceneform:sceneform:$sceneformVersion")
    }
  `;
  const res = analyzeGradleText(gradle);
  assert.equal(res.verdict, "verify-apk");
  assert.equal(res.findings.length, 1);
  assert.equal(res.findings[0].status, "warning");
});

test("analyzeGradleText recommends free 1.24.1 upgrade for Sceneform Maintained 1.23.0", () => {
  const gradle = `dependencies { implementation "com.gorisse.thomas.sceneform:sceneform:1.23.0" }`;
  const res = analyzeGradleText(gradle);
  assert.equal(res.verdict, "fail");
  assert.equal(res.recommendations.path, "sceneform-1.24-free");
  assert.match(res.recommendations.snippet, /1\.24\.1/);
});

test("analyzeArchive inspects Prefab AAR native libraries (prefab/modules/.../libs/android.<abi>/*.so) and unknown paths", async () => {
  const prefabFail = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    {
      name: "prefab/modules/swappy/libs/android.arm64-v8a/libswappy.so",
      data: makeElf64([4096]),
      compress: true,
    },
    {
      name: "prefab/modules/swappy/libs/android.armeabi-v7a/libswappy.so",
      data: makeElf64([], { bits: 32 }),
      compress: true,
    },
    {
      name: "assets/custom/libhidden.so",
      data: makeElf64([16384]),
      compress: true,
    },
  ]);
  const res = await analyzeArchive(prefabFail, { fileName: "games-frame-pacing.aar" });
  assert.equal(res.archiveKind, "aar");
  assert.equal(res.verdict, "fail");
  assert.equal(res.summary.libs64Count, 2);
  assert.equal(res.summary.elfFailCount, 1);
  assert.equal(res.libraries.length, 3);
  assert.ok(res.libraries.some((l) => l.filename === "libswappy.so" && l.abi === "arm64-v8a" && l.elfFailed));
  assert.ok(res.libraries.some((l) => l.filename === "libhidden.so" && l.abi === "arm64-v8a" && l.status === "pass"));
});

test("analyzeArchive reports BOTH ELF and APK ZIP failures when a library fails both", async () => {
  const apkBoth = makeZip([
    { name: "AndroidManifest.xml", data: Buffer.from("manifest") },
    {
      name: "lib/arm64-v8a/libfilament-jni.so",
      data: makeElf64([4096]),
      forceMisaligned16k: true,
    },
  ]);
  const res = await analyzeArchive(apkBoth, { fileName: "both-fail.apk" });
  assert.equal(res.verdict, "fail");
  assert.equal(res.summary.elfFailCount, 1);
  assert.equal(res.summary.zipAlignFailCount, 1);
  assert.equal(res.libraries[0].status, "fail-elf-zip");
  assert.match(res.recommendations.bullets.join(" "), /4 KB aligned in the APK ZIP/);
});

test("analyzeGradleText treats pure-Kotlin AGP 8.4.2 (no native deps) as verify-apk warning, and handles any TOML key order", () => {
  const pureKotlin = `plugins { id("com.android.application") version "8.4.2" }`;
  const resPure = analyzeGradleText(pureKotlin);
  assert.equal(resPure.verdict, "verify-apk");
  assert.equal(resPure.findings.length, 1);
  assert.equal(resPure.findings[0].status, "warning");
  assert.match(resPure.findings[0].reason, /Pure Java\/Kotlin/i);

  const reversedToml = `
    [versions]
    agp = "8.4.2"
    [libraries]
    sv = "io.github.sceneview:sceneview:4.82.0"
    [plugins]
    android = { version.ref = "agp", id = "com.android.application" }
  `;
  const resToml = analyzeGradleText(reversedToml);
  assert.equal(resToml.agpVersion, "8.4.2");
  // Here a native dependency (SceneView) IS present alongside AGP 8.4.2 without useLegacyPackaging -> concrete fail
  assert.equal(resToml.verdict, "fail");
  assert.ok(resToml.findings.some((f) => f.group === "com.android.tools.build" && f.status === "fail"));
});

test("cross-validates APK ZIP alignment against Google zipalign -c -P 16 when Android build-tools are installed", async () => {
  const fs = require("node:fs");
  const os = require("node:os");
  const path = require("node:path");
  const { spawnSync } = require("node:child_process");

  const sdkRoots = [
    process.env.ANDROID_HOME,
    process.env.ANDROID_SDK_ROOT,
    path.join(os.homedir(), "Library", "Android", "sdk"),
  ].filter(Boolean);
  let zipalignBin = null;
  for (const root of sdkRoots) {
    const btDir = path.join(root, "build-tools");
    if (!fs.existsSync(btDir)) continue;
    const versions = fs.readdirSync(btDir).sort().reverse();
    for (const v of versions) {
      const candidate = path.join(btDir, v, "zipalign");
      if (fs.existsSync(candidate)) {
        zipalignBin = candidate;
        break;
      }
    }
    if (zipalignBin) break;
  }
  if (!zipalignBin) return; // Skip cleanly on runners without Android SDK build-tools

  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "sv-16kb-zipalign-"));
  try {
    const rawApk = makeZip([
      { name: "AndroidManifest.xml", data: Buffer.from("manifest"), alignTo: 4 },
      { name: "lib/arm64-v8a/libfilament-jni.so", data: makeElf64([16384]), forceMisaligned16k: true },
    ]);
    const rawPath = path.join(tmpDir, "raw.apk");
    const badPath = path.join(tmpDir, "bad.apk");
    const goodPath = path.join(tmpDir, "good.apk");
    fs.writeFileSync(rawPath, rawApk);

    // Produce real 4-byte-only (AGP < 8.5.1) and 16 KB-aligned (AGP 8.5.1+) APKs using Google's zipalign itself!
    assert.equal(spawnSync(zipalignBin, ["-f", "4", rawPath, badPath]).status, 0);
    assert.equal(spawnSync(zipalignBin, ["-P", "16", "-f", "4", rawPath, goodPath]).status, 0);

    const zaBad = spawnSync(zipalignBin, ["-c", "-P", "16", "-v", "4", badPath], { encoding: "utf8" });
    const zaGood = spawnSync(zipalignBin, ["-c", "-P", "16", "-v", "4", goodPath], { encoding: "utf8" });
    const resBad = await analyzeArchive(new Uint8Array(fs.readFileSync(badPath)), { fileName: "bad.apk" });
    const resGood = await analyzeArchive(new Uint8Array(fs.readFileSync(goodPath)), { fileName: "good.apk" });

    assert.notEqual(zaBad.status, 0, "zipalign should reject 4 KB offset APK");
    assert.equal(resBad.verdict, "fail");
    assert.equal(resBad.summary.zipAlignFailCount, 1);

    assert.equal(zaGood.status, 0, `zipalign should accept 16 KB aligned APK: ${zaGood.stdout}\n${zaGood.stderr}`);
    assert.equal(resGood.verdict, "pass");
    assert.equal(resGood.summary.zipAlignFailCount, 0);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test("ui statusBadge never labels Gradle text failures as binary ELF failures", () => {
  const fs = require("node:fs");
  const uiSrc = fs.readFileSync("website-static/assets/16kb-ui.js", "utf8");
  assert.match(uiSrc, /if \(status === "fail"\)\s*\{\s*return '<span class="kb16-pill kb16-pill--fail">KNOWN 4 KB<\/span>'/);
  assert.match(uiSrc, /if \(status === "fail-elf-zip"\)/);
});

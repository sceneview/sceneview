// Run from repository root: node --test tools/test-16kb-analyzer.cjs
// Exercises the pure-JS browser 16 KB ELF64/ZIP + Gradle analyzer against
// real binary ELF64 headers, ZIP/APK/AAB archives (STORED & DEFLATE, aligned
// and unaligned offsets), and Gradle/TOML build configs.
const assert = require("node:assert/strict");
const { test } = require("node:test");
const { deflateRawSync } = require("node:zlib");
const {
  parseElf64Alignment,
  analyzeArchive,
  analyzeGradleText,
  formatMarkdownReport,
} = require("../website-static/assets/16kb-analyzer.js");

/** Build a valid minimal ELF64 little-endian shared library with given PT_LOAD alignments. */
function makeElf64(loadAlignments, { bits = 64 } = {}) {
  const phoff = 64;
  const phentsize = 56;
  const phnum = loadAlignments.length;
  const buf = Buffer.alloc(phoff + phnum * phentsize + 64);
  // Magic \x7fELF
  buf[0] = 0x7f;
  buf[1] = 0x45;
  buf[2] = 0x4c;
  buf[3] = 0x46;
  buf[4] = bits === 64 ? 2 : 1; // EI_CLASS
  buf[5] = 1; // EI_DATA little-endian
  buf[6] = 1; // EI_VERSION
  if (bits === 64) {
    buf.writeUInt16LE(3, 16); // ET_DYN
    buf.writeUInt16LE(183, 18); // EM_AARCH64
    buf.writeBigUInt64LE(BigInt(phoff), 32);
    buf.writeUInt16LE(phentsize, 54);
    buf.writeUInt16LE(phnum, 56);
    for (let i = 0; i < phnum; i++) {
      const off = phoff + i * phentsize;
      buf.writeUInt32LE(1, off); // PT_LOAD
      buf.writeBigUInt64LE(BigInt(i * 0x1000), off + 8); // p_offset
      buf.writeBigUInt64LE(BigInt(i * 0x1000), off + 16); // p_vaddr
      buf.writeBigUInt64LE(BigInt(loadAlignments[i]), off + 48); // p_align
    }
  }
  return new Uint8Array(buf);
}

/**
 * Build a valid ZIP archive with optional 16 KB padding on STORED entries
 * so we can test both 16 KB aligned and 4 KB misaligned APK layouts.
 */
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

    // Optional alignment padding in local extra field (just like zipalign -P 16).
    let extraLen = 0;
    if (item.alignTo && !compressed) {
      const baseDataOffset = offset + 30 + nameBuf.length;
      const rem = baseDataOffset % item.alignTo;
      extraLen = rem === 0 ? 0 : item.alignTo - rem;
    } else if (item.forceMisaligned16k && !compressed) {
      const baseDataOffset = offset + 30 + nameBuf.length;
      // Align to 4096 but ensure NOT 16384 aligned (simulates AGP < 8.5.1 zipalign -p 4).
      const rem4k = baseDataOffset % 4096;
      extraLen = rem4k === 0 ? 0 : 4096 - rem4k;
      if ((baseDataOffset + extraLen) % 16384 === 0) {
        extraLen += 4096;
      }
    }

    const lfh = Buffer.alloc(30 + nameBuf.length + extraLen);
    lfh.writeUInt32LE(0x04034b50, 0);
    lfh.writeUInt16LE(20, 4); // version needed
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

test("parseElf64Alignment distinguishes 4 KB vs 16 KB PT_LOAD segments and 32-bit ELF", () => {
  const elf4k = parseElf64Alignment(makeElf64([4096, 4096]));
  assert.equal(elf4k.ok, true);
  assert.equal(elf4k.aligned16k, false);
  assert.equal(elf4k.minLoadAlign, 4096);

  const elfMixed = parseElf64Alignment(makeElf64([16384, 4096]));
  assert.equal(elfMixed.ok, true);
  assert.equal(elfMixed.aligned16k, false);
  assert.equal(elfMixed.minLoadAlign, 4096);

  const elf16k = parseElf64Alignment(makeElf64([16384, 65536]));
  assert.equal(elf16k.ok, true);
  assert.equal(elf16k.aligned16k, true);
  assert.equal(elf16k.minLoadAlign, 16384);

  const elf32 = parseElf64Alignment(makeElf64([], { bits: 32 }));
  assert.equal(elf32.ok, true);
  assert.equal(elf32.isElf64, false);
  assert.equal(elf32.bits, 32);
});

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
  assert.equal(res.summary.elfFailCount, 0);
  assert.equal(res.summary.zipAlignFailCount, 0);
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
  assert.equal(res.recommendations.path, "migrate-sceneview-4x");
  assert.equal(res.recommendations.showPaidMigration, true);
  assert.match(res.recommendations.headline, /Google Sceneform/i);

  const md = formatMarkdownReport(res);
  assert.match(md, /libconverter_jni\.so/);
  assert.match(md, /sceneview\.dev\/teams\.html/);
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
  assert.match(res.recommendations.headline, /APK ZIP 16 KB alignment/);
});

test("analyzeArchive treats AAB uncompressed entries without false ZIP-offset failures", async () => {
  const aab = makeZip([
    { name: "BundleConfig.pb", data: Buffer.from("bundle") },
    { name: "base/manifest/AndroidManifest.xml", data: Buffer.from("manifest") },
    {
      name: "base/lib/arm64-v8a/libfilament-jni.so",
      data: makeElf64([16384]),
      forceMisaligned16k: true,
    },
  ]);

  const res = await analyzeArchive(aab, { fileName: "app-release.aab" });
  assert.equal(res.archiveKind, "aab");
  assert.equal(res.verdict, "pass");
  assert.equal(res.summary.zipAlignFailCount, 0);
});

test("analyzeGradleText flags Google Sceneform 1.17.1 + AGP 8.3.2 as non-drop-in migration", () => {
  const gradle = `
    plugins {
      id("com.android.application") version "8.3.2"
    }
    android {
      compileSdk = 35
    }
    dependencies {
      implementation("com.google.ar.sceneform.ux:sceneform-ux:1.17.1")
      implementation("com.google.ar.sceneform:assets:1.17.1")
    }
  `;
  const res = analyzeGradleText(gradle);
  assert.equal(res.verdict, "fail");
  assert.equal(res.agpVersion, "8.3.2");
  assert.equal(res.recommendations.path, "migrate-sceneview-4x");
  assert.equal(res.recommendations.showPaidMigration, true);
  assert.ok(res.findings.some((f) => f.category === "google-sceneform" && f.status === "fail"));
  assert.ok(res.findings.some((f) => f.category === "agp" && f.status === "fail"));
});

test("analyzeGradleText recommends free 1.24.0 drop-in for Sceneform Maintained 1.23.0", () => {
  const gradle = `
    dependencies {
      implementation "com.gorisse.thomas.sceneform:sceneform:1.23.0"
    }
  `;
  const res = analyzeGradleText(gradle);
  assert.equal(res.verdict, "fail");
  assert.equal(res.recommendations.path, "sceneform-1.24-free");
  assert.match(res.recommendations.snippet, /1\.24\.0/);
});

test("analyzeGradleText parses Gradle libs.versions.toml version references accurately", () => {
  const toml = `
    [versions]
    agp = "8.7.2"
    sceneview = "2.2.1"

    [libraries]
    arsceneview = { group = "io.github.sceneview", name = "arsceneview", version.ref = "sceneview" }

    [plugins]
    android-application = { id = "com.android.application", version.ref = "agp" }
  `;
  const res = analyzeGradleText(toml);
  assert.equal(res.verdict, "fail");
  assert.equal(res.agpVersion, "8.7.2");
  assert.equal(res.recommendations.path, "migrate-sceneview-4x");
  assert.ok(res.findings.some((f) => f.category === "sceneview-legacy" && f.version === "2.2.1"));
  assert.ok(res.findings.some((f) => f.category === "agp" && f.status === "pass"));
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

test("analyzeGradleText passes Sceneform 1.24.0 + AGP 8.7.2", () => {
  const gradle = `
    plugins { id("com.android.application") version "8.7.2" }
    dependencies { implementation("com.gorisse.thomas.sceneform:sceneform:1.24.0") }
  `;
  const res = analyzeGradleText(gradle);
  assert.equal(res.verdict, "pass");
});

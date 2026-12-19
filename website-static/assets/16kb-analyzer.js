/**
 * SceneView 16 KB Page-Size & Sceneform/SceneView Readiness Analyzer.
 *
 * Pure JavaScript, zero external dependencies, runs 100% locally in the browser
 * (or in Node 22+ for automated tests). Files are never uploaded anywhere.
 *
 * Inspects:
 *  1. Android .apk / .aab archives (ZIP32 & ZIP64):
 *     - Reads ELF64 PT_LOAD segment p_align for every 64-bit native library
 *       (arm64-v8a, x86_64) — both STORED and DEFLATE-compressed entries.
 *     - Verifies 16 KB (16384-byte) ZIP payload alignment for uncompressed
 *       (STORED) 64-bit .so entries inside APKs (catches AGP < 8.5.1).
 *     - Fingerprints Sceneform, Filament, ARCore, and SceneView native binaries
 *       plus legacy .sfb assets.
 *  2. Gradle build files (build.gradle, build.gradle.kts, libs.versions.toml):
 *     - Detects Google Sceneform (1.15-1.17), Sceneform Maintained (<=1.23 vs 1.24+),
 *       SceneView (0.x-2.2 vs 2.3 vs 4.x), Filament (<1.53), ARCore (<1.44),
 *       and Android Gradle Plugin (<8.5.1).
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === "object" && module.exports) {
    module.exports = api;
  } else {
    root.SceneView16KB = api;
  }
})(typeof globalThis !== "undefined" ? globalThis : this, function () {
  "use strict";

  const PAGE_SIZE_16K = 16384;
  const ELF_MAGIC = [0x7f, 0x45, 0x4c, 0x46];
  const PT_LOAD = 1;
  const ABI_64 = new Set(["arm64-v8a", "x86_64"]);
  const ABI_32 = new Set(["armeabi-v7a", "armeabi", "x86", "mips"]);

  // Known 3D/AR native libraries fingerprinted inside APKs and AABs.
  const KNOWN_NATIVE_LIBS = {
    "libconverter_jni.so": {
      sdk: "google-sceneform",
      label: "Google Sceneform (archived, assets:1.15-1.17)",
      note: "Bundled by archived com.google.ar.sceneform:assets. 4 KB aligned and NOT drop-in compatible with Sceneform 1.24.0.",
    },
    "libsceneform_runtime_schemas.so": {
      sdk: "google-sceneform",
      label: "Google Sceneform runtime (archived)",
      note: "Bundled by archived com.google.ar.sceneform:core. Requires migrating to Sceneform 1.24.0 (with API updates) or SceneView 4.x.",
    },
    "libfilament-jni.so": {
      sdk: "filament",
      label: "Google Filament (Sceneform / SceneView / Filament)",
      note: "Filament < 1.53.0 is 4 KB aligned. Sceneform 1.24.0 ships Filament 1.72.1 (16 KB); SceneView 4.x ships current 16 KB Filament.",
    },
    "libgltfio-jni.so": {
      sdk: "filament",
      label: "Google Filament gltfio (Sceneform / SceneView)",
      note: "Part of Google Filament. Upgrade to Sceneform 1.24.0+, SceneView 4.x, or Filament 1.53.0+.",
    },
    "libfilamat-jni.so": {
      sdk: "filament",
      label: "Google Filament filamat (Sceneform / SceneView)",
      note: "Part of Google Filament. Upgrade to Sceneform 1.24.0+, SceneView 4.x, or Filament 1.53.0+.",
    },
    "libfilament-utils-jni.so": {
      sdk: "filament",
      label: "Google Filament utils (Sceneform / SceneView)",
      note: "Part of Google Filament. Upgrade to Sceneform 1.24.0+, SceneView 4.x, or Filament 1.53.0+.",
    },
    "libiblprefilter-jni.so": {
      sdk: "filament",
      label: "Google Filament IBL prefilter",
      note: "Part of Google Filament. Upgrade to Sceneform 1.24.0+, SceneView 4.x, or Filament 1.53.0+.",
    },
    "libarcore_sdk_jni.so": {
      sdk: "arcore",
      label: "Google ARCore SDK (JNI)",
      note: "ARCore < 1.44.0 is 4 KB aligned. Sceneform 1.24.0 bundles ARCore 1.57.0 (16 KB); SceneView 4.x bundles current ARCore.",
    },
    "libarcore_sdk_c.so": {
      sdk: "arcore",
      label: "Google ARCore SDK (C)",
      note: "ARCore < 1.44.0 is 4 KB aligned. Upgrade ARCore to 1.44.0+, Sceneform 1.24.0+, or SceneView 4.x.",
    },
    "libarsceneview_jni.so": {
      sdk: "sceneview",
      label: "SceneView / ARSceneView bridge",
      note: "Upgrade to SceneView 4.x (or 2.3 LTS) for 16 KB aligned native libraries.",
    },
  };

  function parseSemver(version) {
    if (!version || typeof version !== "string") return null;
    const m = version.trim().match(/^v?(\d+)\.(\d+)(?:\.(\d+))?/);
    if (!m) return null;
    return [parseInt(m[1], 10), parseInt(m[2], 10), m[3] !== undefined ? parseInt(m[3], 10) : 0];
  }

  function compareSemver(a, b) {
    const pa = Array.isArray(a) ? a : parseSemver(a);
    const pb = Array.isArray(b) ? b : parseSemver(b);
    if (!pa || !pb) return null;
    for (let i = 0; i < 3; i++) {
      if (pa[i] !== pb[i]) return pa[i] - pb[i];
    }
    return 0;
  }

  function readUint64LE(view, offset) {
    const lo = view.getUint32(offset, true);
    const hi = view.getUint32(offset + 4, true);
    return hi * 4294967296 + lo;
  }

  function decodeUtf8(bytes) {
    if (typeof TextDecoder !== "undefined") {
      return new TextDecoder("utf-8", { fatal: false }).decode(bytes);
    }
    let out = "";
    for (let i = 0; i < bytes.length; i++) out += String.fromCharCode(bytes[i]);
    return out;
  }

  // ─── ELF64 Program Header Parser ───────────────────────────────────────────

  /**
   * Parse an ELF64 header and PT_LOAD program headers from a byte buffer.
   * Returns { ok, isElf64, minLoadAlign, loadSegments, neededBytes, error }.
   */
  function parseElf64Alignment(bytes) {
    if (!bytes || bytes.length < 64) {
      return { ok: false, isElf64: false, error: "File too small to be a 64-bit ELF binary" };
    }
    for (let i = 0; i < 4; i++) {
      if (bytes[i] !== ELF_MAGIC[i]) {
        return { ok: false, isElf64: false, error: "Not an ELF binary (missing 0x7F ELF magic)" };
      }
    }
    const eiClass = bytes[4];
    const eiData = bytes[5];
    if (eiClass !== 2) {
      return {
        ok: true,
        isElf64: false,
        bits: eiClass === 1 ? 32 : 0,
        minLoadAlign: null,
        loadSegments: [],
      };
    }
    const littleEndian = eiData === 1;
    if (!littleEndian) {
      return { ok: false, isElf64: true, error: "Unsupported big-endian ELF64 binary" };
    }

    const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    const ePhoff = readUint64LE(view, 32);
    const ePhentsize = view.getUint16(54, true);
    const ePhnum = view.getUint16(56, true);

    if (ePhnum === 0 || ePhentsize < 56) {
      return { ok: false, isElf64: true, error: "Invalid ELF64 program header table" };
    }

    const tableEnd = ePhoff + ePhentsize * ePhnum;
    if (tableEnd > bytes.length) {
      return {
        ok: false,
        isElf64: true,
        neededBytes: tableEnd,
        error: "Program header table extends past loaded prefix",
      };
    }

    const loadSegments = [];
    let minLoadAlign = Infinity;

    for (let i = 0; i < ePhnum; i++) {
      const off = ePhoff + i * ePhentsize;
      const pType = view.getUint32(off, true);
      if (pType !== PT_LOAD) continue;
      const pOffset = readUint64LE(view, off + 8);
      const pVaddr = readUint64LE(view, off + 16);
      const pAlign = readUint64LE(view, off + 48);
      const aligned16k = pAlign >= PAGE_SIZE_16K && pAlign % PAGE_SIZE_16K === 0;
      if (pAlign < minLoadAlign) minLoadAlign = pAlign;
      loadSegments.push({
        index: i,
        pOffset,
        pVaddr,
        pAlign,
        aligned16k,
      });
    }

    if (loadSegments.length === 0) {
      return { ok: false, isElf64: true, error: "No PT_LOAD segments found in ELF64 binary" };
    }

    const allAligned = loadSegments.every((seg) => seg.aligned16k);
    return {
      ok: true,
      isElf64: true,
      bits: 64,
      minLoadAlign,
      aligned16k: allAligned,
      loadSegments,
    };
  }

  // ─── Inflate Helper (Web Streams API — works in browsers & Node 22+) ──────

  async function inflateRawPrefix(compressedBytes, maxOutputBytes) {
    if (typeof DecompressionStream !== "undefined") {
      const ds = new DecompressionStream("deflate-raw");
      const writer = ds.writable.getWriter();
      const reader = ds.readable.getReader();

      // Write asynchronously; ignore abort error once we stop reading early.
      const writePromise = writer
        .write(compressedBytes)
        .then(() => writer.close())
        .catch(() => {});

      const chunks = [];
      let total = 0;
      try {
        while (true) {
          const { value, done } = await reader.read();
          if (done) break;
          if (value && value.byteLength > 0) {
            chunks.push(value);
            total += value.byteLength;
            if (total >= maxOutputBytes) {
              try {
                await reader.cancel();
              } catch {
                // Ignore cancel errors.
              }
              break;
            }
          }
        }
      } catch (err) {
        if (total === 0) throw err;
      } finally {
        await writePromise;
      }

      const out = new Uint8Array(Math.min(total, maxOutputBytes));
      let pos = 0;
      for (const c of chunks) {
        const take = Math.min(c.byteLength, out.length - pos);
        if (take <= 0) break;
        out.set(c.subarray(0, take), pos);
        pos += take;
      }
      return out;
    }

    throw new Error("DecompressionStream('deflate-raw') is not available in this browser");
  }

  // ─── Sliced ZIP32/ZIP64 Reader ─────────────────────────────────────────────

  function makeSliceReader(source) {
    if (source instanceof Uint8Array) {
      return {
        size: source.byteLength,
        async read(start, end) {
          const s = Math.max(0, start);
          const e = Math.min(source.byteLength, end);
          return source.subarray(s, e);
        },
      };
    }
    if (source && typeof source.slice === "function" && typeof source.size === "number") {
      return {
        size: source.size,
        async read(start, end) {
          const s = Math.max(0, start);
          const e = Math.min(source.size, end);
          const buf = await source.slice(s, e).arrayBuffer();
          return new Uint8Array(buf);
        },
      };
    }
    throw new Error("Unsupported archive input: expected File, Blob, or Uint8Array");
  }

  async function readZipEntries(reader) {
    const fileSize = reader.size;
    if (fileSize < 22) {
      throw new Error("File is too small to be a valid APK or AAB (ZIP archive)");
    }

    const tailSize = Math.min(fileSize, 65557);
    const tailStart = fileSize - tailSize;
    const tail = await reader.read(tailStart, fileSize);
    const tailView = new DataView(tail.buffer, tail.byteOffset, tail.byteLength);

    // Locate End of Central Directory (0x06054b50) scanning backwards.
    let eocdPos = -1;
    for (let i = tail.byteLength - 22; i >= 0; i--) {
      if (tailView.getUint32(i, true) === 0x06054b50) {
        const commentLen = tailView.getUint16(i + 20, true);
        if (i + 22 + commentLen === tail.byteLength) {
          eocdPos = i;
          break;
        }
      }
    }
    if (eocdPos < 0) {
      throw new Error("Not a valid APK or AAB archive (ZIP End of Central Directory not found)");
    }

    let totalEntries = tailView.getUint16(eocdPos + 10, true);
    let cdSize = tailView.getUint32(eocdPos + 12, true);
    let cdOffset = tailView.getUint32(eocdPos + 16, true);

    // Check for ZIP64 End of Central Directory Locator right before EOCD.
    if (
      (totalEntries === 0xffff || cdSize === 0xffffffff || cdOffset === 0xffffffff) &&
      eocdPos >= 20 &&
      tailView.getUint32(eocdPos - 20, true) === 0x07064b50
    ) {
      const zip64EocdOffset = readUint64LE(tailView, eocdPos - 12);
      const z64 = await reader.read(zip64EocdOffset, zip64EocdOffset + 56);
      const z64View = new DataView(z64.buffer, z64.byteOffset, z64.byteLength);
      if (z64.byteLength >= 56 && z64View.getUint32(0, true) === 0x06064b50) {
        totalEntries = readUint64LE(z64View, 32);
        cdSize = readUint64LE(z64View, 40);
        cdOffset = readUint64LE(z64View, 48);
      }
    }

    if (cdOffset + cdSize > fileSize || cdSize > 64 * 1024 * 1024) {
      throw new Error("Corrupted or unsupported ZIP Central Directory bounds");
    }

    const cd = await reader.read(cdOffset, cdOffset + cdSize);
    const cdView = new DataView(cd.buffer, cd.byteOffset, cd.byteLength);

    const entries = [];
    let pos = 0;
    while (pos + 46 <= cd.byteLength) {
      if (cdView.getUint32(pos, true) !== 0x02014b50) break;
      const compressionMethod = cdView.getUint16(pos + 10, true);
      let compressedSize = cdView.getUint32(pos + 20, true);
      let uncompressedSize = cdView.getUint32(pos + 24, true);
      const nameLen = cdView.getUint16(pos + 28, true);
      const extraLen = cdView.getUint16(pos + 30, true);
      const commentLen = cdView.getUint16(pos + 32, true);
      let localHeaderOffset = cdView.getUint32(pos + 42, true);

      const nameStart = pos + 46;
      const extraStart = nameStart + nameLen;
      const nextPos = extraStart + extraLen + commentLen;
      if (nextPos > cd.byteLength) break;

      const name = decodeUtf8(cd.subarray(nameStart, extraStart));

      // Parse ZIP64 extra field (header ID 0x0001) if needed.
      if (
        uncompressedSize === 0xffffffff ||
        compressedSize === 0xffffffff ||
        localHeaderOffset === 0xffffffff
      ) {
        let ep = extraStart;
        const extraEnd = extraStart + extraLen;
        while (ep + 4 <= extraEnd) {
          const headerId = cdView.getUint16(ep, true);
          const dataSize = cdView.getUint16(ep + 2, true);
          if (headerId === 0x0001 && ep + 4 + dataSize <= extraEnd) {
            let zp = ep + 4;
            if (uncompressedSize === 0xffffffff && zp + 8 <= ep + 4 + dataSize) {
              uncompressedSize = readUint64LE(cdView, zp);
              zp += 8;
            }
            if (compressedSize === 0xffffffff && zp + 8 <= ep + 4 + dataSize) {
              compressedSize = readUint64LE(cdView, zp);
              zp += 8;
            }
            if (localHeaderOffset === 0xffffffff && zp + 8 <= ep + 4 + dataSize) {
              localHeaderOffset = readUint64LE(cdView, zp);
            }
            break;
          }
          ep += 4 + dataSize;
        }
      }

      entries.push({
        name,
        compressionMethod,
        compressedSize,
        uncompressedSize,
        localHeaderOffset,
      });
      pos = nextPos;
    }

    return { totalEntries, entries };
  }

  function extractAbiFromPath(entryPath) {
    // APK: lib/arm64-v8a/libfoo.so
    // AAB: base/lib/arm64-v8a/libfoo.so or <feature>/lib/arm64-v8a/libfoo.so
    // AAR: jni/arm64-v8a/libfoo.so
    const m = entryPath.match(/(?:^|\/)(?:lib|jni)\/([^/]+)\/([^/]+\.so)$/i);
    if (!m) return null;
    return { abi: m[1], filename: m[2] };
  }

  function fingerprintLibrary(filename) {
    const exact = KNOWN_NATIVE_LIBS[filename];
    if (exact) return exact;
    if (/^libsceneview/i.test(filename)) {
      return {
        sdk: "sceneview",
        label: "SceneView native library",
        note: "Upgrade to SceneView 4.x for 16 KB aligned native libraries.",
      };
    }
    if (/^libsceneform/i.test(filename)) {
      return {
        sdk: "google-sceneform",
        label: "Sceneform native library",
        note: "Legacy Sceneform native library.",
      };
    }
    if (/^libfilament/i.test(filename)) {
      return {
        sdk: "filament",
        label: "Google Filament native library",
        note: "Filament < 1.53.0 is 4 KB aligned.",
      };
    }
    return null;
  }

  // ─── APK / AAB Analyzer ────────────────────────────────────────────────────

  /**
   * Analyze an Android .apk or .aab archive for 16 KB page-size readiness.
   * Accepts a browser File/Blob or a Uint8Array (with optional fileName).
   */
  async function analyzeArchive(source, options) {
    const opts = options || {};
    const fileName = opts.fileName || (source && source.name) || "app.apk";
    const isAab = /\.aab$/i.test(fileName);
    const isAar = /\.aar$/i.test(fileName);
    const reader = makeSliceReader(source);
    const { entries } = await readZipEntries(reader);

    const libraries = [];
    const sfbAssets = [];
    const detectedSdks = new Set();
    let hasManifest = false;
    let isBundleByStructure = false;
    let isAarByStructure = false;

    for (const entry of entries) {
      if (entry.name === "AndroidManifest.xml" || entry.name === "base/manifest/AndroidManifest.xml") {
        hasManifest = true;
      }
      if (entry.name === "BundleConfig.pb" || entry.name.startsWith("base/lib/")) {
        isBundleByStructure = true;
      }
      if (entry.name.startsWith("jni/") && entry.name.endsWith(".so")) {
        isAarByStructure = true;
      }
      if (/\.sfb$/i.test(entry.name)) {
        sfbAssets.push(entry.name);
        detectedSdks.add("google-sceneform");
        continue;
      }

      const libInfo = extractAbiFromPath(entry.name);
      if (!libInfo) continue;

      const { abi, filename } = libInfo;
      const is64 = ABI_64.has(abi);
      const is32 = ABI_32.has(abi);
      const fp = fingerprintLibrary(filename);
      if (fp) detectedSdks.add(fp.sdk);

      if (!is64) {
        libraries.push({
          path: entry.name,
          abi,
          filename,
          is64Bit: false,
          is32Bit: is32,
          compressed: entry.compressionMethod !== 0,
          uncompressedSize: entry.uncompressedSize,
          status: "exempt-32bit",
          elfAligned16k: null,
          minLoadAlign: null,
          zipOffset: null,
          zipAligned16k: null,
          fingerprint: fp,
        });
        continue;
      }

      // Read Local File Header to get exact payload offset.
      const lfh = await reader.read(entry.localHeaderOffset, entry.localHeaderOffset + 30);
      if (lfh.byteLength < 30) {
        libraries.push({
          path: entry.name,
          abi,
          filename,
          is64Bit: true,
          is32Bit: false,
          compressed: entry.compressionMethod !== 0,
          uncompressedSize: entry.uncompressedSize,
          status: "parse-error",
          error: "Truncated ZIP local file header",
          fingerprint: fp,
        });
        continue;
      }
      const lfhView = new DataView(lfh.buffer, lfh.byteOffset, lfh.byteLength);
      const lfhNameLen = lfhView.getUint16(26, true);
      const lfhExtraLen = lfhView.getUint16(28, true);
      const dataOffset = entry.localHeaderOffset + 30 + lfhNameLen + lfhExtraLen;
      const compressed = entry.compressionMethod !== 0;

      // Read ELF header + program headers (first 16 KB usually suffices; expand if e_phoff is further).
      let elfBytes;
      let parseError = null;
      const readPrefix = async (maxBytes) => {
        if (!compressed) {
          const toRead = Math.min(entry.uncompressedSize, maxBytes);
          return reader.read(dataOffset, dataOffset + toRead);
        }
        if (entry.compressionMethod !== 8) {
          throw new Error(`Unsupported ZIP compression method ${entry.compressionMethod}`);
        }
        const compChunkSize = Math.min(entry.compressedSize, Math.max(65536, maxBytes * 2));
        const compBytes = await reader.read(dataOffset, dataOffset + compChunkSize);
        return inflateRawPrefix(compBytes, maxBytes);
      };

      let elfResult;
      try {
        elfBytes = await readPrefix(16384);
        elfResult = parseElf64Alignment(elfBytes);
        if (!elfResult.ok && elfResult.neededBytes && elfResult.neededBytes <= 512 * 1024) {
          elfBytes = await readPrefix(elfResult.neededBytes);
          elfResult = parseElf64Alignment(elfBytes);
        }
      } catch (err) {
        parseError = err instanceof Error ? err.message : String(err);
      }

      const archiveKind = isAab || isBundleByStructure ? "aab" : isAar || isAarByStructure ? "aar" : "apk";
      const zipCheckApplies = archiveKind === "apk" && !compressed;
      const zipAligned16k = zipCheckApplies ? dataOffset % PAGE_SIZE_16K === 0 : null;

      let status = "pass";
      if (parseError || !elfResult || !elfResult.ok) {
        status = "parse-error";
      } else if (!elfResult.aligned16k) {
        status = "fail-elf";
      } else if (zipCheckApplies && !zipAligned16k) {
        status = "fail-zip-align";
      }

      libraries.push({
        path: entry.name,
        abi,
        filename,
        is64Bit: true,
        is32Bit: false,
        compressed,
        uncompressedSize: entry.uncompressedSize,
        status,
        elfAligned16k: elfResult && elfResult.ok ? elfResult.aligned16k : null,
        minLoadAlign: elfResult && elfResult.ok ? elfResult.minLoadAlign : null,
        loadSegments: elfResult && elfResult.ok ? elfResult.loadSegments : [],
        zipOffset: dataOffset,
        zipAligned16k,
        zipCheckApplies,
        error: parseError || (elfResult && !elfResult.ok ? elfResult.error : null),
        fingerprint: fp,
      });
    }

    const finalArchiveKind = isAab || isBundleByStructure ? "aab" : isAar || isAarByStructure ? "aar" : "apk";
    const libs64 = libraries.filter((l) => l.is64Bit);
    const elfFailures = libs64.filter((l) => l.status === "fail-elf");
    const zipFailures = libs64.filter((l) => l.status === "fail-zip-align");
    const parseErrors = libs64.filter((l) => l.status === "parse-error");
    const compressed64 = libs64.filter((l) => l.compressed);

    let verdict = "pass";
    if (elfFailures.length > 0 || zipFailures.length > 0) {
      verdict = "fail";
    } else if (parseErrors.length > 0) {
      verdict = "warning";
    } else if (libs64.length === 0) {
      verdict = "no-native-64";
    }

    const recommendations = buildArchiveRecommendations({
      archiveKind: finalArchiveKind,
      verdict,
      libs64,
      elfFailures,
      zipFailures,
      compressed64,
      sfbAssets,
      detectedSdks: [...detectedSdks],
    });

    return {
      mode: "archive",
      fileName,
      fileSize: reader.size,
      archiveKind: finalArchiveKind,
      hasManifest,
      totalEntries: entries.length,
      verdict,
      summary: {
        totalNativeLibs: libraries.length,
        libs64Count: libs64.length,
        passed64Count: libs64.filter((l) => l.status === "pass").length,
        elfFailCount: elfFailures.length,
        zipAlignFailCount: zipFailures.length,
        parseErrorCount: parseErrors.length,
        compressed64Count: compressed64.length,
        sfbCount: sfbAssets.length,
      },
      detectedSdks: [...detectedSdks],
      sfbAssets,
      libraries,
      recommendations,
    };
  }

  function buildArchiveRecommendations(ctx) {
    const out = {
      headline: "",
      path: "none",
      showPaidMigration: false,
      bullets: [],
    };

    const hasGoogleSceneform =
      ctx.detectedSdks.includes("google-sceneform") || ctx.sfbAssets.length > 0;
    const has3dArFail = ctx.elfFailures.some(
      (l) => l.fingerprint && ["google-sceneform", "filament", "arcore", "sceneview"].includes(l.fingerprint.sdk)
    );
    const hasNon3dFail = ctx.elfFailures.some(
      (l) => !l.fingerprint || !["google-sceneform", "filament", "arcore", "sceneview"].includes(l.fingerprint.sdk)
    );

    if (ctx.verdict === "no-native-64") {
      out.headline = "No 64-bit native libraries (.so) found — 16 KB requirement does not block this archive.";
      out.bullets.push(
        "Google Play's February 1, 2027 16 KB requirement applies to apps that bundle 64-bit native code (arm64-v8a / x86_64)."
      );
      return out;
    }

    if (ctx.verdict === "pass") {
      out.headline = `All ${ctx.libs64.length} 64-bit native libraries pass 16 KB ELF alignment.`;
      if (ctx.archiveKind === "aab") {
        out.bullets.push(
          "This is an Android App Bundle (.aab): Google Play aligns split APKs automatically on delivery. If you also distribute standalone APKs, verify them with AGP 8.5.1+."
        );
      } else if (ctx.compressed64.length > 0) {
        out.bullets.push(
          `${ctx.compressed64.length} 64-bit .so file(s) are stored compressed (extractNativeLibs=true / useLegacyPackaging=true). Their ELF segments are 16 KB aligned, so they pass the 16 KB requirement.`
        );
      }
      if (ctx.sfbAssets.length > 0) {
        out.bullets.push(
          `Found ${ctx.sfbAssets.length} legacy .sfb Sceneform asset(s). Consider migrating to glTF/GLB with SceneView 4.x for ongoing Android support.`
        );
      }
      return out;
    }

    if (ctx.elfFailures.length === 0 && ctx.zipFailures.length > 0) {
      out.path = "upgrade-agp";
      out.headline = `ELF binaries are 16 KB aligned, but ${ctx.zipFailures.length} uncompressed .so file(s) fail APK ZIP 16 KB alignment.`;
      out.bullets.push(
        "This is the classic AGP < 8.5.1 trap: your native libraries are already 16 KB aligned, but the APK zip packer placed them at a 4 KB offset (offset % 16384 != 0). Google Play still rejects this."
      );
      out.bullets.push(
        "Fix: upgrade Android Gradle Plugin (AGP) to 8.5.1 or newer (or run zipalign -P 16 -f -v 4 in.apk out.apk if signing manually)."
      );
      return out;
    }

    // Real ELF 4 KB failures present
    if (hasGoogleSceneform) {
      out.path = "migrate-sceneview-4x";
      out.showPaidMigration = true;
      out.headline = `Fails Feb 1, 2027 Play 16 KB check: archived Google Sceneform binaries detected (${ctx.elfFailures.length} unaligned .so).`;
      out.bullets.push(
        "Important: com.google.ar.sceneform (1.15–1.17, bundling libconverter_jni.so / .sfb assets) is NOT drop-in API-compatible with maintained Sceneform 1.24.0 (RenderableSource, PlaneDiscoveryController, SkeletonNode, and Node.getParent() changed or were removed)."
      );
      out.bullets.push(
        "Free DIY path: follow the Sceneform → SceneView 4.x replacement guide (sceneview.dev/docs/sceneform-replacement/) and convert .sfb assets to glTF/GLB."
      );
      out.bullets.push(
        "Short on time before February 1, 2027? The SceneView maintainers offer a fixed-price $500 Migration diagnostic (written plan in 10 business days) followed by an optional $1,900 Migration PR."
      );
    } else if (has3dArFail) {
      out.path = "sceneform-or-sceneview-upgrade";
      out.showPaidMigration = true;
      out.headline = `Fails Feb 1, 2027 Play 16 KB check: ${ctx.elfFailures.length} 4 KB-aligned native library(ies) including Filament / ARCore.`;
      out.bullets.push(
        "If your app uses com.gorisse.thomas.sceneform:sceneform:1.23.0: upgrading to 1.24.0 is free and API-compatible (requires JDK 17, compileSdk 34+, Kotlin 1.9+, and AGP 8.5.1+)."
      );
      out.bullets.push(
        "If your app uses SceneView 2.2 or older, or an older Sceneform fork (1.18–1.22): paste your build.gradle below to see exact breaking changes, or move to SceneView 4.x (free guide or fixed-price $500 diagnostic + $1,900 Migration PR)."
      );
    } else {
      out.path = "third-party-sdk";
      out.headline = `Fails Feb 1, 2027 Play 16 KB check: ${ctx.elfFailures.length} 64-bit native library(ies) are 4 KB aligned.`;
      out.bullets.push(
        "Identify the Gradle dependency shipping each red .so file above and upgrade it to a version compiled with NDK r28+ (or -Wl,-z,max-page-size=16384), then rebuild with AGP 8.5.1+."
      );
    }

    if (has3dArFail && hasNon3dFail) {
      out.bullets.push(
        "Non-3D third-party native libraries are also 4 KB aligned in this build — those SDKs must be upgraded separately alongside Sceneform/SceneView."
      );
    }
    if (ctx.zipFailures.length > 0) {
      out.bullets.push(
        `Additionally, ${ctx.zipFailures.length} uncompressed .so entry(ies) are only 4 KB aligned in the APK ZIP — make sure you also upgrade AGP to 8.5.1+.`
      );
    }

    return out;
  }

  // ─── Gradle / Version Catalog Analyzer ─────────────────────────────────────

  function extractTomlVersions(text) {
    const versions = {};
    const secMatch = text.match(/\[versions\]([\s\S]*?)(?:\n\[|$)/);
    if (!secMatch) return versions;
    for (const line of secMatch[1].split("\n")) {
      const m = line.match(/^\s*([\w.-]+)\s*=\s*["']([^"']+)["']/);
      if (m) versions[m[1]] = m[2];
    }
    return versions;
  }

  function extractGradleVars(text) {
    const vars = {};
    const patterns = [
      /(?:val|var|def|ext\.)\s*([\w_]+)\s*=\s*["']([^"']+)["']/g,
      /([\w_]+)\s*=\s*["'](\d+\.\d+(?:\.\d+)?(?:-[\w.]+)?)["']/g,
    ];
    for (const re of patterns) {
      for (const m of text.matchAll(re)) {
        vars[m[1]] = m[2];
      }
    }
    return vars;
  }

  function resolveVersionToken(raw, vars) {
    if (!raw) return null;
    const trimmed = raw.trim();
    if (/^\d+\.\d+/.test(trimmed)) return trimmed;
    const varMatch = trimmed.match(/^\$\{?([\w_.-]+)\}?$/);
    if (varMatch && vars[varMatch[1]]) return vars[varMatch[1]];
    return null;
  }

  /**
   * Analyze pasted build.gradle, build.gradle.kts, or gradle/libs.versions.toml
   * for 16 KB page-size readiness (Sceneform, SceneView, Filament, ARCore, AGP).
   */
  function analyzeGradleText(text) {
    const source = String(text || "");
    const stripped = source.replace(/\/\*[\s\S]*?\*\//g, "").replace(/^\s*(?:\/\/|#).*$/gm, "");
    const tomlVersions = extractTomlVersions(stripped);
    const vars = Object.assign({}, tomlVersions, extractGradleVars(stripped));

    const findings = [];
    const seen = new Set();

    const addFinding = (item) => {
      const key = `${item.group}:${item.artifact}:${item.version || ""}`;
      if (seen.has(key)) return;
      seen.add(key);
      findings.push(item);
    };

    // 1. Direct Maven coordinates: "group:artifact:version" (Gradle Groovy/KTS)
    const coordRe =
      /["'](com\.google\.ar\.sceneform(?:\.[\w.-]+)?|com\.gorisse\.thomas\.sceneform|io\.github\.sceneview|com\.google\.android\.filament|com\.google\.ar|com\.android\.tools\.build):([\w.-]+)(?::([^"'\s]+))?["']/g;
    for (const m of stripped.matchAll(coordRe)) {
      const [, group, artifact, rawVer] = m;
      const version = resolveVersionToken(rawVer, vars);
      addFinding(classifyDependency(group, artifact, version, rawVer || null));
    }

    // 2. Gradle Version Catalog entries:
    //    module = "group:artifact", version.ref = "key"  OR  group = "...", name = "...", version = "..."
    const tomlLibLineRe = /^[^\n]*\b(?:module|group)\s*=\s*["'][^"']+["'][^\n]*$/gm;
    for (const m of stripped.matchAll(tomlLibLineRe)) {
      const line = m[0];
      let group = null;
      let artifact = null;
      const modM = line.match(/module\s*=\s*["']([^:"']+):([^"']+)["']/);
      if (modM) {
        group = modM[1];
        artifact = modM[2];
      } else {
        const gM = line.match(/group\s*=\s*["']([^"']+)["']/);
        const nM = line.match(/name\s*=\s*["']([^"']+)["']/);
        if (gM && nM) {
          group = gM[1];
          artifact = nM[1];
        }
      }
      if (!group || !artifact) continue;
      if (
        !/^(?:com\.google\.ar\.sceneform|com\.gorisse\.thomas\.sceneform|io\.github\.sceneview|com\.google\.android\.filament|com\.google\.ar$|com\.android\.tools\.build$)/.test(
          group
        )
      ) {
        continue;
      }
      let version = null;
      let rawVer = null;
      const refM = line.match(/version\.ref\s*=\s*["']([^"']+)["']/);
      const valM = line.match(/\bversion\s*=\s*["']([^"']+)["']/);
      if (refM) {
        rawVer = `ref:${refM[1]}`;
        version = tomlVersions[refM[1]] || null;
      } else if (valM) {
        rawVer = valM[1];
        version = resolveVersionToken(valM[1], vars);
      }
      addFinding(classifyDependency(group, artifact, version, rawVer));
    }

    // 3. AGP plugin declarations:
    //    id("com.android.application") version "8.3.2"
    //    id 'com.android.library' version '8.2.0'
    //    android-application = { id = "com.android.application", version.ref = "agp" }
    let agpVersion = null;
    const agpDep = findings.find((f) => f.group === "com.android.tools.build" && f.artifact === "gradle");
    if (agpDep && agpDep.version) agpVersion = agpDep.version;

    if (!agpVersion) {
      const pluginDsl = stripped.match(
        /id\s*\(?\s*["']com\.android\.(?:application|library)["']\s*\)?\s*(?:version\s*\(?|apply\s+false\s+)?["']?(\d+\.\d+(?:\.\d+)?)["']?/
      );
      if (pluginDsl) agpVersion = pluginDsl[1];
    }
    if (!agpVersion) {
      const tomlPlugin = stripped.match(
        /id\s*=\s*["']com\.android\.(?:application|library)["'][^\n}]*(?:version\.ref\s*=\s*["']([^"']+)["']|version\s*=\s*["']([^"']+)["'])/
      );
      if (tomlPlugin) {
        agpVersion = tomlPlugin[1] ? tomlVersions[tomlPlugin[1]] || null : tomlPlugin[2] || null;
      }
    }
    if (agpVersion && !agpDep) {
      addFinding(classifyDependency("com.android.tools.build", "gradle", agpVersion, agpVersion));
    }

    // 4. Optional compileSdk / useLegacyPackaging signals
    const compileSdkMatch = stripped.match(/compileSdk(?:Version)?\s*(?:=|\s)\s*(\d+)/);
    const compileSdk = compileSdkMatch ? parseInt(compileSdkMatch[1], 10) : null;
    const legacyPackaging = /useLegacyPackaging\s*=\s*true/i.test(stripped);

    const failures = findings.filter((f) => f.status === "fail");
    const warnings = findings.filter((f) => f.status === "warning");

    let verdict = "unknown";
    if (findings.length === 0) {
      verdict = "none-detected";
    } else if (failures.length > 0) {
      verdict = "fail";
    } else if (warnings.length > 0) {
      verdict = "warning";
    } else {
      verdict = "pass";
    }

    const recommendations = buildGradleRecommendations({
      findings,
      failures,
      warnings,
      agpVersion,
      compileSdk,
      legacyPackaging,
      verdict,
    });

    return {
      mode: "gradle",
      verdict,
      agpVersion,
      compileSdk,
      legacyPackaging,
      findings,
      recommendations,
    };
  }

  function classifyDependency(group, artifact, version, rawVersion) {
    const base = {
      group,
      artifact,
      coordinate: version ? `${group}:${artifact}:${version}` : `${group}:${artifact}`,
      version,
      rawVersion,
      status: "warning",
      category: "other",
      reason: "",
    };

    // Original Google Sceneform (archived 2021)
    if (group.startsWith("com.google.ar.sceneform")) {
      return Object.assign(base, {
        status: "fail",
        category: "google-sceneform",
        reason:
          "Archived Google Sceneform ships 4 KB-aligned native binaries (Filament/ARCore/libconverter_jni.so). Blocked on Google Play from Feb 1, 2027. NOT drop-in API-compatible with Sceneform 1.24.0.",
      });
    }

    // Sceneform Maintained (com.gorisse.thomas.sceneform:sceneform)
    if (group === "com.gorisse.thomas.sceneform") {
      if (!version) {
        return Object.assign(base, {
          status: "warning",
          category: "sceneform-maintained",
          reason: "Version could not be resolved. Sceneform Maintained 1.24.0+ is 16 KB aligned; 1.23.0 and older are 4 KB aligned.",
        });
      }
      const cmp = compareSemver(version, "1.24.0");
      if (cmp !== null && cmp >= 0) {
        return Object.assign(base, {
          status: "pass",
          category: "sceneform-maintained",
          reason: "Sceneform Maintained 1.24.0+ ships Filament 1.72.1 and ARCore 1.57.0, both 16 KB aligned.",
        });
      }
      const cmp123 = compareSemver(version, "1.23.0");
      return Object.assign(base, {
        status: "fail",
        category: cmp123 !== null && cmp123 >= 0 ? "sceneform-maintained-123" : "sceneform-maintained-old",
        reason:
          cmp123 !== null && cmp123 >= 0
            ? "Sceneform 1.23.x ships 4 KB Filament/ARCore binaries. Free API-compatible upgrade: bump to 1.24.0 (JDK 17, compileSdk 34+, AGP 8.5.1+)."
            : "Older Sceneform Maintained (< 1.23.0) ships 4 KB binaries and has API changes to 1.24.0 (LightProbe, Sun, Node.getParent()).",
      });
    }

    // SceneView (io.github.sceneview:sceneview / arsceneview)
    if (group === "io.github.sceneview") {
      if (!version) {
        return Object.assign(base, {
          status: "warning",
          category: "sceneview",
          reason: "Version could not be resolved. SceneView 2.3+ and 4.x are 16 KB aligned; 2.2.1 and older are 4 KB aligned.",
        });
      }
      const cmp23 = compareSemver(version, "2.3.0");
      if (cmp23 !== null && cmp23 < 0) {
        return Object.assign(base, {
          status: "fail",
          category: "sceneview-legacy",
          reason:
            "SceneView 2.2.1 and older bundle 4 KB-aligned Filament/ARCore libraries. Blocked on Play from Feb 1, 2027. Upgrading to 4.x involves Compose API changes (Scene/ARScene -> SceneView/ARSceneView).",
        });
      }
      const cmp4 = compareSemver(version, "4.0.0");
      if (cmp4 !== null && cmp4 < 0) {
        return Object.assign(base, {
          status: "pass",
          category: "sceneview-23-or-3",
          reason: "16 KB aligned, but on legacy 2.3/3.x line. Current maintained release is SceneView 4.x (90-day 2.3 LTS available if staying on 2.3).",
        });
      }
      return Object.assign(base, {
        status: "pass",
        category: "sceneview-4x",
        reason: "SceneView 4.x bundles 16 KB-aligned Filament and ARCore libraries.",
      });
    }

    // Filament direct
    if (group === "com.google.android.filament") {
      if (!version) {
        return Object.assign(base, {
          status: "warning",
          category: "filament",
          reason: "Filament version unresolved. Filament 1.53.0+ is required for 16 KB alignment.",
        });
      }
      const cmp = compareSemver(version, "1.53.0");
      return Object.assign(base, {
        status: cmp !== null && cmp >= 0 ? "pass" : "fail",
        category: "filament",
        reason:
          cmp !== null && cmp >= 0
            ? "Filament 1.53.0+ native libraries are 16 KB aligned."
            : "Filament < 1.53.0 native libraries are 4 KB aligned. Upgrade to Filament 1.53.0+ (or SceneView 4.x).",
      });
    }

    // ARCore direct
    if (group === "com.google.ar" && artifact === "core") {
      if (!version) {
        return Object.assign(base, {
          status: "warning",
          category: "arcore",
          reason: "ARCore version unresolved. ARCore 1.44.0+ is required for 16 KB alignment.",
        });
      }
      const cmp = compareSemver(version, "1.44.0");
      return Object.assign(base, {
        status: cmp !== null && cmp >= 0 ? "pass" : "fail",
        category: "arcore",
        reason:
          cmp !== null && cmp >= 0
            ? "ARCore 1.44.0+ native libraries are 16 KB aligned."
            : "ARCore < 1.44.0 native libraries are 4 KB aligned. Upgrade to ARCore 1.44.0+.",
      });
    }

    // Android Gradle Plugin
    if (group === "com.android.tools.build" && artifact === "gradle") {
      if (!version) {
        return Object.assign(base, {
          status: "warning",
          category: "agp",
          reason: "AGP version unresolved. AGP 8.5.1+ is required to 16 KB-align uncompressed .so files inside APKs.",
        });
      }
      const cmp = compareSemver(version, "8.5.1");
      return Object.assign(base, {
        status: cmp !== null && cmp >= 0 ? "pass" : "fail",
        category: "agp",
        reason:
          cmp !== null && cmp >= 0
            ? "AGP 8.5.1+ automatically 16 KB-aligns uncompressed native libraries inside APKs."
            : "AGP < 8.5.1 leaves uncompressed .so files aligned on 4 KB boundaries inside the APK zip, failing Google Play 16 KB checks even when the libraries themselves are updated.",
      });
    }

    return base;
  }

  function buildGradleRecommendations(ctx) {
    const out = {
      headline: "",
      path: "none",
      showPaidMigration: false,
      snippet: "",
      bullets: [],
    };

    if (ctx.verdict === "none-detected") {
      out.headline = "No Sceneform, SceneView, Filament, ARCore, or AGP dependencies found in the pasted snippet.";
      out.bullets.push(
        "Paste your app/build.gradle(.kts), root build.gradle(.kts), or gradle/libs.versions.toml — or drop your compiled .apk / .aab above to inspect every bundled .so binary directly."
      );
      return out;
    }

    const cats = new Set(ctx.findings.map((f) => f.category));
    const agpFail = ctx.findings.some((f) => f.category === "agp" && f.status === "fail");

    if (ctx.verdict === "pass") {
      out.headline = "Detected dependencies meet 16 KB alignment requirements.";
      if (!ctx.agpVersion) {
        out.bullets.push(
          "AGP version was not included in this snippet: double-check that your project uses AGP 8.5.1+ (or drop your built APK above to verify ZIP alignment)."
        );
      }
      if (ctx.compileSdk && ctx.compileSdk < 35) {
        out.bullets.push(
          `compileSdk is ${ctx.compileSdk}. Note that Google Play enforces 16 KB support for apps targeting Android 15 (API 35) and higher from February 1, 2027.`
        );
      }
      return out;
    }

    if (cats.has("google-sceneform")) {
      out.path = "migrate-sceneview-4x";
      out.showPaidMigration = true;
      out.headline = "Google Sceneform (1.15–1.17) will be blocked on Feb 1, 2027 — and is NOT a drop-in bump to Sceneform 1.24.0.";
      out.bullets.push(
        "Why: com.google.ar.sceneform:1.15–1.17 APIs like RenderableSource, PlaneDiscoveryController, SkeletonNode, LightProbe, and .sfb assets were removed or changed in maintained Sceneform 1.24.0."
      );
      out.bullets.push(
        "Recommended path: migrate directly to SceneView 4.x (Apache 2.0, Jetpack Compose + Filament + ARCore). Free DIY guide at sceneview.dev/docs/sceneform-replacement/."
      );
      out.bullets.push(
        "Want the maintainers to map or implement the migration before Feb 1, 2027? Fixed-price $500 Migration diagnostic (written plan in 10 business days), then optional $1,900 Migration PR."
      );
    } else if (cats.has("sceneform-maintained-123")) {
      out.path = "sceneform-1.24-free";
      out.showPaidMigration = true;
      out.headline = "Good news: Sceneform 1.23.x has a free, API-compatible 16 KB upgrade (1.24.0).";
      out.snippet = 'implementation("com.gorisse.thomas.sceneform:sceneform:1.24.0")';
      out.bullets.push(
        "Upgrade checklist: bump to 1.24.0, set compileSdk 34+, build with JDK 17 (Java/Kotlin target 17), Kotlin 1.9+, and AGP 8.5.1+ for APK alignment."
      );
      out.bullets.push(
        "Sceneform 1.24.0 is maintenance-only (no new features). If you also want to move to Jetpack Compose / SceneView 4.x, our migration guide is free and fixed-price migration packs start at $500."
      );
    } else if (cats.has("sceneform-maintained-old")) {
      out.path = "migrate-sceneview-4x";
      out.showPaidMigration = true;
      out.headline = "Older Sceneform Maintained (< 1.23.0) fails 16 KB and has breaking API changes to 1.24.0.";
      out.bullets.push(
        "Upgrading from 1.18–1.22 to 1.24.0 affects LightProbe, Sun, ArSceneView lighting, and Node.getParent()."
      );
      out.bullets.push(
        "You can upgrade to Sceneform 1.24.0 for free or move straight to SceneView 4.x (free guide, or fixed-price $500 diagnostic + $1,900 Migration PR)."
      );
    } else if (cats.has("sceneview-legacy")) {
      out.path = "migrate-sceneview-4x";
      out.showPaidMigration = true;
      out.headline = "SceneView 2.2 or older ships 4 KB native libraries and will be blocked on Feb 1, 2027.";
      out.bullets.push(
        "Upgrading from 2.x to 4.x updates the Compose API (Scene/ARScene/rememberNodes -> SceneView/ARSceneView). Free guide: sceneview.dev/docs/upgrading-from-2-3/."
      );
      out.bullets.push(
        "Need it done quickly with verified ARCore device captures? Start with the $500 Migration diagnostic, then the $1,900 Migration PR — or request 2.3 LTS ($1,800 / 90 days) if you must stay on 2.x."
      );
    } else if (agpFail && ctx.failures.length === 1) {
      out.path = "upgrade-agp";
      out.headline = "Upgrade Android Gradle Plugin to 8.5.1+ so APKs 16 KB-align uncompressed .so files.";
      out.bullets.push(
        "AGP < 8.5.1 aligns uncompressed .so entries on 4 KB zip offsets, causing Play Console 16 KB rejections even when all native libraries are updated."
      );
    } else {
      out.path = "upgrade-native-deps";
      out.headline = "One or more detected 3D/AR dependencies ship 4 KB-aligned native binaries.";
      out.bullets.push(
        "Upgrade Filament to 1.53.0+, ARCore to 1.44.0+, and AGP to 8.5.1+, then drop your built APK/AAB above to verify every 64-bit .so."
      );
    }

    if (agpFail && out.path !== "upgrade-agp") {
      out.bullets.push(
        `Your AGP version (${ctx.agpVersion}) is below 8.5.1: upgrade AGP to 8.5.1+ as well, otherwise uncompressed .so entries stay 4 KB-aligned inside the APK zip.`
      );
    }
    if (ctx.legacyPackaging) {
      out.bullets.push(
        "useLegacyPackaging = true is set: Android extracts .so files on install (larger disk footprint), which avoids the APK ZIP offset requirement, but every 64-bit .so still needs 16 KB ELF PT_LOAD alignment."
      );
    }

    return out;
  }

  // ─── Markdown Report Export (for Slack / Jira / Manager approval) ──────────

  function formatMarkdownReport(result) {
    const lines = [];
    if (result.mode === "archive") {
      lines.push(`# Android 16 KB Page-Size Check: ${result.fileName}`);
      lines.push("");
      lines.push(`- **Verdict:** ${result.verdict.toUpperCase()} (Google Play deadline: February 1, 2027 for apps targeting Android 15+)`);
      lines.push(`- **Archive:** ${result.archiveKind.toUpperCase()} (${(result.fileSize / (1024 * 1024)).toFixed(2)} MB)`);
      lines.push(
        `- **64-bit native libraries:** ${result.summary.passed64Count}/${result.summary.libs64Count} passed (${result.summary.elfFailCount} ELF 4 KB fail, ${result.summary.zipAlignFailCount} ZIP align fail)`
      );
      if (result.summary.sfbCount > 0) {
        lines.push(`- **Legacy .sfb assets:** ${result.summary.sfbCount}`);
      }
      lines.push("");
      lines.push(`**Summary:** ${result.recommendations.headline}`);
      lines.push("");

      const failing = result.libraries.filter((l) => l.status === "fail-elf" || l.status === "fail-zip-align");
      const rows = failing.length > 0 ? failing : result.libraries.filter((l) => l.is64Bit).slice(0, 20);
      if (rows.length > 0) {
        lines.push("| Library | ABI | ELF PT_LOAD align | APK ZIP align | Attribution | Status |");
        lines.push("|---|---|---|---|---|---|");
        for (const l of rows) {
          const elfStr = l.minLoadAlign ? `${l.minLoadAlign / 1024} KB (0x${l.minLoadAlign.toString(16)})` : "n/a";
          const zipStr = l.zipCheckApplies
            ? l.zipAligned16k
              ? "16 KB OK"
              : `FAIL (offset % 16384 = ${l.zipOffset % 16384})`
            : l.compressed
              ? "compressed"
              : "n/a (AAB)";
          const attr = l.fingerprint ? l.fingerprint.label : "Third-party / app native";
          lines.push(`| \`${l.filename}\` | \`${l.abi}\` | ${elfStr} | ${zipStr} | ${attr} | ${l.status} |`);
        }
        lines.push("");
      }
    } else {
      lines.push("# Android 16 KB Page-Size Dependency Check");
      lines.push("");
      lines.push(`- **Verdict:** ${result.verdict.toUpperCase()} (Google Play deadline: February 1, 2027)`);
      lines.push("");
      lines.push(`**Summary:** ${result.recommendations.headline}`);
      lines.push("");
      if (result.findings.length > 0) {
        lines.push("| Dependency | Status | Details |");
        lines.push("|---|---|---|");
        for (const f of result.findings) {
          lines.push(`| \`${f.coordinate}\` | ${f.status.toUpperCase()} | ${f.reason} |`);
        }
        lines.push("");
      }
    }

    if (result.recommendations.bullets.length > 0) {
      lines.push("## Next steps");
      for (const b of result.recommendations.bullets) {
        lines.push(`- ${b}`);
      }
      lines.push("");
    }
    if (result.recommendations.showPaidMigration) {
      lines.push(
        "Need the SceneView maintainers to plan or execute the migration? See https://sceneview.dev/teams.html?utm_source=16kb_report (sample $500 diagnostic report: https://sceneview.dev/migration-diagnostic-sample.html)."
      );
      lines.push("");
    }
    lines.push("_Checked locally (zero upload) with https://sceneview.dev/16kb/_");
    return lines.join("\n");
  }

  return {
    PAGE_SIZE_16K,
    parseElf64Alignment,
    analyzeArchive,
    analyzeGradleText,
    formatMarkdownReport,
  };
});

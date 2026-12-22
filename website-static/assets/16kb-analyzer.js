/**
 * SceneView 16 KB Page-Size & Sceneform/SceneView Readiness Analyzer.
 *
 * Pure JavaScript, zero external dependencies, runs 100% locally in the browser
 * (or in Node 22+ for automated tests). Files are never uploaded anywhere.
 *
 * Honesty contract:
 *  - Binary archives (.apk, .aab, .aar) are inspected completely; any truncated,
 *    corrupted, or encrypted ZIP central directory throws instead of producing
 *    a false "no native code" pass.
 *  - Gradle / Version Catalog text NEVER declares an app "16 KB ready": it flags
 *    known 4 KB versions it can prove statically, marks ranges/variables as
 *    unresolved, and tells you to verify your built APK or AAB for a full verdict.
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
  const PT_GNU_RELRO = 0x6474e552;
  const PF_W = 2;
  const ABI_64 = new Set(["arm64-v8a", "x86_64"]);
  const ABI_32 = new Set(["armeabi-v7a", "armeabi", "x86", "mips"]);

  // Strict concrete semver ONLY (rejects ranges like [2.2,2.3[, 2.+, latest.release, $var).
  const STRICT_SEMVER_RE = /^v?(\d+)\.(\d+)(?:\.(\d+))?(?:-[A-Za-z0-9.-]+)?(?:\+[A-Za-z0-9.-]+)?$/;

  const KNOWN_NATIVE_LIBS = {
    "libconverter_jni.so": {
      sdk: "google-sceneform",
      label: "Google Sceneform (archived, assets:1.15-1.17.1)",
      note: "Bundled by archived com.google.ar.sceneform:assets (4 KB aligned). Free 16 KB upgrade via maintained Sceneform 1.24.1 (convert .sfb to .glb with tools/sfb2glb.py, AGP 8.5.1+, minSdk 24), or move to SceneView 4.x.",
    },
    "libsceneform_runtime_schemas.so": {
      sdk: "google-sceneform",
      label: "Google Sceneform runtime (archived)",
      note: "Bundled by archived com.google.ar.sceneform:core (4 KB aligned). Free 16 KB upgrade via maintained Sceneform 1.24.1 (keep package names, convert .sfb to .glb, AGP 8.5.1+, minSdk 24), or move to SceneView 4.x.",
    },
    "libfilament-jni.so": {
      sdk: "filament",
      label: "Google Filament (Sceneform / SceneView / Filament)",
      note: "Filament < 1.53.0 is 4 KB aligned. Maintained Sceneform 1.24.1 ships 16 KB Filament; SceneView 4.x ships current 16 KB Filament.",
    },
    "libgltfio-jni.so": {
      sdk: "filament",
      label: "Google Filament gltfio (Sceneform / SceneView)",
      note: "Part of Google Filament. Upgrade to Sceneform 1.24.1, SceneView 4.x, or Filament 1.53.0+.",
    },
    "libfilamat-jni.so": {
      sdk: "filament",
      label: "Google Filament filamat (Sceneform / SceneView)",
      note: "Part of Google Filament. Upgrade to Sceneform 1.24.1, SceneView 4.x, or Filament 1.53.0+.",
    },
    "libfilament-utils-jni.so": {
      sdk: "filament",
      label: "Google Filament utils (Sceneform / SceneView)",
      note: "Part of Google Filament. Upgrade to Sceneform 1.24.1, SceneView 4.x, or Filament 1.53.0+.",
    },
    "libiblprefilter-jni.so": {
      sdk: "filament",
      label: "Google Filament IBL prefilter",
      note: "Part of Google Filament. Upgrade to Sceneform 1.24.1, SceneView 4.x, or Filament 1.53.0+.",
    },
    "libarcore_sdk_jni.so": {
      sdk: "arcore",
      label: "Google ARCore SDK (JNI)",
      note: "ARCore < 1.44.0 is 4 KB aligned. Maintained Sceneform 1.24.1 bundles 16 KB ARCore; SceneView 4.x bundles current ARCore.",
    },
    "libarcore_sdk_c.so": {
      sdk: "arcore",
      label: "Google ARCore SDK (C)",
      note: "ARCore < 1.44.0 is 4 KB aligned. Upgrade ARCore to 1.44.0+, Sceneform 1.24.1, or SceneView 4.x.",
    },
    "libarsceneview_jni.so": {
      sdk: "sceneview",
      label: "SceneView / ARSceneView bridge",
      note: "Upgrade to SceneView 2.3.4 (2.x API) or 4.x for 16 KB aligned native libraries.",
    },
  };

  function plural(n, singular, pluralForm) {
    return `${n} ${n === 1 ? singular : pluralForm}`;
  }

  function parseSemver(version) {
    if (!version || typeof version !== "string") return null;
    const m = version.trim().match(STRICT_SEMVER_RE);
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

  function isPowerOfTwo(n) {
    return Number.isSafeInteger(n) && n > 0 && (n & (n - 1)) === 0;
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

  /**
   * Strip block comments (`/* ... *\/`) and trailing line comments (`//` and `#`)
   * outside quoted strings so URLs inside quotes survive while end-of-line comments
   * like `implementation("...:4.82.0") // was "...:2.2.1"` never trigger false matches.
   */
  function stripComments(source) {
    let out = "";
    let i = 0;
    const n = source.length;
    let quote = null;
    while (i < n) {
      const ch = source[i];
      const next = i + 1 < n ? source[i + 1] : "";
      if (quote) {
        out += ch;
        if (ch === "\\" && i + 1 < n) {
          out += next;
          i += 2;
          continue;
        }
        if (ch === quote || ch === "\n") quote = null;
        i++;
        continue;
      }
      if (ch === '"' || ch === "'") {
        quote = ch;
        out += ch;
        i++;
        continue;
      }
      if (ch === "/" && next === "*") {
        i += 2;
        while (i < n && !(source[i] === "*" && i + 1 < n && source[i + 1] === "/")) {
          if (source[i] === "\n") out += "\n";
          i++;
        }
        i += 2;
        continue;
      }
      if ((ch === "/" && next === "/") || ch === "#") {
        while (i < n && source[i] !== "\n") i++;
        continue;
      }
      out += ch;
      i++;
    }
    return out;
  }

  // ─── ELF64 Program Header + GNU_RELRO Parser ───────────────────────────────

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
        relroAligned16k: true,
        relroEnd: null,
      };
    }
    if (eiData !== 1) {
      return { ok: false, isElf64: true, error: "Unsupported big-endian ELF64 binary" };
    }

    const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    const eMachine = view.getUint16(18, true);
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
    let relro = null;
    let minLoadAlign = Infinity;

    for (let i = 0; i < ePhnum; i++) {
      const off = ePhoff + i * ePhentsize;
      const pType = view.getUint32(off, true);
      const pFlags = view.getUint32(off + 4, true);
      const pOffset = readUint64LE(view, off + 8);
      const pVaddr = readUint64LE(view, off + 16);
      const pMemsz = readUint64LE(view, off + 40);
      const pAlign = readUint64LE(view, off + 48);

      if (pType === PT_LOAD) {
        const aligned16k = pAlign >= PAGE_SIZE_16K && isPowerOfTwo(pAlign);
        if (pAlign < minLoadAlign) minLoadAlign = pAlign;
        loadSegments.push({
          index: i,
          pFlags,
          pOffset,
          pVaddr,
          pMemsz,
          pAlign,
          aligned16k,
        });
      } else if (pType === PT_GNU_RELRO) {
        relro = { pVaddr, pMemsz, end: pVaddr + pMemsz };
      }
    }

    if (loadSegments.length === 0) {
      return { ok: false, isElf64: true, error: "No PT_LOAD segments found in ELF64 binary" };
    }

    let relroAligned16k = true;
    if (relro && relro.end % PAGE_SIZE_16K !== 0) {
      for (const seg of loadSegments) {
        const segEnd = seg.pVaddr + seg.pMemsz;
        const containsRelro = seg.pVaddr <= relro.pVaddr && relro.pVaddr < segEnd;
        const isWritable = (seg.pFlags & PF_W) !== 0;
        if (containsRelro && isWritable && segEnd > relro.end) {
          relroAligned16k = false;
          break;
        }
      }
    }

    const allAligned = loadSegments.every((seg) => seg.aligned16k);
    return {
      ok: true,
      isElf64: true,
      bits: 64,
      eMachine,
      minLoadAlign,
      aligned16k: allAligned,
      relroAligned16k,
      relroEnd: relro ? relro.end : null,
      loadSegments,
    };
  }

  // ─── BundleConfig.pb Protobuf Parser (for .aab files) ──────────────────────

  function readVarint(bytes, state) {
    let result = 0;
    let multiplier = 1;
    let count = 0;
    while (state.pos < bytes.length && count < 10) {
      const b = bytes[state.pos++];
      result += (b & 0x7f) * multiplier;
      if ((b & 0x80) === 0) return result;
      multiplier *= 128;
      count++;
    }
    throw new Error("Truncated varint in BundleConfig.pb");
  }

  function skipField(bytes, state, wireType) {
    if (wireType === 0) {
      readVarint(bytes, state);
    } else if (wireType === 1) {
      state.pos += 8;
    } else if (wireType === 2) {
      const len = readVarint(bytes, state);
      state.pos += len;
    } else if (wireType === 5) {
      state.pos += 4;
    } else {
      throw new Error(`Unsupported protobuf wire type ${wireType}`);
    }
    if (state.pos > bytes.length) throw new Error("Truncated field in BundleConfig.pb");
  }

  function decodeSubmessage(bytes, start, end, onField) {
    const state = { pos: start };
    while (state.pos < end) {
      const tag = readVarint(bytes, state);
      const fieldNum = Math.floor(tag / 8);
      const wireType = tag & 7;
      if (wireType === 2) {
        const len = readVarint(bytes, state);
        const fStart = state.pos;
        const fEnd = fStart + len;
        if (fEnd > end) throw new Error("Length-delimited field exceeds message bounds");
        state.pos = fEnd;
        onField(fieldNum, wireType, { start: fStart, end: fEnd });
      } else if (wireType === 0) {
        const val = readVarint(bytes, state);
        onField(fieldNum, wireType, val);
      } else {
        skipField(bytes, state, wireType);
      }
    }
  }

  const PAGE_ALIGNMENT_NAMES = {
    0: "PAGE_ALIGNMENT_UNSPECIFIED",
    1: "PAGE_ALIGNMENT_4K",
    2: "PAGE_ALIGNMENT_16K",
    3: "PAGE_ALIGNMENT_64K",
  };

  function parseBundleConfig(bytes) {
    if (!bytes || bytes.length === 0) {
      return { ok: false, error: "Empty BundleConfig.pb" };
    }

    let bundletoolVersion = null;
    let hasUncompressNativeLibs = false;
    let explicitUncompressEnabled = false;
    let explicitAlignmentCode = 0;

    try {
      decodeSubmessage(bytes, 0, bytes.length, (fieldNum, wireType, val) => {
        if (fieldNum === 1 && wireType === 2) {
          decodeSubmessage(bytes, val.start, val.end, (f, wt, v) => {
            if (f === 2 && wt === 2) {
              bundletoolVersion = decodeUtf8(bytes.subarray(v.start, v.end));
            }
          });
        } else if (fieldNum === 2 && wireType === 2) {
          decodeSubmessage(bytes, val.start, val.end, (f, wt, v) => {
            if (f === 2 && wt === 2) {
              hasUncompressNativeLibs = true;
              decodeSubmessage(bytes, v.start, v.end, (uf, uwt, uv) => {
                if (uf === 1 && uwt === 0) explicitUncompressEnabled = uv !== 0;
                if (uf === 2 && uwt === 0) explicitAlignmentCode = uv;
              });
            }
          });
        }
      });
    } catch (err) {
      return { ok: false, error: err instanceof Error ? err.message : String(err) };
    }

    const parsedBt = parseSemver(bundletoolVersion);
    const defaultUncompress = parsedBt ? compareSemver(parsedBt, [0, 6, 0]) >= 0 : null;
    const defaultAlignment = parsedBt
      ? compareSemver(parsedBt, [1, 17, 0]) >= 0
        ? "PAGE_ALIGNMENT_16K"
        : "PAGE_ALIGNMENT_4K"
      : null;

    const effectiveUncompress = hasUncompressNativeLibs ? explicitUncompressEnabled : defaultUncompress;
    const explicitAlignment = PAGE_ALIGNMENT_NAMES[explicitAlignmentCode] || "PAGE_ALIGNMENT_UNSPECIFIED";
    const effectiveAlignment =
      explicitAlignmentCode !== 0 ? explicitAlignment : defaultAlignment || "PAGE_ALIGNMENT_UNSPECIFIED";

    let status = "unknown";
    if (effectiveUncompress === false) {
      status = "compressed";
    } else if (effectiveUncompress === true) {
      if (effectiveAlignment === "PAGE_ALIGNMENT_16K" || effectiveAlignment === "PAGE_ALIGNMENT_64K") {
        status = "pass";
      } else if (effectiveAlignment === "PAGE_ALIGNMENT_4K") {
        status = "fail";
      } else {
        status = "unknown";
      }
    }

    return {
      ok: true,
      bundletoolVersion,
      hasUncompressNativeLibs,
      effectiveUncompress,
      explicitAlignment,
      effectiveAlignment,
      status,
    };
  }

  // ─── Inflate Helper ────────────────────────────────────────────────────────

  async function inflateRawPrefix(compressedBytes, maxOutputBytes) {
    if (typeof DecompressionStream !== "undefined") {
      const ds = new DecompressionStream("deflate-raw");
      const writer = ds.writable.getWriter();
      const reader = ds.readable.getReader();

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

  // ─── Strict Sliced ZIP32/ZIP64 Reader ──────────────────────────────────────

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
      throw new Error("File is too small to be a valid APK, AAB, or AAR archive");
    }

    const tailSize = Math.min(fileSize, 65557);
    const tailStart = fileSize - tailSize;
    const tail = await reader.read(tailStart, fileSize);
    const tailView = new DataView(tail.buffer, tail.byteOffset, tail.byteLength);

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
      throw new Error("Not a valid APK, AAB, or AAR archive (ZIP End of Central Directory not found)");
    }

    let totalEntries = tailView.getUint16(eocdPos + 10, true);
    let cdSize = tailView.getUint32(eocdPos + 12, true);
    let cdOffset = tailView.getUint32(eocdPos + 16, true);
    let usedZip64 = false;

    if (
      (totalEntries === 0xffff || cdSize === 0xffffffff || cdOffset === 0xffffffff) &&
      eocdPos >= 20 &&
      tailView.getUint32(eocdPos - 20, true) === 0x07064b50
    ) {
      const zip64EocdOffset = readUint64LE(tailView, eocdPos - 12);
      const z64 = await reader.read(zip64EocdOffset, zip64EocdOffset + 56);
      const z64View = new DataView(z64.buffer, z64.byteOffset, z64.byteLength);
      if (z64.byteLength < 56 || z64View.getUint32(0, true) !== 0x06064b50) {
        throw new Error("Corrupted ZIP64 End of Central Directory record");
      }
      totalEntries = readUint64LE(z64View, 32);
      cdSize = readUint64LE(z64View, 40);
      cdOffset = readUint64LE(z64View, 48);
      usedZip64 = true;
    }

    if (cdOffset + cdSize > fileSize || cdSize > 64 * 1024 * 1024) {
      throw new Error("Corrupted or truncated ZIP Central Directory bounds");
    }

    const cd = await reader.read(cdOffset, cdOffset + cdSize);
    if (cd.byteLength !== cdSize) {
      throw new Error("Truncated ZIP Central Directory");
    }
    const cdView = new DataView(cd.buffer, cd.byteOffset, cd.byteLength);

    const entries = [];
    let pos = 0;
    while (pos < cd.byteLength) {
      if (pos + 46 > cd.byteLength) {
        throw new Error("Truncated ZIP Central Directory entry");
      }
      if (cdView.getUint32(pos, true) !== 0x02014b50) {
        throw new Error("Corrupted ZIP Central Directory entry signature");
      }
      const flags = cdView.getUint16(pos + 8, true);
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
      if (nextPos > cd.byteLength) {
        throw new Error("Truncated ZIP Central Directory entry payload");
      }

      const name = decodeUtf8(cd.subarray(nameStart, extraStart));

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
        flags,
        compressionMethod,
        compressedSize,
        uncompressedSize,
        localHeaderOffset,
      });
      pos = nextPos;
    }

    if ((usedZip64 || totalEntries < 0xffff) && entries.length !== totalEntries) {
      throw new Error(
        `Incomplete ZIP Central Directory (expected ${totalEntries} entries, read ${entries.length})`
      );
    }

    return { totalEntries, entries };
  }

  async function readEntryPayload(reader, entry, maxBytes) {
    if ((entry.flags & 1) !== 0) {
      throw new Error("Encrypted ZIP entry cannot be inspected");
    }
    const lfh = await reader.read(entry.localHeaderOffset, entry.localHeaderOffset + 30);
    if (lfh.byteLength < 30) throw new Error("Truncated ZIP local file header");
    const lfhView = new DataView(lfh.buffer, lfh.byteOffset, lfh.byteLength);
    if (lfhView.getUint32(0, true) !== 0x04034b50) {
      throw new Error("Corrupted ZIP local file header signature");
    }
    const lfhNameLen = lfhView.getUint16(26, true);
    const lfhExtraLen = lfhView.getUint16(28, true);
    const dataOffset = entry.localHeaderOffset + 30 + lfhNameLen + lfhExtraLen;
    const compressed = entry.compressionMethod !== 0;

    if (!compressed) {
      const toRead = Math.min(entry.uncompressedSize, maxBytes);
      const data = await reader.read(dataOffset, dataOffset + toRead);
      return { data, dataOffset, compressed };
    }
    if (entry.compressionMethod !== 8) {
      throw new Error(`Unsupported ZIP compression method ${entry.compressionMethod}`);
    }
    const compChunkSize = Math.min(entry.compressedSize, Math.max(65536, maxBytes * 2));
    const compBytes = await reader.read(dataOffset, dataOffset + compChunkSize);
    const data = await inflateRawPrefix(compBytes, maxBytes);
    return { data, dataOffset, compressed };
  }

  function normalizeAbiToken(rawAbi) {
    const clean = String(rawAbi || "").trim();
    if (/^arm64-v8a\b/i.test(clean)) return "arm64-v8a";
    if (/^x86_64\b/i.test(clean)) return "x86_64";
    if (/^armeabi-v7a\b/i.test(clean)) return "armeabi-v7a";
    if (/^armeabi\b/i.test(clean)) return "armeabi";
    if (/^x86\b/i.test(clean)) return "x86";
    if (/^riscv64\b/i.test(clean)) return "riscv64";
    return clean;
  }

  function inferAbiFromElfMachine(eMachine) {
    if (eMachine === 183) return "arm64-v8a";
    if (eMachine === 62) return "x86_64";
    if (eMachine === 243) return "riscv64";
    return "64-bit";
  }

  function extractAbiFromPath(entryPath) {
    // 1. APK / AAB / AAR JNI: lib/<abi>/<name>.so or jni/<abi>/<name>.so
    const std = entryPath.match(/(?:^|\/)(?:lib|jni)\/([^/]+)\/([^/]+\.so)$/i);
    if (std) return { abi: normalizeAbiToken(std[1]), filename: std[2], kind: "standard" };
    // 2. AAR Prefab: prefab/modules/<module>/libs/android.<abi>/<name>.so
    const prefab = entryPath.match(
      /(?:^|\/)prefab\/modules\/[^/]+\/libs\/android\.([^/]+)\/([^/]+\.so)$/i
    );
    if (prefab) return { abi: normalizeAbiToken(prefab[1]), filename: prefab[2], kind: "prefab" };
    // 3. Any other .so anywhere in the archive (custom prefab dir, assets, etc.) — inspect ELF header to classify
    const anySo = entryPath.match(/(?:^|\/)([^/]+\.so)$/i);
    if (anySo) return { abi: null, filename: anySo[1], kind: "other" };
    return null;
  }

  function fingerprintLibrary(filename) {
    const exact = KNOWN_NATIVE_LIBS[filename];
    if (exact) return exact;
    if (/^libsceneview/i.test(filename)) {
      return {
        sdk: "sceneview",
        label: "SceneView native library",
        note: "Upgrade to SceneView 2.3.4 (2.x API) or 4.x for 16 KB aligned native libraries.",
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

  // ─── APK / AAB / AAR Analyzer ──────────────────────────────────────────────

  async function analyzeArchive(source, options) {
    const opts = options || {};
    const fileName = opts.fileName || (source && source.name) || "app.apk";
    const isAabByExt = /\.aab$/i.test(fileName);
    const isAarByExt = /\.aar$/i.test(fileName);
    const reader = makeSliceReader(source);
    const { entries } = await readZipEntries(reader);

    let hasManifest = false;
    let isBundleByStructure = false;
    let isAarByStructure = false;
    let bundleConfigEntry = null;
    const sfbAssets = [];
    const detectedSdks = new Set();

    for (const entry of entries) {
      if (
        entry.name === "AndroidManifest.xml" ||
        entry.name === "base/manifest/AndroidManifest.xml" ||
        entry.name === "classes.dex"
      ) {
        hasManifest = true;
      }
      if (entry.name === "BundleConfig.pb") {
        isBundleByStructure = true;
        bundleConfigEntry = entry;
      } else if (entry.name.startsWith("base/lib/") || entry.name.startsWith("base/manifest/")) {
        isBundleByStructure = true;
      }
      if (
        (entry.name.startsWith("jni/") || entry.name.startsWith("prefab/")) &&
        entry.name.endsWith(".so")
      ) {
        isAarByStructure = true;
      }
      if (/\.sfb$/i.test(entry.name)) {
        sfbAssets.push(entry.name);
        detectedSdks.add("google-sceneform");
      }
    }

    const archiveKind =
      isAabByExt || isBundleByStructure
        ? "aab"
        : isAarByExt || isAarByStructure
          ? "aar"
          : "apk";

    let bundleConfig = null;
    if (archiveKind === "aab") {
      if (bundleConfigEntry) {
        try {
          const payload = await readEntryPayload(reader, bundleConfigEntry, 256 * 1024);
          bundleConfig = parseBundleConfig(payload.data);
        } catch (err) {
          bundleConfig = { ok: false, error: err instanceof Error ? err.message : String(err) };
        }
      } else {
        bundleConfig = { ok: false, error: "BundleConfig.pb not found in AAB archive" };
      }
    }

    const libraries = [];
    for (const entry of entries) {
      const libInfo = extractAbiFromPath(entry.name);
      if (!libInfo) continue;

      let { abi } = libInfo;
      const { filename, kind } = libInfo;
      const fp = fingerprintLibrary(filename);
      if (fp) detectedSdks.add(fp.sdk);

      // Known 32-bit ABI directory: exempt without inflating payload
      if (abi && !ABI_64.has(abi) && ABI_32.has(abi)) {
        libraries.push({
          path: entry.name,
          abi,
          filename,
          is64Bit: false,
          is32Bit: true,
          compressed: entry.compressionMethod !== 0,
          uncompressedSize: entry.uncompressedSize,
          status: "exempt-32bit",
          elfAligned16k: null,
          relroAligned16k: null,
          minLoadAlign: null,
          zipOffset: null,
          zipAligned16k: null,
          zipCheckApplies: false,
          elfFailed: false,
          relroFailed: false,
          zipFailed: false,
          fingerprint: fp,
        });
        continue;
      }

      let dataOffset = null;
      let compressed = entry.compressionMethod !== 0;
      let parseError = null;
      let elfResult = null;

      try {
        let payload = await readEntryPayload(reader, entry, 16384);
        dataOffset = payload.dataOffset;
        compressed = payload.compressed;
        elfResult = parseElf64Alignment(payload.data);
        if (!elfResult.ok && elfResult.neededBytes && elfResult.neededBytes <= 512 * 1024) {
          payload = await readEntryPayload(reader, entry, elfResult.neededBytes);
          elfResult = parseElf64Alignment(payload.data);
        }
      } catch (err) {
        parseError = err instanceof Error ? err.message : String(err);
      }

      // If path did not name an ABI (e.g. custom prefab dir or assets/*.so), classify from ELF header
      if (!abi) {
        if (elfResult && elfResult.ok && !elfResult.isElf64) {
          libraries.push({
            path: entry.name,
            abi: elfResult.bits === 32 ? "32-bit" : "unknown",
            filename,
            is64Bit: false,
            is32Bit: elfResult.bits === 32,
            compressed,
            uncompressedSize: entry.uncompressedSize,
            status: "exempt-32bit",
            elfAligned16k: null,
            relroAligned16k: null,
            minLoadAlign: null,
            zipOffset: dataOffset,
            zipAligned16k: null,
            zipCheckApplies: false,
            elfFailed: false,
            relroFailed: false,
            zipFailed: false,
            fingerprint: fp,
          });
          continue;
        }
        abi = elfResult && elfResult.ok ? inferAbiFromElfMachine(elfResult.eMachine) : "unknown";
      }

      const zipCheckApplies = archiveKind === "apk" && !compressed && kind === "standard";
      const zipAligned16k =
        zipCheckApplies && dataOffset !== null ? dataOffset % PAGE_SIZE_16K === 0 : null;

      const parsedOk = !parseError && elfResult && elfResult.ok && elfResult.isElf64;
      const elfFailed = Boolean(parsedOk && !elfResult.aligned16k);
      const relroFailed = Boolean(parsedOk && !elfResult.relroAligned16k);
      const zipFailed = Boolean(zipCheckApplies && !zipAligned16k);

      let status = "pass";
      if (!parsedOk) {
        status = "parse-error";
      } else if (elfFailed && zipFailed) {
        status = "fail-elf-zip";
      } else if (relroFailed && zipFailed) {
        status = "fail-relro-zip";
      } else if (elfFailed) {
        status = "fail-elf";
      } else if (relroFailed) {
        status = "fail-relro";
      } else if (zipFailed) {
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
        elfAligned16k: parsedOk ? elfResult.aligned16k : null,
        relroAligned16k: parsedOk ? elfResult.relroAligned16k : null,
        relroEnd: parsedOk ? elfResult.relroEnd : null,
        minLoadAlign: parsedOk ? elfResult.minLoadAlign : null,
        loadSegments: parsedOk ? elfResult.loadSegments : [],
        zipOffset: dataOffset,
        zipAligned16k,
        zipCheckApplies,
        elfFailed,
        relroFailed,
        zipFailed,
        error: parseError || (elfResult && !elfResult.ok ? elfResult.error : null),
        fingerprint: fp,
      });
    }

    const libs64 = libraries.filter((l) => l.is64Bit);
    const libs32 = libraries.filter((l) => l.is32Bit);
    const elfFailures = libs64.filter((l) => l.elfFailed);
    const relroFailures = libs64.filter((l) => l.relroFailed);
    const zipFailures = libs64.filter((l) => l.zipFailed);
    const parseErrors = libs64.filter((l) => l.status === "parse-error");
    const compressed64 = libs64.filter((l) => l.compressed);

    const aabAlignmentFailed =
      archiveKind === "aab" && libs64.length > 0 && bundleConfig && bundleConfig.ok && bundleConfig.status === "fail";
    const aabAlignmentUnknown =
      archiveKind === "aab" &&
      libs64.length > 0 &&
      (!bundleConfig || !bundleConfig.ok || bundleConfig.status === "unknown");

    let verdict = "pass";
    if (!hasManifest && !isBundleByStructure && !isAarByStructure && libraries.length === 0) {
      verdict = "not-android-archive";
    } else if (elfFailures.length > 0 || relroFailures.length > 0 || zipFailures.length > 0 || aabAlignmentFailed) {
      verdict = "fail";
    } else if (parseErrors.length > 0 || aabAlignmentUnknown) {
      verdict = "warning";
    } else if (libs64.length === 0 && libs32.length > 0) {
      verdict = "warning";
    } else if (libs64.length === 0) {
      verdict = "no-native-64";
    }

    const recommendations = buildArchiveRecommendations({
      archiveKind,
      verdict,
      libs64,
      libs32,
      elfFailures,
      relroFailures,
      zipFailures,
      parseErrors,
      compressed64,
      bundleConfig,
      aabAlignmentFailed,
      aabAlignmentUnknown,
      sfbAssets,
      detectedSdks: [...detectedSdks],
    });

    return {
      mode: "archive",
      fileName,
      fileSize: reader.size,
      archiveKind,
      hasManifest,
      totalEntries: entries.length,
      bundleConfig,
      verdict,
      summary: {
        totalNativeLibs: libraries.length,
        libs64Count: libs64.length,
        libs32Count: libs32.length,
        passed64Count: libs64.filter((l) => l.status === "pass").length,
        elfFailCount: elfFailures.length,
        relroFailCount: relroFailures.length,
        zipAlignFailCount: zipFailures.length,
        aabAlignFail: Boolean(aabAlignmentFailed),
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

    if (ctx.verdict === "not-android-archive") {
      out.headline = "This ZIP does not look like an Android APK, AAB, or AAR.";
      out.bullets.push(
        "No AndroidManifest.xml, BundleConfig.pb, or native .so libraries were found. Drop a built .apk, .aab, or .aar file."
      );
      return out;
    }

    if (ctx.verdict === "no-native-64") {
      out.headline = "No native libraries (.so) found — pure Java/Kotlin apps are already 16 KB compatible.";
      out.bullets.push(
        "Google Play's 16 KB page-size requirement applies to apps with 64-bit native code (C/C++ or SDKs bundling .so files)."
      );
      return out;
    }

    if (ctx.verdict === "warning") {
      if (ctx.parseErrors.length > 0) {
        out.headline = `Could not inspect ${ctx.parseErrors.length} of ${plural(ctx.libs64.length, "64-bit native library", "64-bit native libraries")} — manual verification required.`;
        out.bullets.push(
          `${plural(ctx.parseErrors.length, "64-bit .so entry", "64-bit .so entries")} could not be parsed in the browser (truncated, corrupted, encrypted, or unsupported compression). Do not assume this build is 16 KB ready.`
        );
        out.bullets.push(
          "Verify locally with Android Studio (Build > Analyze APK), Google's check_elf_alignment.sh, or llvm-readelf -Wl on each flagged .so."
        );
      } else if (ctx.aabAlignmentUnknown) {
        out.headline = `All ${plural(ctx.libs64.length, "64-bit .so library passes", "64-bit .so libraries pass")} ELF and RELRO checks, but AAB zip alignment could not be confirmed from BundleConfig.pb.`;
        out.bullets.push(
          "Run `bundletool dump config --bundle=your-app.aab | grep alignment` and confirm it prints `PAGE_ALIGNMENT_16K` (AGP 8.5.1+)."
        );
      } else if (ctx.libs64.length === 0 && ctx.libs32.length > 0) {
        out.headline = `Only ${plural(ctx.libs32.length, "32-bit native library", "32-bit native libraries")} found — cannot verify 16 KB readiness from this file.`;
        out.bullets.push(
          "Google Play requires 64-bit native libraries (arm64-v8a) for apps with native code. Make sure you dropped a universal APK/AAB or an arm64-v8a split, not a 32-bit-only split APK."
        );
      }
      return out;
    }

    if (ctx.verdict === "pass") {
      const libsPhrase = plural(ctx.libs64.length, "64-bit native library", "64-bit native libraries");
      const verb = ctx.libs64.length === 1 ? "passes" : "pass";
      out.headline =
        ctx.archiveKind === "aar"
          ? `All ${libsPhrase} in this AAR ${verb} 16 KB ELF and RELRO checks.`
          : `All ${libsPhrase} ${verb} 16 KB ELF, RELRO, and packaging checks.`;
      if (ctx.archiveKind === "aab" && ctx.bundleConfig) {
        if (ctx.bundleConfig.status === "compressed") {
          out.bullets.push(
            "BundleConfig.pb disables uncompressed native libraries (extractNativeLibs=true / compressed .so). Every 64-bit ELF and RELRO segment is 16 KB aligned."
          );
        } else {
          out.bullets.push(
            `BundleConfig.pb requests ${ctx.bundleConfig.effectiveAlignment}` +
              (ctx.bundleConfig.bundletoolVersion ? ` (bundletool ${ctx.bundleConfig.bundletoolVersion})` : "") +
              ", so Google Play will generate 16 KB zip-aligned split APKs."
          );
        }
      } else if (ctx.archiveKind === "aar") {
        out.bullets.push(
          "This checks the library's .so binaries only. Still verify your final release APK or AAB (built with AGP 8.5.1+ or compressed native libraries)."
        );
      } else if (ctx.compressed64.length > 0) {
        out.bullets.push(
          `${plural(ctx.compressed64.length, "64-bit .so file is", "64-bit .so files are")} stored compressed (extractNativeLibs=true / useLegacyPackaging=true). Their ELF and RELRO segments are 16 KB aligned.`
        );
      }
      out.bullets.push(
        "Reminder: static binary checks cannot detect runtime C/C++ code that hardcodes a 4096-byte PAGE_SIZE — test your app on a 16 KB Android 15+ emulator or device."
      );
      if (ctx.sfbAssets.length > 0) {
        out.bullets.push(
          `Found ${plural(ctx.sfbAssets.length, "legacy .sfb Sceneform asset", "legacy .sfb Sceneform assets")}. Consider migrating to glTF/GLB with SceneView 4.x.`
        );
      }
      return out;
    }

    const hasGoogleSceneform =
      ctx.detectedSdks.includes("google-sceneform") || ctx.sfbAssets.length > 0;
    const allBinaryFails = ctx.elfFailures.concat(ctx.relroFailures);
    const has3dArFail = allBinaryFails.some(
      (l) => l.fingerprint && ["google-sceneform", "filament", "arcore", "sceneview"].includes(l.fingerprint.sdk)
    );
    const hasNon3dFail = allBinaryFails.some(
      (l) => !l.fingerprint || !["google-sceneform", "filament", "arcore", "sceneview"].includes(l.fingerprint.sdk)
    );

    if (allBinaryFails.length === 0 && (ctx.zipFailures.length > 0 || ctx.aabAlignmentFailed)) {
      out.path = "upgrade-agp";
      if (ctx.aabAlignmentFailed) {
        out.headline = `Native .so binaries are 16 KB aligned, but BundleConfig.pb requests 4 KB APK alignment (${ctx.bundleConfig.effectiveAlignment}).`;
        out.bullets.push(
          "This typically happens with AGP 8.3–8.5.0 (bundletool < 1.17.0): even when every .so passes ELF alignment, Google Play generates 4 KB zip-aligned APKs from this AAB and blocks release."
        );
        out.bullets.push(
          "Fix: upgrade Android Gradle Plugin (AGP) to 8.5.1 or newer, rebuild the AAB, and confirm `bundletool dump config --bundle=app.aab | grep alignment` prints `PAGE_ALIGNMENT_16K`."
        );
      } else {
        out.headline = `ELF binaries are 16 KB aligned, but ${plural(ctx.zipFailures.length, "uncompressed .so file fails", "uncompressed .so files fail")} APK ZIP 16 KB alignment.`;
        out.bullets.push(
          "This is the classic AGP < 8.5.1 trap: your native libraries are 16 KB aligned, but the APK zip packer placed them at a 4 KB offset (offset % 16384 != 0). Google's `zipalign -c -P 16 4` and Play still reject this."
        );
        out.bullets.push(
          "Fix: upgrade AGP to 8.5.1+ (or set `jniLibs.useLegacyPackaging = true` as a temporary workaround, which increases install size)."
        );
      }
      return out;
    }

    if (hasGoogleSceneform) {
      out.path = "sceneform-1.24-free";
      out.showPaidMigration = true;
      out.headline = `Fails Feb 1, 2027 Play 16 KB check: archived Google Sceneform binaries detected (${plural(allBinaryFails.length, "non-compliant .so", "non-compliant .so files")}).`;
      out.bullets.push(
        "Free 16 KB upgrade: use maintained Sceneform 1.24.1 (com.gorisse.thomas.sceneform:sceneform:1.24.1) and follow the upgrade list (https://github.com/sceneview/sceneform-android#upgrade-from-googles-sceneform-comgooglearsceneform-115-to-1171). The packages keep their names; convert .sfb models to .glb with tools/sfb2glb.py, set minSdk 24, use AGP 8.5.1+, and check your other native libraries."
      );
      out.bullets.push(
        "Want Jetpack Compose, modern Filament PBR, and active AR features instead of the maintenance-only View fork? Move to SceneView 4.x (free guide at sceneview.dev/docs/sceneform-replacement/, or fixed-price $500 Migration diagnostic + optional $1,900 Migration PR)."
      );
    } else if (has3dArFail) {
      out.path = "sceneform-or-sceneview-upgrade";
      out.showPaidMigration = true;
      out.headline = `Fails Feb 1, 2027 Play 16 KB check: ${plural(allBinaryFails.length, "non-compliant native library", "non-compliant native libraries")} including Filament or ARCore.`;
      out.bullets.push(
        "If your app uses com.gorisse.thomas.sceneform:sceneform (1.23 or earlier): changing the version to 1.24.1 is free (requires JDK 17, compileSdk 34+, Kotlin 1.9+, and AGP 8.5.1+ for uncompressed 16 KB packaging)."
      );
      out.bullets.push(
        "If your app uses SceneView 2.0.1–2.2.1: changing the version to 2.3.4 is free and keeps the 2.x API (JVM target 21, Kotlin 2.1+; for AR, compileSdk 36 and AGP 8.9.1+). Steps: sceneview.dev/docs/upgrading-from-2-3/#from-20-21-or-22."
      );
      out.bullets.push(
        "If your app uses SceneView 2.0.0 or older: move to SceneView 4.x (free guide or fixed-price $500 diagnostic + $1,900 Migration PR). Not sure which one? Paste your build.gradle to see exact dependencies."
      );
    } else if (ctx.elfFailures.length === 0 && ctx.relroFailures.length > 0) {
      out.path = "third-party-sdk";
      out.headline = `Fails 16 KB RELRO check: ${plural(ctx.relroFailures.length, "64-bit native library has a misaligned GNU_RELRO end address", "64-bit native libraries have misaligned GNU_RELRO end addresses")}.`;
      out.bullets.push(
        "The PT_LOAD segments are 16 KB aligned, but writable data shares a 16 KB page with GNU_RELRO (typical of NDK r27 or older without -z max-page-size=16384 / -z common-page-size=16384), which can cause SIGSEGV on 16 KB devices."
      );
      out.bullets.push(
        "Rebuild or update those native SDKs with NDK r28+ and re-verify with APK Analyzer or llvm-readelf -Wl."
      );
    } else {
      out.path = "third-party-sdk";
      out.headline = `Fails Feb 1, 2027 Play 16 KB check: ${plural(allBinaryFails.length, "64-bit native library is", "64-bit native libraries are")} not 16 KB compliant.`;
      out.bullets.push(
        "Identify the Gradle dependency shipping each red .so file below and upgrade it to a version compiled with NDK r28+ (or -Wl,-z,max-page-size=16384), then rebuild with AGP 8.5.1+."
      );
    }

    if (has3dArFail && hasNon3dFail) {
      out.bullets.push(
        "Non-3D third-party native libraries also fail in this build — those SDKs must be upgraded separately alongside Sceneform or SceneView."
      );
    }
    if (ctx.zipFailures.length > 0) {
      out.bullets.push(
        `Additionally, ${plural(ctx.zipFailures.length, "uncompressed .so entry is", "uncompressed .so entries are")} only 4 KB aligned in the APK ZIP — upgrade AGP to 8.5.1+.`
      );
    }
    if (ctx.aabAlignmentFailed) {
      out.bullets.push(
        `Additionally, BundleConfig.pb requests ${ctx.bundleConfig.effectiveAlignment} — upgrade AGP to 8.5.1+ so Play generates 16 KB-aligned APKs.`
      );
    }
    if (ctx.parseErrors.length > 0) {
      out.bullets.push(
        `Note: ${plural(ctx.parseErrors.length, "additional 64-bit .so file", "additional 64-bit .so files")} could not be parsed in the browser — check them with Android Studio APK Analyzer.`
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
      const simple = line.match(/^\s*([\w.-]+)\s*=\s*["']([^"']+)["']/);
      if (simple) {
        versions[simple[1]] = simple[2];
        continue;
      }
      const rich = line.match(
        /^\s*([\w.-]+)\s*=\s*\{[^}]*\b(?:strictly|require|prefer)\s*=\s*["']([^"']+)["']/
      );
      if (rich) versions[rich[1]] = rich[2];
    }
    return versions;
  }

  function extractGradleVars(text) {
    const vars = {};
    const patterns = [
      /(?:val|var|def|ext\.)\s*([\w_]+)\s*=\s*["']([^"']+)["']/g,
      /^\s*([\w_.-]+)\s*=\s*["']?([^"'\s#]+)["']?\s*$/gm,
    ];
    for (const re of patterns) {
      for (const m of text.matchAll(re)) {
        if (STRICT_SEMVER_RE.test(m[2])) vars[m[1]] = m[2];
      }
    }
    return vars;
  }

  /**
   * Resolve a version token ONLY to a strict concrete semver string.
   * Ranges (`[2.2,2.3[`, `2.+`), `latest.release`, and unknown variables return `null`.
   */
  function resolveConcreteVersion(raw, vars) {
    if (!raw) return null;
    const trimmed = raw.trim();
    if (STRICT_SEMVER_RE.test(trimmed)) return trimmed;
    const varMatch = trimmed.match(/^\$\{?([\w_.-]+)\}?$/);
    if (varMatch && vars[varMatch[1]] && STRICT_SEMVER_RE.test(vars[varMatch[1]])) {
      return vars[varMatch[1]];
    }
    return null;
  }

  const TARGET_GROUP_RE =
    /^(?:com\.google\.ar\.sceneform(?:\.[\w.-]+)?|com\.gorisse\.thomas\.sceneform|io\.github\.sceneview|com\.google\.android\.filament|com\.google\.ar|com\.android\.tools\.build)$/;

  /**
   * Analyze pasted build.gradle, build.gradle.kts, or gradle/libs.versions.toml.
   *
   * Honesty rule: Gradle text NEVER returns a full-app "ready" verdict.
   *  - "fail": at least one concrete known-4 KB dependency (or unmitigated AGP < 8.5.1) was found.
   *  - "verify-apk": no known-old version was spotted in the snippet — still check the built APK/AAB.
   *  - "none-detected": no recognized 3D/AR or AGP entries found.
   */
  function analyzeGradleText(text) {
    const source = String(text || "");
    const stripped = stripComments(source);
    const tomlVersions = extractTomlVersions(stripped);
    const vars = Object.assign({}, extractGradleVars(stripped));
    for (const [k, v] of Object.entries(tomlVersions)) {
      if (STRICT_SEMVER_RE.test(v)) vars[k] = v;
    }

    const legacyPackaging = /\buseLegacyPackaging\s*(?:=|\s)\s*true\b/i.test(stripped);
    const bundleUncompressedDisabled =
      /\bandroid\.bundle\.enableUncompressedNativeLibs\s*=\s*false\b/i.test(stripped);

    const byModule = new Map();
    const recordFinding = (item) => {
      const modKey = `${item.group}:${item.artifact}`;
      const existing = byModule.get(modKey);
      if (!existing) {
        byModule.set(modKey, [item]);
        return;
      }
      if (existing.some((e) => (e.version || e.rawVersion || "") === (item.version || item.rawVersion || ""))) {
        return;
      }
      if (item.version) {
        const filtered = existing.filter((e) => Boolean(e.version));
        filtered.push(item);
        byModule.set(modKey, filtered);
      } else if (existing.every((e) => !e.version)) {
        existing.push(item);
      }
    };

    const opts = { legacyPackaging, bundleUncompressedDisabled };
    let agpVersion = null;
    let agpRaw = null;

    for (const line of stripped.split("\n")) {
      if (/\b(?:module|group)\s*=/.test(line)) {
        let group = null;
        let artifact = null;
        const modM = line.match(/\bmodule\s*=\s*["']([^:"']+):([^"']+)["']/);
        if (modM) {
          group = modM[1];
          artifact = modM[2];
        } else {
          const gM = line.match(/\bgroup\s*=\s*["']([^"']+)["']/);
          const nM = line.match(/\bname\s*=\s*["']([^"']+)["']/);
          if (gM && nM) {
            group = gM[1];
            artifact = nM[1];
          }
        }
        if (group && artifact && TARGET_GROUP_RE.test(group)) {
          let rawVer = null;
          const refM = line.match(/\bversion\.ref\s*=\s*["']([^"']+)["']/);
          const valM = line.match(/\bversion\s*=\s*["']([^"']+)["']/);
          const richM = line.match(
            /\bversion\s*=\s*\{[^}]*\b(?:strictly|require|prefer)\s*=\s*["']([^"']+)["']/
          );
          if (refM) {
            rawVer = tomlVersions[refM[1]] || `ref:${refM[1]}`;
          } else if (valM) {
            rawVer = valM[1];
          } else if (richM) {
            rawVer = richM[1];
          }
          const version = resolveConcreteVersion(rawVer, vars);
          recordFinding(classifyDependency(group, artifact, version, rawVer, opts));
        }
        continue;
      }

    // Order-independent TOML plugin inline table: { id = "...", version.ref = "..." } OR { version.ref = "...", id = "..." }
      if (/\bid\s*=\s*["']com\.android\.(?:application|library)["']/.test(line)) {
        const refM = line.match(/\bversion\.ref\s*=\s*["']([^"']+)["']/);
        const valM = line.match(/\bversion\s*=\s*["']([^"']+)["']/);
        const richM = line.match(
          /\bversion\s*=\s*\{[^}]*\b(?:strictly|require|prefer)\s*=\s*["']([^"']+)["']/
        );
        if (refM) {
          agpRaw = tomlVersions[refM[1]] || `ref:${refM[1]}`;
        } else if (valM) {
          agpRaw = valM[1];
        } else if (richM) {
          agpRaw = richM[1];
        }
        agpVersion = resolveConcreteVersion(agpRaw, vars);
        continue;
      }
      const tomlPluginShort = line.match(
        /^\s*[\w.-]+\s*=\s*["']com\.android\.(?:application|library):([^"'\s]+)["']/
      );
      if (tomlPluginShort) {
        agpRaw = tomlPluginShort[1];
        agpVersion = resolveConcreteVersion(agpRaw, vars);
        continue;
      }

      const coordRe =
        /["'](com\.google\.ar\.sceneform(?:\.[\w.-]+)?|com\.gorisse\.thomas\.sceneform|io\.github\.sceneview|com\.google\.android\.filament|com\.google\.ar|com\.android\.tools\.build):([\w.-]+)(?::([^"'\s]+))?["']/g;
      for (const m of line.matchAll(coordRe)) {
        const [, group, artifact, rawVer] = m;
        const version = resolveConcreteVersion(rawVer, vars);
        recordFinding(classifyDependency(group, artifact, version, rawVer || null, opts));
      }
    }

    if (!agpRaw) {
      const pluginDsl = stripped.match(
        /id\s*\(?\s*["']com\.android\.(?:application|library)["']\s*\)?\s*(?:version\s*\(?|apply\s+false\s+)?["']([^"'\s]+)["']/
      );
      if (pluginDsl) {
        agpRaw = pluginDsl[1];
        agpVersion = resolveConcreteVersion(agpRaw, vars);
      }
    }

    const findings = [];
    for (const list of byModule.values()) {
      for (const item of list) findings.push(item);
    }

    const hasNativeDep = findings.some((f) => f.group !== "com.android.tools.build");
    const agpOpts = Object.assign({}, opts, { hasNativeDep });

    const agpDepIdx = findings.findIndex(
      (f) => f.group === "com.android.tools.build" && f.artifact === "gradle"
    );
    if (agpDepIdx >= 0) {
      const existingAgp = findings[agpDepIdx];
      agpVersion = existingAgp.version;
      findings[agpDepIdx] = classifyDependency(
        "com.android.tools.build",
        "gradle",
        existingAgp.version,
        existingAgp.rawVersion,
        agpOpts
      );
    } else if (agpRaw) {
      findings.push(classifyDependency("com.android.tools.build", "gradle", agpVersion, agpRaw, agpOpts));
    }

    const compileSdkMatch = stripped.match(/compileSdk(?:Version)?\s*(?:=|\s)\s*(\d+)/);
    const compileSdk = compileSdkMatch ? parseInt(compileSdkMatch[1], 10) : null;

    const failures = findings.filter((f) => f.status === "fail");
    const warnings = findings.filter((f) => f.status === "warning");

    let verdict = "none-detected";
    if (findings.length === 0) {
      verdict = "none-detected";
    } else if (failures.length > 0) {
      verdict = "fail";
    } else {
      // Never declare an app "ready" from Gradle text alone.
      verdict = "verify-apk";
    }

    const recommendations = buildGradleRecommendations({
      findings,
      failures,
      warnings,
      agpVersion,
      compileSdk,
      legacyPackaging,
      bundleUncompressedDisabled,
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

  function classifyDependency(group, artifact, version, rawVersion, opts) {
    const legacyPackaging = Boolean(opts && opts.legacyPackaging);
    const bundleUncompressedDisabled = Boolean(opts && opts.bundleUncompressedDisabled);
    const concrete = version && parseSemver(version) ? version : null;
    const base = {
      group,
      artifact,
      coordinate: concrete
        ? `${group}:${artifact}:${concrete}`
        : rawVersion
          ? `${group}:${artifact}:${rawVersion}`
          : `${group}:${artifact}`,
      version: concrete,
      rawVersion,
      status: "warning",
      category: "other",
      reason: "",
    };

    if (group.startsWith("com.google.ar.sceneform")) {
      return Object.assign(base, {
        status: "fail",
        category: "google-sceneform",
        reason:
          "Archived Google Sceneform ships 4 KB-aligned native binaries (Filament/ARCore/libconverter_jni.so). Blocked on Google Play from Feb 1, 2027. Free 16 KB upgrade: use maintained Sceneform 1.24.1 (packages keep their names; convert .sfb to .glb, minSdk 24, AGP 8.5.1+) or move to SceneView 4.x.",
      });
    }

    if (group === "com.gorisse.thomas.sceneform") {
      if (!concrete) {
        return Object.assign(base, {
          status: "warning",
          category: "sceneform-maintained-unresolved",
          reason:
            "Version is a range, variable, or not resolved statically — drop your built APK/AAB above to verify. Sceneform Maintained 1.24.0+ (1.24.1 recommended) is 16 KB aligned; 1.23.0 and older are 4 KB.",
        });
      }
      const cmp = compareSemver(concrete, "1.24.0");
      if (cmp !== null && cmp >= 0) {
        return Object.assign(base, {
          status: "ok-dep",
          category: "sceneform-maintained",
          reason:
            "Sceneform Maintained 1.24.0+ (1.24.1 latest) ships 16 KB-aligned Filament and ARCore libraries. Still verify your built APK/AAB for AGP packaging and all other SDKs.",
        });
      }
      const cmp123 = compareSemver(concrete, "1.23.0");
      return Object.assign(base, {
        status: "fail",
        category: cmp123 !== null && cmp123 >= 0 ? "sceneform-maintained-123" : "sceneform-maintained-old",
        reason:
          cmp123 !== null && cmp123 >= 0
            ? "Sceneform 1.23.x ships 4 KB Filament/ARCore binaries. Free 16 KB upgrade: change the version to 1.24.1 (JDK 17, compileSdk 34+, Kotlin 1.9+, AGP 8.5.1+ for uncompressed packaging)."
            : "Older Sceneform Maintained (< 1.23.0) ships 4 KB binaries. Free 16 KB upgrade to 1.24.1 (note LightProbe, Sun, and Node.getParent() changes; AGP 8.5.1+), or move to SceneView 4.x.",
      });
    }

    if (group === "io.github.sceneview") {
      if (!concrete) {
        return Object.assign(base, {
          status: "warning",
          category: "sceneview-unresolved",
          reason:
            "Version is a range, variable, or not resolved statically — drop your built APK/AAB above to verify. SceneView 2.3.0+ and 4.x are 16 KB aligned; 2.2.1 and older (including 0.x/1.x) are 4 KB.",
        });
      }
      // 2.0.1 is the first release whose API 2.3.4 still has; 2.0.0 was closer to 1.x.
      const cmp201 = compareSemver(concrete, "2.0.1");
      const cmp23 = compareSemver(concrete, "2.3.0");
      if (cmp201 !== null && cmp201 < 0) {
        return Object.assign(base, {
          status: "fail",
          category: "sceneview-legacy",
          reason:
            "SceneView 2.0.0 and older bundles 4 KB-aligned Filament/ARCore libraries. Blocked on Play from Feb 1, 2027. The API changed since: upgrade to SceneView 4.x.",
        });
      }
      if (cmp23 !== null && cmp23 < 0) {
        return Object.assign(base, {
          status: "fail",
          category: "sceneview-20-22",
          reason:
            "SceneView 2.0.1–2.2.1 bundles a 4 KB-aligned Filament library. Blocked on Play from Feb 1, 2027. Free 16 KB upgrade: change the version to 2.3.4, which keeps the 2.x API.",
        });
      }
      const cmp4 = compareSemver(concrete, "4.0.0");
      if (cmp4 !== null && cmp4 < 0) {
        return Object.assign(base, {
          status: "ok-dep",
          category: "sceneview-23-or-3",
          reason:
            "SceneView 2.3/3.x native libraries are 16 KB aligned (current maintained release is SceneView 4.x). Still verify your built APK/AAB.",
        });
      }
      return Object.assign(base, {
        status: "ok-dep",
        category: "sceneview-4x",
        reason:
          "SceneView 4.x bundles 16 KB-aligned Filament and ARCore libraries. Still verify your built APK/AAB for AGP packaging and all other SDKs.",
      });
    }

    if (group === "com.google.android.filament") {
      if (!concrete) {
        return Object.assign(base, {
          status: "warning",
          category: "filament-unresolved",
          reason:
            "Filament version could not be resolved to a concrete version. Drop your built APK/AAB above to verify (Filament 1.53.0+ is 16 KB aligned).",
        });
      }
      const cmp = compareSemver(concrete, "1.53.0");
      return Object.assign(base, {
        status: cmp !== null && cmp >= 0 ? "ok-dep" : "fail",
        category: "filament",
        reason:
          cmp !== null && cmp >= 0
            ? "Filament 1.53.0+ native libraries are 16 KB aligned. Still verify your built APK/AAB."
            : "Filament < 1.53.0 native libraries are 4 KB aligned. Upgrade to Filament 1.53.0+ (or SceneView 4.x).",
      });
    }

    if (group === "com.google.ar" && artifact === "core") {
      if (!concrete) {
        return Object.assign(base, {
          status: "warning",
          category: "arcore-unresolved",
          reason:
            "ARCore version could not be resolved to a concrete version. Drop your built APK/AAB above to verify (ARCore 1.44.0+ is 16 KB aligned).",
        });
      }
      const cmp = compareSemver(concrete, "1.44.0");
      return Object.assign(base, {
        status: cmp !== null && cmp >= 0 ? "ok-dep" : "fail",
        category: "arcore",
        reason:
          cmp !== null && cmp >= 0
            ? "ARCore 1.44.0+ native libraries are 16 KB aligned. Still verify your built APK/AAB."
            : "ARCore < 1.44.0 native libraries are 4 KB aligned. Upgrade to ARCore 1.44.0+.",
      });
    }

    if (group === "com.android.tools.build" && artifact === "gradle") {
      if (!concrete) {
        return Object.assign(base, {
          status: "warning",
          category: "agp-unresolved",
          reason:
            "AGP version could not be resolved to a concrete version. Drop your built APK/AAB above to verify packaging alignment (AGP 8.5.1+ recommended).",
        });
      }
      const cmp851 = compareSemver(concrete, "8.5.1");
      if (cmp851 !== null && cmp851 >= 0) {
        return Object.assign(base, {
          status: "ok-dep",
          category: "agp",
          reason:
            "AGP 8.5.1+ automatically 16 KB-aligns uncompressed native libraries in APKs and AABs (PAGE_ALIGNMENT_16K). Still verify your built APK/AAB.",
        });
      }
      if (legacyPackaging) {
        const cmp81 = compareSemver(concrete, "8.1.0");
        if (cmp81 !== null && cmp81 < 0 && !bundleUncompressedDisabled) {
          return Object.assign(base, {
            status: "warning",
            category: "agp-legacy-packaging",
            reason:
              "useLegacyPackaging = true compresses .so files in APKs, but on AGP 8.0 or lower you must also set android.bundle.enableUncompressedNativeLibs = false in gradle.properties for App Bundles. Verify the built release APK/AAB above.",
          });
        }
        return Object.assign(base, {
          status: "warning",
          category: "agp-legacy-packaging",
          reason:
            "useLegacyPackaging = true appears in this snippet (compressed .so files avoid APK ZIP offset alignment, at the cost of larger install size). Verify it applies to your release application module by dropping the built APK/AAB above.",
        });
      }
      // Without a known native dependency in the snippet, we cannot know if this is a pure Kotlin/Java app.
      if (!(opts && opts.hasNativeDep)) {
        return Object.assign(base, {
          status: "warning",
          category: "agp-needs-binary",
          reason:
            "AGP < 8.5.1 leaves uncompressed .so files aligned on 4 KB boundaries (and sets PAGE_ALIGNMENT_4K in AABs). Pure Java/Kotlin apps without native libraries are unaffected — drop your built APK or AAB above to check whether your app bundles native code.",
        });
      }
      return Object.assign(base, {
        status: "fail",
        category: "agp",
        reason:
          "AGP < 8.5.1 leaves uncompressed .so files aligned on 4 KB boundaries inside APKs and sets PAGE_ALIGNMENT_4K in AAB BundleConfig.pb, failing Play 16 KB checks unless useLegacyPackaging = true is enabled on the app module.",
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
      out.headline = "No recognized Sceneform, SceneView, Filament, ARCore, or AGP dependencies found in this snippet.";
      out.bullets.push(
        "Drop your built release .apk or .aab in Option 1 above to inspect every bundled 64-bit .so binary, RELRO alignment, and APK/AAB packaging directly."
      );
      return out;
    }

    const cats = new Set(ctx.findings.map((f) => f.category));
    const agpFail = ctx.findings.some((f) => f.category === "agp" && f.status === "fail");

    if (ctx.verdict === "verify-apk") {
      out.headline =
        ctx.warnings.length > 0
          ? "Check your built APK or AAB: one or more versions could not be resolved statically."
          : "No known 4 KB 3D/AR versions found in this snippet — drop your built APK or AAB for a real verdict.";
      out.bullets.push(
        "Build files alone cannot prove 16 KB compliance: version ranges, variables, multi-module packaging settings, and other native SDKs can only be verified on the compiled release .apk or .aab (Option 1 above)."
      );
      if (!ctx.agpVersion) {
        out.bullets.push(
          "AGP version was not resolved from this snippet: confirm your build uses AGP 8.5.1+ (or verify the release APK/AAB directly)."
        );
      }
      if (ctx.compileSdk && ctx.compileSdk < 35) {
        out.bullets.push(
          `compileSdk is ${ctx.compileSdk}. Google Play's February 1, 2027 enforcement applies to apps targeting Android 15 (API 35) and higher.`
        );
      }
      return out;
    }

    if (cats.has("google-sceneform")) {
      out.path = "sceneform-1.24-free";
      out.showPaidMigration = true;
      out.headline = "Google Sceneform (1.15–1.17.1) fails 16 KB — free upgrade available via Sceneform 1.24.1, or move to SceneView 4.x.";
      out.snippet = 'implementation("com.gorisse.thomas.sceneform:sceneform:1.24.1")';
      out.bullets.push(
        "Free 16 KB upgrade: replace com.google.ar.sceneform:* with com.gorisse.thomas.sceneform:sceneform:1.24.1 and follow the upgrade list (https://github.com/sceneview/sceneform-android#upgrade-from-googles-sceneform-comgooglearsceneform-115-to-1171). The packages keep their names; convert .sfb models to .glb with tools/sfb2glb.py, set minSdk 24, use AGP 8.5.1+, and check your other native libraries."
      );
      out.bullets.push(
        "Ready for Jetpack Compose, modern Filament PBR, and active AR features? Move to SceneView 4.x (Apache 2.0, free guide at sceneview.dev/docs/sceneform-replacement/, or fixed-price $500 Migration diagnostic + optional $1,900 Migration PR)."
      );
    } else if (cats.has("sceneform-maintained-123")) {
      out.path = "sceneform-1.24-free";
      out.showPaidMigration = true;
      out.headline = "Sceneform 1.23.x has a free 16 KB upgrade: change the version to 1.24.1.";
      out.snippet = 'implementation("com.gorisse.thomas.sceneform:sceneform:1.24.1")';
      out.bullets.push(
        "Upgrade checklist: change the version to 1.24.1, set compileSdk 34+, build with JDK 17 (Java/Kotlin target 17), Kotlin 1.9+, and AGP 8.5.1+ (or compressed native libs), then check your other native libraries."
      );
      out.bullets.push(
        "Sceneform 1.24.1 is maintenance-only (View-based, no new features). If you also want to move to Jetpack Compose / SceneView 4.x, our migration guide is free and fixed-price migration packs start at $500."
      );
    } else if (cats.has("sceneform-maintained-old")) {
      out.path = "sceneform-1.24-free";
      out.showPaidMigration = true;
      out.headline = "Older Sceneform Maintained (< 1.23.0) fails 16 KB — free upgrade to 1.24.1 (minor API updates) or move to SceneView 4.x.";
      out.snippet = 'implementation("com.gorisse.thomas.sceneform:sceneform:1.24.1")';
      out.bullets.push(
        "Upgrading from 1.18–1.22 to 1.24.1 is free (note LightProbe, Sun, ArSceneView lighting, and Node.getParent() changes), requires AGP 8.5.1+, and keeps your View-based architecture."
      );
      out.bullets.push(
        "Or move straight to SceneView 4.x for Jetpack Compose and active features (free guide, or fixed-price $500 diagnostic + $1,900 Migration PR)."
      );
    } else if (cats.has("sceneview-legacy")) {
      out.path = "migrate-sceneview-4x";
      out.showPaidMigration = true;
      out.headline = "SceneView 2.0.0 and older ships 4 KB native libraries and fails 16 KB.";
      out.bullets.push(
        "The API changed in 2.0.1, so move straight to SceneView 4.x (Jetpack Compose). Free quickstart: sceneview.dev/docs/quickstart/."
      );
      out.bullets.push(
        "Need it done quickly with verified ARCore device captures? Start with the $500 Migration diagnostic, then the $1,900 Migration PR."
      );
    } else if (cats.has("sceneview-20-22")) {
      out.path = "sceneview-2.3.4-free";
      out.showPaidMigration = true;
      out.headline = "SceneView 2.0.1–2.2.1 has a free 16 KB upgrade: change the version to 2.3.4.";
      const artifact = ctx.findings.some((f) => f.category === "sceneview-20-22" && f.artifact === "arsceneview")
        ? "arsceneview"
        : "sceneview";
      out.snippet = `implementation("io.github.sceneview:${artifact}:2.3.4")`;
      out.bullets.push(
        "2.3.4 keeps the 2.x API: the official 2.1 and 2.2 samples build on it without a source change. Set the Java and Kotlin targets to 21 and use Kotlin 2.1 or newer; AR also needs compileSdk 36 and AGP 8.9.1 or newer. Recompile your own .filamat materials. Steps: sceneview.dev/docs/upgrading-from-2-3/#from-20-21-or-22."
      );
      out.bullets.push(
        "If your app shows an ImageNode, test closing that screen before you release: 2.3.x can crash there (issues #630 and #646), and the fix is in 4.x."
      );
      out.bullets.push(
        "New features ship only in SceneView 4.x, which changes the Compose API (Scene/ARScene/rememberNodes -> SceneView/ARSceneView). The guide is free; a fixed-price migration starts with a $500 diagnostic, and 2.3 LTS is $1,800 for 90 days if you must stay on 2.x."
      );
    } else if (agpFail && ctx.failures.length === 1) {
      out.path = "upgrade-agp";
      out.headline = "Upgrade Android Gradle Plugin to 8.5.1+ for 16 KB uncompressed .so packaging (or enable useLegacyPackaging).";
      out.bullets.push(
        "AGP < 8.5.1 aligns uncompressed .so entries on 4 KB zip offsets in APKs and writes PAGE_ALIGNMENT_4K in AAB BundleConfig.pb, causing Play 16 KB rejections even when all native libraries are updated."
      );
    } else {
      out.path = "upgrade-native-deps";
      out.headline = "One or more detected 3D/AR dependencies ship 4 KB-aligned native binaries.";
      out.bullets.push(
        "Upgrade Filament to 1.53.0+, ARCore to 1.44.0+, and AGP to 8.5.1+, then drop your built APK or AAB in Option 1 above to verify every 64-bit .so."
      );
    }

    if (agpFail && out.path !== "upgrade-agp") {
      out.bullets.push(
        `Your AGP version (${ctx.agpVersion}) is below 8.5.1: upgrade AGP to 8.5.1+ (or set useLegacyPackaging = true) so APKs and AABs are 16 KB zip-aligned.`
      );
    }

    return out;
  }

  // ─── Markdown Report Export ────────────────────────────────────────────────

  function formatMarkdownReport(result) {
    const lines = [];
    if (result.mode === "archive") {
      lines.push(`# Android 16 KB Page-Size Check: ${result.fileName}`);
      lines.push("");
      lines.push(
        `- **Verdict:** ${result.verdict.toUpperCase()} (Google Play deadline: February 1, 2027 for apps targeting Android 15+ — https://developer.android.com/guide/practices/page-sizes)`
      );
      lines.push(`- **Archive:** ${result.archiveKind.toUpperCase()} (${(result.fileSize / (1024 * 1024)).toFixed(2)} MB)`);
      lines.push(
        `- **64-bit native libraries:** ${result.summary.passed64Count}/${result.summary.libs64Count} passed (${result.summary.elfFailCount} ELF 4 KB fail, ${result.summary.relroFailCount} RELRO fail, ${result.summary.zipAlignFailCount} ZIP align fail, ${result.summary.parseErrorCount} unreadable)`
      );
      if (result.archiveKind === "aab" && result.bundleConfig) {
        lines.push(
          `- **AAB BundleConfig.pb:** ${
            result.bundleConfig.ok
              ? `${result.bundleConfig.effectiveAlignment} (uncompressNativeLibraries=${result.bundleConfig.effectiveUncompress}${result.bundleConfig.bundletoolVersion ? `, bundletool ${result.bundleConfig.bundletoolVersion}` : ""})`
              : `unreadable (${result.bundleConfig.error})`
          }`
        );
      }
      if (result.summary.sfbCount > 0) {
        lines.push(`- **Legacy .sfb assets:** ${result.summary.sfbCount}`);
      }
      lines.push("");
      lines.push(`**Summary:** ${result.recommendations.headline}`);
      lines.push("");

      const failing = result.libraries.filter(
        (l) =>
          l.elfFailed ||
          l.relroFailed ||
          l.zipFailed ||
          l.status === "parse-error"
      );
      const rows = failing.length > 0 ? failing : result.libraries.filter((l) => l.is64Bit).slice(0, 20);
      if (rows.length > 0) {
        lines.push("| Library | ABI | ELF PT_LOAD | RELRO | Packaging align | Attribution | Status |");
        lines.push("|---|---|---|---|---|---|---|");
        for (const l of rows) {
          const elfStr = l.minLoadAlign ? `${l.minLoadAlign / 1024} KB (0x${l.minLoadAlign.toString(16)})` : "n/a";
          const relroStr = l.relroAligned16k === null ? "n/a" : l.relroAligned16k ? "OK" : `FAIL (end=0x${l.relroEnd.toString(16)})`;
          const zipStr = l.zipCheckApplies
            ? l.zipAligned16k
              ? "16 KB OK"
              : `FAIL (offset % 16384 = ${l.zipOffset % 16384})`
            : l.compressed
              ? "compressed"
              : result.archiveKind === "aab"
                ? result.bundleConfig && result.bundleConfig.ok
                  ? result.bundleConfig.effectiveAlignment
                  : "unknown"
                : "AAR";
          const attr = l.fingerprint ? l.fingerprint.label : "Third-party / app native";
          lines.push(`| \`${l.filename}\` | \`${l.abi}\` | ${elfStr} | ${relroStr} | ${zipStr} | ${attr} | ${l.status} |`);
        }
        lines.push("");
      }
    } else {
      lines.push("# Android 16 KB Page-Size Dependency Check");
      lines.push("");
      lines.push(
        `- **Verdict:** ${result.verdict.toUpperCase()} (Google Play deadline: February 1, 2027 — https://developer.android.com/guide/practices/page-sizes)`
      );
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
    parseBundleConfig,
    analyzeArchive,
    analyzeGradleText,
    formatMarkdownReport,
  };
});

// Generic in-place GLB optimization pass: encodes raster textures as mipmapped ETC1S KTX2,
// removes unused data, optionally simplifies geometry, and applies meshopt compression.
// Requirements: basisu v2.x on PATH; @gltf-transform/*, meshoptimizer, and sharp available
// through NODE_PATH or tools/home-scene/package.json.
// Usage: node tools/home-scene/encode-ktx2.mjs [--max-edge=2048] [--simplify=<ratio>]
//        [--dry-run] [--out=<dir>] <file.glb|dir> [...]
// Measured on the v3 hero before #5381: −64 % bytes, −67 % VRAM.

import { execFileSync, spawnSync } from 'node:child_process';
import { createRequire } from 'node:module';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const USAGE = `Usage: node tools/home-scene/encode-ktx2.mjs [options] <file.glb|dir> [...]

Options:
  --max-edge=<pixels>  Maximum texture edge (default: 2048)
  --simplify=<ratio>   Opt in to geometry simplification (0 < ratio <= 1)
  --out=<dir>          Write optimized copies instead of replacing inputs
  --dry-run            Process and report sizes without writing files
  --help               Show this help`;

function usage(exitCode) {
  console.error(USAGE);
  process.exit(exitCode);
}

function parseArgs(argv) {
  const options = { maxEdge: 2048, simplifyRatio: null, outDir: null, dryRun: false };
  const inputs = [];

  for (const arg of argv) {
    if (arg === '--help') usage(0);
    if (arg === '--dry-run') {
      options.dryRun = true;
    } else if (arg.startsWith('--max-edge=')) {
      const value = Number(arg.slice('--max-edge='.length));
      if (!Number.isInteger(value) || value < 1) throw new Error('--max-edge must be a positive integer');
      options.maxEdge = value;
    } else if (arg.startsWith('--simplify=')) {
      const value = Number(arg.slice('--simplify='.length));
      if (!Number.isFinite(value) || value <= 0 || value > 1) {
        throw new Error('--simplify must be a ratio greater than 0 and at most 1');
      }
      options.simplifyRatio = value;
    } else if (arg.startsWith('--out=')) {
      const value = arg.slice('--out='.length);
      if (!value) throw new Error('--out requires a directory');
      options.outDir = path.resolve(value);
    } else if (arg.startsWith('-')) {
      throw new Error(`unknown option: ${arg}`);
    } else {
      inputs.push(arg);
    }
  }

  if (inputs.length === 0) usage(2);
  return { options, inputs };
}

function collectGlbs(inputArgs, outDir) {
  const found = new Map();

  function addFile(file, relativeOutput) {
    const source = path.resolve(file);
    if (found.has(source)) return;
    if (path.extname(source).toLowerCase() !== '.glb') {
      throw new Error(`input file is not a GLB: ${file}`);
    }
    const output = outDir ? path.join(outDir, relativeOutput) : source;
    if (outDir && output === source) {
      throw new Error(`--out resolves to the input location for ${source}`);
    }
    for (const item of found.values()) {
      if (item.output === output) throw new Error(`multiple inputs map to ${output}`);
    }
    found.set(source, { source, output });
  }

  function walk(directory, root) {
    for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
      const fullPath = path.join(directory, entry.name);
      if (entry.isDirectory()) walk(fullPath, root);
      else if (entry.isFile() && path.extname(entry.name).toLowerCase() === '.glb') {
        addFile(fullPath, path.relative(root, fullPath));
      }
    }
  }

  for (const input of inputArgs) {
    const resolved = path.resolve(input);
    let stat;
    try {
      stat = fs.statSync(resolved);
    } catch (error) {
      if (error.code === 'ENOENT') throw new Error(`input does not exist: ${input}`);
      throw error;
    }
    if (stat.isDirectory()) walk(resolved, resolved);
    else if (stat.isFile()) addFile(resolved, path.basename(resolved));
    else throw new Error(`input is neither a file nor a directory: ${input}`);
  }

  const glbs = [...found.values()].sort((a, b) => a.source.localeCompare(b.source));
  if (glbs.length === 0) throw new Error('no GLB files found in the supplied inputs');
  return glbs;
}

function requireBasisu() {
  const result = spawnSync('basisu', ['-version'], { stdio: 'ignore' });
  if (result.error?.code === 'ENOENT') {
    throw new Error('basisu was not found on PATH; install basisu v2.x before running this tool');
  }
  if (result.error) throw new Error(`could not execute basisu: ${result.error.message}`);
}

function classifyTextures(doc) {
  const roles = new Map();
  for (const material of doc.getRoot().listMaterials()) {
    const add = (texture, role) => {
      if (!texture) return;
      if (!roles.has(texture)) roles.set(texture, new Set());
      roles.get(texture).add(role);
    };
    add(material.getBaseColorTexture(), 'baseColor');
    add(material.getEmissiveTexture(), 'emissive');
    add(material.getNormalTexture(), 'normal');
    add(material.getMetallicRoughnessTexture(), 'metallicRoughness');
    add(material.getOcclusionTexture(), 'occlusion');
  }
  return roles;
}

function countTriangles(doc) {
  let triangles = 0;
  for (const mesh of doc.getRoot().listMeshes()) {
    for (const primitive of mesh.listPrimitives()) {
      const count = primitive.getIndices()?.getCount() ?? primitive.getAttribute('POSITION')?.getCount() ?? 0;
      triangles += count / 3;
    }
  }
  return Math.round(triangles);
}

function formatBytes(bytes) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KiB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MiB`;
}

function targetDimensions(width, height, maxEdge) {
  const scale = Math.min(1, maxEdge / Math.max(width, height));
  return [Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale))];
}

async function main() {
  let parsed;
  try {
    parsed = parseArgs(process.argv.slice(2));
  } catch (error) {
    console.error(`encode-ktx2: ${error.message}`);
    usage(2);
  }

  const { options, inputs } = parsed;
  const glbs = collectGlbs(inputs, options.outDir);
  requireBasisu();

  // createRequire keeps dependencies discoverable from either this package or NODE_PATH.
  const require = createRequire(import.meta.url);
  let dependencies;
  try {
    dependencies = {
      core: require('@gltf-transform/core'),
      extensions: require('@gltf-transform/extensions'),
      functions: require('@gltf-transform/functions'),
      meshoptimizer: require('meshoptimizer'),
      sharp: require('sharp'),
    };
  } catch (error) {
    throw new Error(`missing Node dependency (${error.message}); run npm install in tools/home-scene or set NODE_PATH`);
  }

  const { NodeIO } = dependencies.core;
  const { ALL_EXTENSIONS, KHRTextureBasisu } = dependencies.extensions;
  const { dedup, prune, weld, simplify, reorder, meshopt } = dependencies.functions;
  const { MeshoptEncoder, MeshoptDecoder, MeshoptSimplifier } = dependencies.meshoptimizer;
  const sharp = dependencies.sharp;

  await Promise.all([MeshoptEncoder.ready, MeshoptDecoder.ready, MeshoptSimplifier.ready]);
  const io = new NodeIO()
    .registerExtensions(ALL_EXTENSIONS)
    .registerDependencies({ 'meshopt.encoder': MeshoptEncoder, 'meshopt.decoder': MeshoptDecoder });

  let totalBefore = 0;
  let totalAfter = 0;

  for (const { source, output } of glbs) {
    const beforeSize = fs.statSync(source).size;
    totalBefore += beforeSize;
    const doc = await io.read(source);
    const beforeTriangles = countTriangles(doc);
    let removedEmissive = 0;

    for (const material of doc.getRoot().listMaterials()) {
      const factor = material.getEmissiveFactor();
      if (material.getEmissiveTexture() && factor.every((value) => value === 0)) {
        material.setEmissiveTexture(null);
        removedEmissive++;
      }
    }
    if (removedEmissive > 0) await doc.transform(prune());

    const roles = classifyTextures(doc);
    const textures = doc.getRoot().listTextures()
      .filter((texture) => texture.getImage() && texture.getMimeType() !== 'image/ktx2');

    if (textures.length > 0) {
      doc.createExtension(KHRTextureBasisu).setRequired(true);
      const temporaryDir = fs.mkdtempSync(path.join(os.tmpdir(), 'sceneview-ktx2-'));
      try {
        for (const [index, texture] of textures.entries()) {
          const image = Buffer.from(texture.getImage());
          const roleSet = roles.get(texture) ?? new Set(['baseColor']);
          const isColor = roleSet.has('baseColor') || roleSet.has('emissive');
          const isNormal = roleSet.has('normal');
          const metadata = await sharp(image).metadata();
          if (!metadata.width || !metadata.height) {
            throw new Error(`${source}: could not read dimensions for texture ${index}`);
          }
          const [width, height] = targetDimensions(metadata.width, metadata.height, options.maxEdge);
          const pngPath = path.join(temporaryDir, `texture-${index}.png`);
          const ktxPath = path.join(temporaryDir, `texture-${index}.ktx2`);
          const pipeline = sharp(image).resize(width, height, { fit: 'fill' });
          if (!metadata.hasAlpha) pipeline.removeAlpha();
          await pipeline.png({ compressionLevel: 1 }).toFile(pngPath);

          // Do not swizzle material channels: Filament's Ktx2Provider expects glTF's original
          // channel layout when transcoding ETC1S to ETC2, BC, or ASTC on the target GPU.
          const basisArgs = [
            '-ktx2', '-mipmap',
            '-q', isColor || isNormal ? '150' : '140', '-comp_level', '3',
            isColor ? '-srgb' : '-linear',
            '-output_file', ktxPath,
            pngPath,
          ];
          try {
            execFileSync('basisu', basisArgs, { stdio: 'pipe' });
          } catch (error) {
            const detail = error.stderr?.toString().trim();
            throw new Error(`${source}: basisu failed for texture ${index}${detail ? `: ${detail}` : ''}`);
          }
          texture.setImage(fs.readFileSync(ktxPath)).setMimeType('image/ktx2');
        }
      } finally {
        fs.rmSync(temporaryDir, { recursive: true, force: true });
      }
    }

    const transforms = [dedup(), prune(), weld({ tolerance: 0.0005 })];
    if (options.simplifyRatio !== null && options.simplifyRatio < 1) {
      transforms.push(simplify({
        simplifier: MeshoptSimplifier,
        ratio: options.simplifyRatio,
        error: 0.001,
        lockBorder: false,
      }));
      transforms.push(prune());
    }
    transforms.push(reorder({ encoder: MeshoptEncoder }));
    transforms.push(meshopt({ encoder: MeshoptEncoder, level: 'medium' }));
    await doc.transform(...transforms);

    const optimized = Buffer.from(await io.writeBinary(doc));
    const afterSize = optimized.length;
    totalAfter += afterSize;
    const afterTriangles = countTriangles(doc);

    if (!options.dryRun) {
      fs.mkdirSync(path.dirname(output), { recursive: true });
      fs.writeFileSync(output, optimized);
    }

    const action = options.dryRun ? 'dry-run' : output === source ? 'updated' : `wrote ${output}`;
    console.log(
      `${source}: ${formatBytes(beforeSize)} -> ${formatBytes(afterSize)}, ` +
      `${beforeTriangles} -> ${afterTriangles} triangles, ${textures.length} textures, ` +
      `${removedEmissive} dead emissive textures removed (${action})`,
    );
  }

  console.log(`Total: ${formatBytes(totalBefore)} -> ${formatBytes(totalAfter)} across ${glbs.length} GLB(s)`);
}

main().catch((error) => {
  console.error(`encode-ktx2: ${error.message}`);
  process.exitCode = 1;
});

<!-- category: Performance -->
- **Web demo: smaller animated models.** Reduce dragon, butterfly, and phoenix downloads by 2.67 MB in total by sharing identical data blocks and recompressing textures. Preserve every animation, skin, node, and mesh; retain PNG for alpha-bearing textures and add no required extensions.
<!--
Asset audit (bytes):
animated_dragon.glb: 8,377,076 -> 7,061,976 (15.70% smaller).
animated_butterfly.glb: 4,062,652 -> 2,940,120 (27.63% smaller).
phoenix_bird.glb: 1,630,364 -> 1,398,592 (14.22% smaller).
neutral_ibl.ktx: 2,095,464 -> 2,095,464 (unchanged).

Texture pipeline: sharp 0.35.6 (gltf-transform CLI 4.5.1 dependency), PNG
compressionLevel=9, palette=false; choose the smaller of adaptiveFiltering true
and false, retaining the original if smaller. Opaque textures may use JPEG
quality=98, chromaSubsampling=4:4:4 when smaller; dragon normal/occlusion and
butterfly diffuse/normal/occlusion use JPEG. All phoenix textures remain PNG.
PNG RGBA pixels, including transparent texels, compare exactly; JPEG PSNR
46.8-54.0 dB. No texture resized (all <=1024 px).
Repack accessor payloads, sharing byte-identical blocks with the same GPU target;
retain all accessor entries and exact decoded bytes. Scene, node, animation,
skin, mesh, material, texture, sampler and extension JSON stays identical.

Required extensions remain KHR_materials_pbrSpecularGlossiness for dragon and
butterfly, none for phoenix. No loader flag or page code changes.
Filament website runtime: 1.72.1, RUNTIME.json SHA-256 matches demo JS/WASM.
Reviewed v1.72.1 gltfio AssetLoader.cpp, ResourceLoader.cpp, README.md and Web
jsbindings.cpp: Draco is build-conditional; meshopt decoding and KTX2 providers
exist. The site's sceneview.js documents that native WebP decoding is absent.
KHR_mesh_quantization support was not certified for this particular web build;
none of Draco, meshopt, BasisU, WebP or quantization is introduced.
Source: https://github.com/google/filament/tree/v1.72.1/libs/gltfio

Validation: gltf-transform CLI 4.5.1 inspect succeeds for all three outputs.
All original accessor payloads compare byte-for-byte, with identical accessor
metadata apart from storage offsets/views. Dragon: 229 nodes, 220 joints,
Flying (412 channels). Butterfly: 166 nodes, 157 joints, Animation (214 channels).
Phoenix: 98 nodes, 89 joints, Take 001 (264 channels). One skin and one animation
per model; all morph target metadata/payloads preserved.
gltf-validator reports zero output errors. The repack removes the original
animation-buffer byteStride errors (412/214/264), and retains the original
non-root skinned mesh and zero-weight joint warnings. PNG pixels compare exactly;
JPEG appearance and animation playback still require a Filament visual check.
Regenerated dragon/phoenix bounds with tools/generate-hero-bounds.mjs (Three
0.187.0); geometry is unchanged, with only rounding-scale changes in measured bounds.
Regenerated web-demo credits through the repository's credit renderer.
Light checks: test-prepare-site.py: 18 tests OK; test-docs-changelog.py:
40 tests OK (one skipped). tools/test-*.cjs, excluding live GA4/Chrome:
286 pass, 2 fail because perseverance_rover.glb is absent from this checkout.
No device actions. No browser/GPU visual comparison was performed.

The neutral IBL is a prefiltered upstream Filament asset. cmgen recipes exist
for the circuit/studio environments, but no matching neutral source HDR or
exact generation recipe was found. Leave the KTX untouched.
-->

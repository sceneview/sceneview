
// The npm browser bundle includes this adapter between filament.js and the Kotlin UMD.
// Filament.init calls its module-local factory with no arguments. Supply the
// asset URL emitted by the consumer's bundler when Emscripten starts up.
const createModule = Filament;
Filament = Object.assign(
  () => createModule({ locateFile: () => require("#filament.wasm").default }),
  createModule
);

function requireFilament(name) {
  if (name !== "filament") throw new Error("Unexpected SceneView dependency: " + name);
  return {
    ...Filament,
    init(assets, onReady) {
      if (Filament.isReady && assets.length === 0) onReady?.();
      else Filament.init(assets, onReady);
    },
  };
}


// assemble-package.sh appends this adapter to the browser copy of filament.js.
// Filament.init calls its module-local factory with no arguments. Supply the
// asset URL emitted by the consumer's bundler when Emscripten starts up.
const createModule = Filament;
Filament = Object.assign(
  () => createModule({ locateFile: () => require("./filament-wasm-url.mjs").wasmUrl }),
  createModule
);

module.exports = {
  ...Filament,
  // init replaces the factory with the live module before notifying listeners.
  // Register the Kotlin bundle's binding before it can create its first viewer.
  onRuntimeReady(callback) {
    if (Filament.isReady) callback(Filament);
    else Filament.onReadyListeners.push(() => callback(Filament));
  },
  init(assets, onReady) {
    if (Filament.isReady && assets.length === 0) {
      onReady?.();
    } else {
      Filament.init(assets, onReady);
    }
  },
};

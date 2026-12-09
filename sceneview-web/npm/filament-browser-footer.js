
// assemble-package.sh appends this adapter to the browser copy of filament.js.
// Filament.init replaces its module-local factory with the live WASM module.
// Read that binding inside the ready callback, when Engine and the other
// embind classes exist. The Kotlin/JS viewer looks them up on the global.
module.exports = {
  ...Filament,
  init(assets, onReady) {
    const ready = () => {
      globalThis.Filament = Filament;
      onReady?.();
    };
    if (Filament.isReady && assets.length === 0) {
      ready();
    } else {
      Filament.init(assets, ready);
    }
  },
};

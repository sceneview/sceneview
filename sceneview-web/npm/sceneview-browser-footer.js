// The compiled Kotlin/JS bundle above looks up embind classes by this name.
// Keep it in module scope so a CDN viewer can use its own Filament engine.
var Filament;
require("./filament-browser.js").onRuntimeReady(runtime => {
  Filament = runtime;
});

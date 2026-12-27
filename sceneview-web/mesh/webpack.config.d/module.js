// Kotlin emits a UMD namespace. Export just the reader as a native module so the
// browser, Node and the app's bundler can all resolve the same relative import.
delete config.output.libraryTarget;
config.output.library = { type: "var", name: "sceneviewMesh" };
config.plugins.push(new (require("webpack").BannerPlugin)({
    raw: true,
    footer: true,
    banner: "export const convertMesh = sceneviewMesh.convertMesh;"
}));

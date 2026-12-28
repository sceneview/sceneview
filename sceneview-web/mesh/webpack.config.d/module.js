// Kotlin emits a UMD namespace. Expose the reader and its release as a native module.
delete config.output.libraryTarget;
config.output.library = { type: "var", name: "sceneviewMesh" };
config.plugins.push(new (require("webpack").BannerPlugin)({
    raw: true,
    footer: true,
    banner: `export const version = ${JSON.stringify(require("./package.json").version)};
export const convertMesh = sceneviewMesh.convertMesh;`
}));

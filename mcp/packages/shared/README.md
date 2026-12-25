# shared

What the vertical packages next to this folder have in common. Nothing here is published.

- `src/deprecated-api-check.ts`: checks that the validators of `automotive`, `gaming`,
  `healthcare` and `interior` share. `checkDeprecatedApi(code)` reports `Scene { }`,
  `ARScene { }` and the Sceneform names, and `checkMissingSceneViewImports(code)` a
  `SceneView { }` or `ARSceneView { }` without its import.
- `kotlin-templates.ts`, `emit-*.ts`: the Kotlin that the servers answer with, for CI to compile.
- `generate-sceneview-version.mjs`: writes the `sceneview-version.ts` of each package.

## Sharing a source file

Each package holds a git symlink to the file, next to its own sources:

```bash
ln -s ../../shared/src/deprecated-api-check.ts mcp/packages/gaming/src/deprecated-api-check.ts
```

The package imports `./deprecated-api-check.js`, and its `tsc` compiles the file into its own
`dist/`, so the published package needs nothing else. Node resolves the link to this folder: a
shared file must not import a file of a package.

# Published Android Kotlin signatures

The [snapshot](../../api-surface/sceneview-api.kt) is a set of Kotlin signature
excerpts for agent context. Use the package of a top-level function for its
import. Call members inside their enclosing scene scope. A constructor in a
`.node` package is a different API from a composable with the same name.

## Regeneration

Run from the repository root with Node 20+ and a checkout with release tags and
history. No package installation, network access or Android toolchain is needed.

```sh
node tools/api-surface/generate.mjs
node tools/api-surface/generate.mjs --check
node --test tools/api-surface/surface.test.mjs
```

By default the generator resolves the highest local stable `vX.Y.Z` tag. Use
`--ref v4.79.0` to inspect a particular release. Both Kotlin and the three
JVM dumps come from Git objects at the resolved commit. The generator lives
under `tools/` because it runs in the SDK release job before npm packaging.
MCP builds embed the reviewed file even in shallow checkouts.

`release-fast.yml` runs `--ref HEAD --version "$RELEASE_VERSION"` when preparing
the bump PR. The header records the last commit that changed the production
Kotlin sources or dumps. This lets a version-only bump reproduce the tagged
output before the tag exists. MCP CI checks that candidate against the merge
tree, and other changes against the latest release.

## Coverage and limits

The 40 KiB target prioritizes the two scene DSLs, scene entry points, resource
loading and gestures. The remaining space goes to core node constructors,
aliases, enums and state types. The scanner preserves parameter and default
tokens, compacts whitespace, removes comments and elides long lambda defaults.
AR excerpts separate ARCore and SceneView imports for `HitResult`.

The test consumes one public JVM descriptor per call, including an extension
receiver when present and stopping at the compiler-injected Composer. It checks
classes and constructors too. JVM dumps cannot verify Kotlin parameter names,
nullability or default expressions. The scanner fixture covers those source
forms. Type aliases and the inline reified `rememberNode<T>` overload have no
JVM entries. The aliases are included for imports and the overload is omitted.

For a new release, review any unmatched overloads. Include the call in
`generate.mjs` or explain its omission in [exclusions.txt](exclusions.txt).
The test checks the list in both directions, including duplicate arities.
Deprecated and restricted entries are accounted for directly from annotations.

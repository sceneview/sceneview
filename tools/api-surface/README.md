# Published Android Kotlin signatures

The [snapshot](../../api-surface/sceneview-api.kt) is a set of Kotlin signature
excerpts for agent context. Use the package of a top-level function for its
import. This includes extensions such as `io.github.sceneview.ar.AutoPlacementModel`.
Call scope members such as `ModelNode` inside the scene block without importing
their node classes. The header explains the `XxxNodeImpl` type aliases.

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
JVM dumps come from Git objects at the resolved commit. Its `exclusions.txt` also
applies, so changing the next release's selection preserves the last snapshot.
For tags before that file existed the generator uses the local list. The generator lives
under `tools/` because it runs in the SDK release job before npm packaging.
MCP builds embed the reviewed file even in shallow checkouts. The embed script
looks for the file named by `SCENEVIEW_API_SURFACE`, then the repository
snapshot, then `api-surface/sceneview-api.kt` or `sceneview-api.kt` inside the
standalone MCP package.

`release.yml` runs `--ref HEAD --version <X.Y.Z>` when it prepares the release
branch. The header identifies the SDK version and omits the commit SHA
because the tag lands on a later merge. MCP CI compares bytes against the
merge tree for a bump and the latest stable tag otherwise. Changes to
`*/api/*.api` trigger the workflow, which also checks coverage against `HEAD`
so new SDK calls get reviewed before release.

## Coverage and limits

The size check warns above 40 KiB and fails above 56 KiB. The MCP server answers with an index,
then by name, so only a reader of the raw file pays for all of it. The snapshot
prioritizes the scene DSLs, automatic placement, resource loading,
materials, gestures and anchor creation. The remaining space goes to core node constructors,
aliases, enums and state types. The scanner preserves parameter and default
tokens, compacts whitespace, removes comments and elides long lambda defaults.
AR excerpts separate ARCore and SceneView imports for `HitResult`.

The test consumes one public JVM descriptor per call, including an extension
receiver when present and stopping at the compiler-injected Composer. It checks
classes and constructors too. JVM dumps cannot verify Kotlin parameter names,
nullability or default expressions. The scanner fixture covers those source
forms. Type aliases and the inline reified `rememberNode<T>` overload have no
JVM entries: both are included unchecked.

For each new composable or `remember*` overload, include the call in
`generate.mjs` or explain its omission in [exclusions.txt](exclusions.txt).
Scope members are included by default. For ordinary methods and extensions,
add the qualified owner and method name to `extraCalls` in `dump.mjs` and
include the enclosing class in the generator. The test checks the exclusion
list in both directions against `HEAD`, including duplicate arities.
Deprecated and restricted entries are accounted for directly from annotations.
Even warning-level deprecations are omitted. Older tags still include
`PlacementScene` when their source predates the deprecation.

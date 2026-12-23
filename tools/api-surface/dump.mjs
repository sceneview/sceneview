// Match the same small set of non-Compose APIs in source and bytecode.
// Qualify by owner so unrelated extensions with the same name stay out.
const extraCalls = new Set([
  "io.github.sceneview.loaders.MaterialLoader.createColorInstance",
  "io.github.sceneview.loaders.EnvironmentLoader.createHDREnvironment",
  "io.github.sceneview.loaders.EnvironmentLoader.createKTX1Environment",
  "io.github.sceneview.ar.arcore.HitResultKt.createAnchorOrNull",
  "io.github.sceneview.ar.arcore.TrackableKt.createAnchorOrNull",
]);
export const isExtraCall = (owner, name) => extraCalls.has(owner + "." + name);

// The Compose compiler inserts Composer and flags after the source arguments.
// Extension receivers occupy the first JVM slot. A JVM array is one argument.
export function parseDumps(dumps) {
  const classes = new Set(),
    methods = [];
  for (const dump of dumps) {
    let owner;
    for (const line of dump.split("\n")) {
      const cls = line.match(/^public .*?\bclass ([\w$/]+)/);
      if (cls) {
        owner = cls[1].replaceAll("/", ".");
        classes.add(owner);
      }
      const method = line.match(/^\s+public .*?fun ([^ ]+) \(([^)]*)\)(\S+)/);
      if (!method || method[1].includes("$")) continue;
      const name = method[1].split("-")[0];
      const [args, flags] = method[2].split("Landroidx/compose/runtime/Composer;");
      if (
        flags === undefined &&
        !name.startsWith("remember") &&
        name !== "<init>" &&
        !isExtraCall(owner, name)
      ) continue;
      const arity = (args.match(/\[*(?:L[^;]+;|[BCDFIJSZ])/g) ?? []).length;
      methods.push({
        owner,
        name,
        arity,
        synthetic: line.includes(" synthetic "),
        // Compose adds it beside an open member that has default values.
        bridge: name !== "<init>" && /^\s+public synthetic fun /.test(line),
        returns: method[3],
      });
    }
  }
  return { classes, methods };
}

export const key = (x) => x.owner + "." + (x.jvm ?? x.name) + "/" + x.arity;

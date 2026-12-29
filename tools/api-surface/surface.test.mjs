import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { declarations } from "./kotlin.mjs";
import { key, parseDumps } from "./dump.mjs";
import { generate, kotlinReturn, output } from "./generate.mjs";
import { readOnce } from "./read-once.mjs";
import { latestTag } from "./source.mjs";

test("scanner retains Kotlin call syntax and skips bodies and hidden declarations", () => {
  const fixture = `
@file:JvmName("EntryKt")
package sample
import a.Box as Crate
/* nested /* } */ fun rememberFake() */
@Deprecated("Old", ReplaceWith("replace()"))
@Composable fun Old() {}
@androidx.annotation.RestrictTo(Scope.LIBRARY)
fun rememberRestricted() = 0
internal fun rememberHidden() {}
private class Hidden { @Composable fun Gone() {} }
@Composable
inline fun <reified T : Any> SceneScope.Render(
  @Tag("),") data: Map<String, List<T>> = mapOf<String, List<T>>(),
  title: String = "value: \${if (ok) "})" else "x"}",
  raw: String = """// )/*""",
  block: @Composable Crate<T>.() -> Unit = { show("a, b") },
): Result<T> = load { @Composable fun Local() {} }
class SceneScope @RestrictTo(Scope.LIBRARY) constructor(val engine: Engine) {
  @Composable fun Show(text: String = "ok") { println(text) }
}
data class State<T>(val value: T, val n: Int = 1)
enum class Mode { First, Second }
`;
  const visible = declarations(fixture, "Sample.kt").filter((x) => !x.hidden);
  assert.deepEqual(
    visible.map((x) => x.signature),
    [
      '@Composable inline fun <reified T :Any> SceneScope.Render(@Tag("),") data:Map<String,List<T>> =mapOf<String,List<T>>(),title:String="value: ${if (ok) "})" else "x"}",raw:String="""// )/*""",block:@Composable Crate<T>.()->Unit={ show("a, b") }):Result<T>',
      '@Composable fun Show(text:String="ok")',
      "class SceneScope",
      "data class State<T>(val value:T,val n:Int=1)",
      "enum class Mode { First, Second }",
    ]
  );
  assert.equal(key(visible[0]), "sample.EntryKt.Render/5");
  assert.equal(key(visible[1]), "sample.SceneScope.Show/1");
  assert.deepEqual(visible[0].imports, ["a.Box as Crate"]);
});

test("scanner preserves annotated entries, sealed variants, visibility and inheritance", () => {
  const items = declarations(
    `
package sample
enum class Mode {
  @Tag("a", "b") First, @pkg.Tag @Other(true) Second, Third;
}
private fun interface Hidden { fun run() }
fun interface Listener { fun run() }
sealed interface State {
  object Idle : State
  data object Ready : State
  class Failed(val cause: Throwable) : State
  private object Internal : State
}
class ModelNode(id: Int) : base.Node<String>(id), Runnable
`,
    "States.kt"
  );
  assert.deepEqual(items.filter((x) => !x.hidden).map((x) => x.signature), [
    "enum class Mode { First, Second, Third }",
    "fun interface Listener",
    "object Idle : State",
    "data object Ready : State",
    "class Failed(val cause:Throwable) : State",
    "sealed interface State",
    "class ModelNode(id:Int) : base.Node<String>",
  ]);
});

test("inferred JVM returns include primitives and arrays without aborting on unknown types", () => {
  assert.deepEqual([..."BCDFIJSZV"].map(kotlinReturn), [
    "Byte", "Char", "Double", "Float", "Int", "Long", "Short", "Boolean", "Unit",
  ]);
  assert.equal(kotlinReturn("[[I"), "Array<IntArray>");
  assert.equal(kotlinReturn("Lpkg/Outer$Inner;"), "Outer.Inner");
  assert.equal(kotlinReturn("?"), undefined);
});

test("dump reader counts array slots, extension receivers and mangled names", () => {
  const { methods } = parseDumps([
    `public final class sample/EntryKt {
    public static final fun Render-abc (Lsample/Scope;[[I[Ljava/lang/String;JLandroidx/compose/runtime/Composer;II)V
    public static final fun rememberState (F)V
}`,
  ]);
  assert.deepEqual(methods.map(key), ["sample.EntryKt.Render/4", "sample.EntryKt.rememberState/1"]);
});

const snapshot = process.env.API_SURFACE_REF || latestTag();

test("committed snapshot includes the Android quick start and common loader calls", () => {
  const text = readFileSync(output, "utf8");
  for (const signature of [
    "fun rememberAutoPlacementState():AutoPlacementState",
    "class AutoPlacementState",
    "class AutoPlacementResult",
    "enum class PlacementSurface { SURFACE, WALL }",
    "data object RealWorld : PlacementSize",
    "data class FitInto(val meters:Float) : PlacementSize",
    "fun <reified T :Node> rememberNode(crossinline creator:()->T):T",
    "fun rememberHDREnvironment(",
    "fun rememberKTXEnvironment(",
    "fun HitResult.createAnchorOrNull():Anchor?",
    "fun Trackable.createAnchorOrNull(pose:Pose):Anchor?",
  ]) {
    assert.ok(text.includes(signature), signature);
  }
  // Older releases also printed both positional bridges.
  const placement = text.match(/fun AutoPlacementScene\(.*/g) ?? [];
  const original = placement.filter((line) => line.includes("assetReady:") && !line.includes("sceneContent:"));
  assert.ok(placement.some((line) => line.includes("sceneContent:")));
  if (original.length) {
    assert.equal(original.length, 2);
    assert.equal(original.filter((line) => line.includes("onCameraPermissionStateChanged:")).length, 1);
  }
  assert.equal(text.match(/fun ARSceneScope\.AutoPlacementModel\(/g)?.length, 2);
  assert.equal(text.match(/fun ARSceneScope\.AutoPlacementNode\(/g)?.length, 2);
  assert.equal(text.match(/fun createColorInstance\(/g)?.length, 3);
  assert.equal(text.match(/fun createHDREnvironment\(/g)?.length, 4);
  assert.equal(text.match(/fun createKTX1Environment\(/g)?.length, 4);
  assert.match(text, /class ModelNode\(.*\) : Node/);
  assert.doesNotMatch(text, /^import io\.github\.sceneview\.(ar\.)?node\.\w*Node( as .*Impl)?$/m);
});

test("deep adds properties, nested classes and companions", () => {
  const fixture = `
package sample
class Recorder(private val context: Context) {
  var state: State = State.IDLE
    private set
  var onEnd: ((File?) -> Unit)? = null
  val limit = 60
  private val hidden = 1
  val <T> List<T>.last2: T get() = this[0]
  enum class State { IDLE, BUSY }
  fun stop(): File? { val local = 1; return null }
  companion object {
    const val MAX: Int = 3
    fun of(context: Context): Recorder = Recorder(context)
  }
}
`;
  const plain = declarations(fixture, "Recorder.kt", { every: true });
  assert.deepEqual(plain.map((x) => x.name).sort(), ["Recorder", "stop"]);
  const items = declarations(fixture, "Recorder.kt", { every: true, deep: true });
  const shown = items.filter((x) => !x.hidden).map((x) => (x.companion ? "companion " : "") + x.signature);
  assert.deepEqual(shown.sort(), [
    "class Recorder(private val context:Context)",
    "companion fun of(context:Context):Recorder",
    "companion val MAX:Int",
    "enum class State { IDLE, BUSY }",
    "fun stop():File?",
    "val <T> List<T>.last2:T",
    "val limit=60",
    "val state:State",
    "var onEnd:((File?)->Unit)?",
  ]);
});

// The snapshot stays pinned to the release on ordinary PRs. Verify SDK
// additions immediately, even when the new signatures aren't published yet.
test("path calls and their load events are available together in the next release", () => {
  const { text, items } = generate("HEAD");
  assert.match(text, /abstract class AssetLoadState \{[^}]*object Loading : AssetLoadState[^}]*object Available : AssetLoadState[^}]*class Failed\(val error:Throwable\) : AssetLoadState/);
  const models = items.filter((x) => x.name === "ModelNode" && x.kind === "fun");
  const path = models.find((x) => x.args[0] === "fileLocation:String");
  const instance = models.find((x) => x.args[0] === "modelInstance:ModelInstance");
  assert.deepEqual(path.args.slice(1).filter((arg) => !arg.startsWith("onState:")), instance.args.slice(1));
  for (const name of ["ModelNode", "SplatNode", "AutoPlacementScene"]) {
    const calls = text.split("\n").filter((line) => line.includes(`fun ${name}(`));
    const path = calls.find((line) => line.includes("fileLocation:String"));
    assert.match(path, /onState:.*content:.*Scope\.\(\)->Unit\)\?=null\)$/);
    assert.ok(path.includes(name === "SplatNode" ? "NodeScope." : "ModelScope."), path);
    assert.ok(calls.some((line) => !line.includes("fileLocation:")));
  }
});

for (const ref of new Set([snapshot, "HEAD"])) {
  test(`${ref} signatures match the three JVM dumps`, (t) => checkCoverage(t, ref));
}

function checkCoverage(t, ref) {
  const { text, items, source, exclusions } = generate(ref);
  if (ref === snapshot)
    assert.ok(readFileSync(output, "utf8") === text, "Run node tools/api-surface/generate.mjs");
  const bytes = Buffer.byteLength(text);
  if (bytes > 40 * 1024) t.diagnostic(`WARNING: ${ref} exceeds the 40 KiB target (${bytes} bytes)`);
  assert.ok(bytes <= 56 * 1024, `${ref} exceeds the 56 KiB limit (${bytes} bytes)`);
  const { methods, classes } = parseDumps(source.dumps);
  const remaining = methods.filter((m) => m.name !== "<init>");
  const constructors = methods.filter((m) => m.name === "<init>" && !m.synthetic);
  const total = remaining.length;
  let functions = 0,
    types = 0,
    ctors = 0,
    hidden = 0;
  // Consume each descriptor once, even when two overloads share an arity.
  for (const x of items) {
    assert.ok(!x.hidden, x.signature);
    assert.ok(text.includes(x.signature), "Not printed: " + x.signature);
    if (x.kind === "typealias") continue; // erased by Kotlin
    if (x.signature.includes("<reified T :Node> rememberNode(")) {
      functions++; // no JVM entry
      continue;
    }
    if (x.kind === "fun") {
      const i = remaining.findIndex((m) => key(m) === key(x) && !m.synthetic);
      assert.notEqual(i, -1, key(x));
      remaining.splice(i, 1);
      functions++;
      continue;
    }
    assert.ok(classes.has(x.owner), x.owner);
    if (x.kind !== "constructor") types++;
    if (x.arity !== undefined) {
      const i = constructors.findIndex((m) => m.owner === x.owner && m.arity === x.arity);
      assert.notEqual(i, -1, x.owner + " constructor/" + x.arity);
      constructors.splice(i, 1);
      ctors++;
    }
  }
  for (const x of source.items.filter((x) => x.kind === "fun" && x.hidden)) {
    const i = remaining.findIndex((m) => key(m) === key(x));
    if (i < 0) continue;
    assert.ok(["@Deprecated", "@RestrictTo"].includes(x.hidden), key(x));
    remaining.splice(i, 1);
    hidden++;
  }
  // The list tracks the SDK branch. A new exclusion may have no entry in
  // the previous release, and a removed one may still exist there.
  if (ref === "HEAD") {
    assert.match(text, /fun AutoPlacementScene\(.*sceneContent:/);
    assert.match(text, /fun SceneView\(.*onTap:\(\(hit:SceneTap\)->Unit\)\?=null,content:/);
    assert.match(text, /fun ARSceneView\(.*onTap:\(\(hit:ARTap\)->Unit\)\?=null,onPlaneTap:\(\(hit:ARHitResult,plane:Plane\)->Unit\)\?=null,content:/);
    assert.match(text, /class SceneTap \{[^}]*val node:Node\?[^}]*val worldPosition:Position\?/);
    assert.match(text, /class ARTap : SceneTap \{[^}]*val planeHit:ARHitResult\?[^}]*val plane:Plane\?[^}]*fun createAnchorOrNull\(\):Anchor\?/);
    assert.doesNotMatch(text, /\b(?:SceneTapEffect|rememberTapAction)\(/);
    // Every parameter of a positional bridge is available by name on the corresponding form.
    const placements = items.filter((x) => x.name === "AutoPlacementScene");
    assert.deepEqual(placements.map((x) => x.args[0]).sort(), ["assetReady:Boolean", "fileLocation:String"]);
    const typeOf = (arg) => arg.split("=")[0];
    for (const x of source.items.filter((x) => !x.hidden && x.name === "AutoPlacementScene")) {
      const form = placements.find((p) => p.args[0] === x.args[0]);
      assert.ok(form, x.signature);
      const named = new Set(form.args.map(typeOf));
      for (const arg of x.args) assert.ok(named.has(typeOf(arg)), arg);
    }
    const viewNode = text.match(/fun ViewNode\(.+/)?.[0];
    assert.equal(text.match(/fun ViewNode\(/g)?.length, 1);
    assert.doesNotMatch(viewNode, /windowManager/);
    assert.match(viewNode, /rotation:Rotation\?=null/);
    assert.match(viewNode, /unlit:Boolean=true/);
    assert.match(viewNode, /viewContent:@Composable \(\)->Unit\)$/);
    assert.match(text, /open class NodeScope : SceneScope/);
    assert.doesNotMatch(text, /class NodeScope : SceneScope \{[^}]*fun Hotspot\(/);
    assert.match(text, /class ModelScope : NodeScope \{[^}]*fun Hotspot\(position:Position,text:String,/);
    assert.doesNotMatch(text, /fun SceneRenderer\.ProvideHotspots\(/);
    assert.match(text, /fun ModelThumbnail\(fileLocation:String,contentDescription:String\?,modifier:Modifier=/);
    assert.match(text, /fun DebugOverlay\(modifier:Modifier=Modifier,/);
    assert.doesNotMatch(text, /fun (?:Wall)?PlacementScene\(/);
    assert.deepEqual(remaining.map(key).sort(), [...exclusions].sort(), "Review new or removed calls");
  }
  assert.equal(text.match(/\bfun /g).length, functions);
  for (const part of text.split("\n\n").slice(1)) {
    const imports = part
      .split("\n")
      .filter((line) => line.startsWith("import "))
      .map((line) => line.split(/[. ]/).pop());
    assert.equal(
      new Set(imports).size,
      imports.length,
      "Ambiguous imports in " + part.split("\n")[0]
    );
  }
  t.diagnostic(
    `${ref}: ${functions} emitted + ${hidden} deprecated/restricted + ${remaining.length} omitted = ${total} calls. ${types} types, ${ctors} constructors. ${bytes} bytes.`
  );
}

test("readOnce names the parameters that a later recomposition ignores", () => {
  const body = `{
  // Only a comment reads unused.
  val node = remember(engine, model) { Impl(engine, model, size, name = "$size").apply(apply) }
  val ready = remember { Holder(live) }
  SideEffect { ready.set(live) }
  DisposableEffect(node, position.x) { node.position = position; onDispose {} }
  if (clip != null) DisposableEffect(node, clip) { node.play(clip, speed); onDispose {} }
  LaunchedEffect(Unit) { node.start(delay) }
  node.size = other
}`;
  const names = ["engine", "model", "size", "live", "position", "clip", "speed", "delay", "unused"];
  assert.deepEqual(readOnce(names, body), ["size", "speed", "delay"]);
});

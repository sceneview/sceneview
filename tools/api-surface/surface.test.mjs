import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { declarations } from "./kotlin.mjs";
import { key, parseDumps } from "./dump.mjs";
import { generate, output } from "./generate.mjs";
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

test("dump reader counts array slots, extension receivers and mangled names", () => {
  const { methods } = parseDumps([
    `public final class sample/EntryKt {
    public static final fun Render-abc (Lsample/Scope;[[I[Ljava/lang/String;JLandroidx/compose/runtime/Composer;II)V
    public static final fun rememberState (F)V
}`,
  ]);
  assert.deepEqual(methods.map(key), ["sample.EntryKt.Render/4", "sample.EntryKt.rememberState/1"]);
});

test("committed signatures match the three dumps, with every overload accounted for", (t) => {
  const ref = process.env.API_SURFACE_REF || latestTag();
  const { text, items, source } = generate(ref);
  assert.ok(readFileSync(output, "utf8") === text, "Run node tools/api-surface/generate.mjs");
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
  const excluded = readFileSync(new URL("exclusions.txt", import.meta.url), "utf8")
    .split("\n")
    .filter((line) => line && !line.startsWith("#"))
    .map((line) => "io.github.sceneview." + line);
  assert.deepEqual(
    remaining.map(key).sort(),
    excluded.sort(),
    "Review newly published or removed calls"
  );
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
    `${ref}: ${functions} emitted + ${hidden} deprecated/restricted + ${excluded.length} listed = ${total} calls. ${types} classes/interfaces, ${ctors} constructors. ${Buffer.byteLength(text)} bytes.`
  );
});

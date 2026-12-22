/**
 * The parameters a composable reads only when it creates its node.
 *
 * `ModelNode` hands `scaleToUnits` to the node inside `remember { … }` and never looks at it again:
 * a slider that drives it compiles, runs, and does nothing. A parameter is read once when the body
 * only uses it inside the block of a `remember`, or of an effect that does not have it as a key.
 *
 * @param names the parameters to look for
 * @param body the body of the composable, braces included
 */
export function readOnce(names, body) {
  const code = body.replace(
    /"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|\/\*[\s\S]*?\*\/|\/\/[^\n]*/g,
    (text) => text.replace(/[^\n]/g, " ")
  );
  /** One entry per block: where it runs from and to, and the keys that run it again. */
  const blocks = [];
  for (const call of code.matchAll(/\b(remember|LaunchedEffect|DisposableEffect)\s*(?=[({])/g)) {
    let open = call.index + call[0].length;
    let keys = "";
    if (code[open] === "(") {
      const close = closing(code, open);
      keys = code.slice(open, close);
      open = code.indexOf("{", close);
      if (code.slice(close + 1, open).trim()) continue;
    }
    blocks.push({ from: open, to: closing(code, open), keys });
  }
  return names.filter((name) => {
    // `.name` is a member of something else, and `name =` assigns or names an argument.
    const uses = [...code.matchAll(new RegExp(`(?<![.\\w])${name}\\b(?!\\s*=[^=])`, "g"))];
    const isKey = new RegExp(`(?<![.\\w])${name}\\b`);
    return (
      uses.length > 0 &&
      uses.every(({ index }) =>
        blocks.some(({ from, to, keys }) => from < index && index < to && !isKey.test(keys))
      )
    );
  });
}

function closing(code, open) {
  let depth = 0;
  for (let i = open; i < code.length; i++) {
    if ("([{".includes(code[i])) depth++;
    if (")]}".includes(code[i]) && --depth === 0) return i;
  }
  return code.length;
}

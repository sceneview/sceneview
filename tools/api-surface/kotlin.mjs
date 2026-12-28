import { isExtraCall } from "./dump.mjs";

// Lex first. Quoted tokens are opaque, including nested strings in ${...}.
// Skip other scopes by jumping over paired delimiters, never by indentation.
function lex(source) {
  let i = 0;
  const tokens = [],
    pairs = new Map();
  function quote(mark) {
    i += mark.length;
    while (i < source.length) {
      if (source.startsWith(mark, i)) {
        i += mark.length;
        if (mark.length === 3) while (source[i] === '"') i++;
        return;
      }
      if (mark !== '"""' && source[i] === "\\") i += 2;
      else if (mark.startsWith('"') && source.startsWith("${", i)) {
        i += 2;
        scan("}", false);
      } else i++;
    }
    throw Error("Unclosed Kotlin string");
  }
  function scan(end, emit) {
    while (i < source.length) {
      if (source[i] === end) {
        i++;
        return;
      }
      if (/\s/.test(source[i])) {
        i++;
        continue;
      }
      if (source.startsWith("//", i)) {
        while (i < source.length && source[i] !== "\n") i++;
        continue;
      }
      if (source.startsWith("/*", i)) {
        i += 2;
        let depth = 1;
        while (depth && i < source.length) {
          if (source.startsWith("/*", i)) {
            i += 2;
            depth++;
          } else if (source.startsWith("*/", i)) {
            i += 2;
            depth--;
          } else i++;
        }
        if (depth) throw Error("Unclosed Kotlin comment");
        continue;
      }
      const start = i;
      const ch = source[i];
      if (source.startsWith('"""', i)) quote('"""');
      else if ("\"'`".includes(ch)) quote(ch);
      else if (/[\w$]/.test(ch)) {
        while (i < source.length && /[\w$]/.test(source[i])) i++;
      } else if (source.startsWith("->", i)) i += 2;
      else i++;
      const open = tokens.length;
      if (emit) tokens.push({ text: source.slice(start, i), start, end: i });
      const close = { "(": ")", "[": "]", "{": "}" }[ch];
      if (close) {
        scan(close, emit);
        if (emit) {
          pairs.set(open, tokens.length);
          tokens.push({ text: close, start: i - 1, end: i });
        }
      }
    }
    if (end) throw Error("Missing " + end);
  }
  scan(null, true);
  return { tokens, pairs };
}

const modifiers = new Set(
  "public private protected internal inline suspend operator override open final abstract sealed data enum actual expect value inner annotation external infix tailrec const lateinit".split(
    " "
  )
);
const hidden = /^(private|protected|internal|@Deprecated|@RestrictTo)$/;

// `every` also keeps the plain functions the surface leaves out: tools/check-doc-signatures.mjs
// compares the listings in the docs with them. `deep` adds the `val` and `var` declarations, nested
// classes and companions: mcp/scripts/generate-symbols.js serves them.
export function declarations(source, file, { every = false, deep = false } = {}) {
  const { tokens, pairs } = lex(source);
  const t = tokens.map((x) => x.text);
  const next = (i) => (pairs.get(i) ?? i) + 1;
  const newline = (i) => source.slice(tokens[i - 1].end, tokens[i].start).includes("\n");
  // Match directives only at token boundaries, never in KDoc or raw strings.
  const imports = [];
  let pkg,
    facade = file
      .split("/")
      .pop()
      .replace(/^./, (c) => c.toUpperCase())
      .replace(/\.kt$/, "Kt");
  for (let i = 0; i < t.length; i = next(i)) {
    if (t[i] === "package" || t[i] === "import") {
      let j = i + 2;
      while (j < t.length && t[j] !== ";" && !newline(j)) j++;
      const path = format(i + 1, j);
      if (t[i] === "package") pkg = path;
      else imports.push(path);
    }
    if (t[i] === "JvmName" && t[i - 2] === "file") facade = t[i + 2].slice(1, -1);
  }
  if (!pkg) return [];
  const result = [];

  function format(a, b) {
    let line = "";
    for (let i = a; i < b; i++) {
      if (t[i - 1] === ">" && t[i] === "=" && tokens[i].start > tokens[i - 1].end) line += " ";
      else if (
        i > a &&
        tokens[i].start > tokens[i - 1].end &&
        ![")", ",", ">", "=", "->"].includes(t[i]) &&
        !["(", ":", "=", "->", ","].includes(t[i - 1])
      )
        line += " ";
      if (t[i] === "{" && t[i - 1] === "=" && tokens[pairs.get(i)].end - tokens[i].start > 85) {
        line += "{ … }";
        i = pairs.get(i);
      } else line += t[i];
    }
    return line;
  }
  // Angles enclose type arguments here. Parentheses, lambdas and annotation
  // arguments are already paired, so their commas never count as parameters.
  function params(open) {
    const end = pairs.get(open);
    const parts = [];
    let start = open + 1,
      depth = 0;
    for (let i = start; i <= end; i = next(i)) {
      if (t[i] === "<" && !newline(i) && tokens[i - 1].end === tokens[i].start) depth++;
      if (t[i] === ">" && depth) depth--;
      if ((!depth && t[i] === ",") || i === end) {
        if (i > start) parts.push(format(start, i));
        start = i + 1;
      }
    }
    return parts;
  }
  function angles(i) {
    if (t[i] !== "<") return i;
    let depth = 1;
    for (i++; i < t.length; i = next(i)) {
      if (t[i] === "<") depth++;
      if (t[i] === ">" && --depth === 0) return i + 1;
    }
    throw Error("Missing >");
  }
  function annotation(i, flags) {
    i++;
    if (t[i + 1] === ":") i += 2;
    while (t[i + 1] === ".") i += 2;
    flags.push("@" + t[i++]);
    if (t[i - 1] === "JvmName") flags.push("jvm=" + t[i + 1].slice(1, -1));
    // Kept for the apps already compiled: no source can call it.
    if (t[i - 1] === "Deprecated" && t[i] === "(")
      flags.push(...["HIDDEN", "ERROR"].filter((level) => t.slice(i, next(i)).includes(level)));
    return t[i] === "(" ? next(i) : i;
  }
  function visit(start, end, parent, includeNestedTypes = false) {
    let flags = [];
    for (let i = start; i < end; ) {
      const first = i,
        kind = t[i];
      if (kind === "@") {
        i = annotation(i, flags);
        continue;
      }
      if (modifiers.has(kind) || (kind === "fun" && t[i + 1] === "interface")) {
        flags.push(kind);
        i++;
        continue;
      }
      const attrs = flags;
      flags = [];
      const common = { pkg, imports, file, kind, attrs, hidden: attrs.find((x) => hidden.test(x)) };
      if (deep && (kind === "val" || kind === "var")) {
        // `val <T> Receiver<T>.name: Type`, up to its value, delegate or accessor.
        const stop = (j) => j >= end || newline(j) || /^(?:=|by|get|set|\{|;)$/.test(t[j]);
        let last = angles(i + 1);
        while (!stop(last + 1) && t[last + 1] !== ":") last = angles(last + 1);
        i = last + 1;
        if (t[i] === ":") do i = angles(next(i)); while (!stop(i) || t[i - 1] === "->");
        // Without a type, a short value tells it.
        let shown = i;
        if (t[last + 1] === "=") while (shown < end && !newline(shown)) shown = next(shown);
        const value = format(i, shown);
        const signature = format(first, i) + (value.length > 40 ? "" : value);
        const owner = parent ?? pkg + "." + facade;
        result.push({ ...common, name: t[last], owner, member: !!parent, signature });
        continue;
      }
      if (kind === "set" && common.hidden && /^var /.test(result.at(-1)?.signature ?? "")) {
        result.at(-1).signature = result.at(-1).signature.replace(/^var/, "val"); // `private set`
      }
      if (kind === "fun" || (kind === "constructor" && parent)) {
        const ctor = kind === "constructor";
        let open = angles(i + 1);
        while (open < end && !["(", "{", "=", ";"].includes(t[open])) open = angles(open + 1);
        if (t[open] !== "(") {
          i++;
          continue;
        }
        const name = ctor ? "<init>" : t[open - 1];
        const receiver = t[open - 2] === ".";
        i = next(open);
        if (!ctor && t[i] === ":") {
          i++;
          while (
            i < end &&
            !["{", "=", ";"].includes(t[i]) &&
            (!newline(i) || [":", "->", ","].includes(t[i - 1]))
          )
            i = angles(next(i));
        }
        const owner = parent ?? pkg + "." + facade;
        if (
          every ||
          ctor ||
          attrs.includes("@Composable") ||
          name.startsWith("remember") ||
          isExtraCall(owner, name)
        ) {
          const args = params(open);
          const prefix = attrs
            .filter(
              (x) =>
                ["inline", "suspend", "@Composable"].includes(x) || x.startsWith("@Experimental")
            )
            .join(" ");
          const signature =
            (prefix ? prefix + " " : "") +
            format(first, open + 1) +
            args.join(",") +
            format(pairs.get(open), ctor ? next(open) : i);
          result.push({
            ...common,
            name,
            jvm: attrs.find((x) => x.startsWith("jvm="))?.slice(4),
            inferred: t[next(open)] === "=",
            body: t[i] === "{" || t[i] === "=",
            code: t[i] === "{" ? source.slice(tokens[i].start, tokens[pairs.get(i)].end) : "",
            args,
            owner,
            member: !!parent,
            signature,
            arity: args.length + Number(receiver),
          });
        }
        continue;
      }
      if (deep && kind === "object" && t[i - 1] === "companion") {
        const body = t.indexOf("{", i);
        const before = result.length;
        visit(body + 1, pairs.get(body), parent);
        for (const item of result.slice(before)) item.companion = true;
        i = next(body);
        continue;
      }
      if (
        (parent && !includeNestedTypes && !deep) ||
        !["class", "interface", "typealias", "object"].includes(kind) ||
        t[i - 1] === "::" ||
        !/^\w/.test(t[i + 1])
      ) {
        i = next(i);
        continue;
      }
      const name = t[i + 1],
        owner = parent ? parent + "$" + name : pkg + "." + name;
      i = angles(i + 2);
      if (kind === "typealias") {
        while (i < end && !newline(i) && t[i] !== ";") i = next(i);
        result.push({ ...common, owner, name, signature: format(first, i) });
        continue;
      }
      const prefix = attrs
        .filter((x) => ["data", "enum", "sealed", "open", "abstract", "fun"].includes(x))
        .join(" ");
      let signature = (prefix ? prefix + " " : "") + format(first, i);
      const ctorFlags = [];
      const beforeCtor = i;
      while (t[i] === "@" || modifiers.has(t[i])) {
        if (t[i] === "@") i = annotation(i, ctorFlags);
        else ctorFlags.push(t[i++]);
      }
      if (t[i] === "constructor") i++;
      else i = beforeCtor;
      let arity,
        fields,
        properties = [];
      if (t[i] === "(") {
        const args = params(i);
        if (!ctorFlags.some((x) => hidden.test(x)) && !attrs.includes("enum")) {
          fields = args;
          arity = args.length;
          signature += "(" + args.join(",") + ")";
        }
        properties = args.filter((x) => /^val /.test(x)).map((x) => x.split("=")[0]);
        i = next(i);
      }
      if (t[i] === ":") {
        // Keep the first type, including qualifiers and type arguments, without
        // its constructor invocation or additional implemented interfaces.
        let last = angles(i + 2);
        while (t[last] === ".") last = angles(last + 2);
        signature += " : " + format(i + 1, last);
        i++;
        while (
          i < end &&
          !["{", ";"].includes(t[i]) &&
          (!newline(i) || [":", ","].includes(t[i - 1]))
        )
          i = angles(next(i));
      }
      if (t[i] === "{") {
        if (attrs.includes("enum")) {
          const entries = [];
          for (let j = i + 1; j < pairs.get(i) && t[j] !== ";"; j = next(j)) {
            if (j !== i + 1 && t[j - 1] !== ",") continue;
            while (t[j] === "@") j = annotation(j, []);
            if (/^\w/.test(t[j])) entries.push(t[j]);
          }
          signature += " { " + entries.join(", ") + " }";
        }
        // A private constructor also confines an abstract type's variants to its own body.
        // Unlike a sealed type, it requires consumers to handle future cases with 'else'.
        if (!common.hidden && (!parent || deep))
          visit(i + 1, pairs.get(i), owner, attrs.includes("sealed") ||
            (attrs.includes("abstract") && ctorFlags.includes("private")));
        i = next(i);
      }
      result.push({
        ...common,
        name,
        owner,
        parent,
        member: !!parent,
        signature,
        arity,
        fields,
        properties,
      });
    }
  }
  visit(0, t.length);
  return result;
}

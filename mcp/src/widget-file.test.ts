/**
 * The file viewer: what the two tools declare, and what the view does with a file.
 *
 * The reader is the real one from the website, so the sizes asserted here are the ones a person
 * reads. The page and the renderer are stand-ins: drawing is checked by eye, not here.
 */

import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { runInNewContext } from "node:vm";
import { describe, expect, it, vi } from "vitest";
import { MODEL_FILE_TOOLS } from "./model-file.js";
import { listTools } from "./server.js";
import { dispatchTool } from "./tools/index.js";
import { MODEL_TOOLS_JS_URL, OPENABLE_EXTENSIONS } from "./widget-file.js";
import {
  readWidgetResource,
  WIDGET_3D_FILE_HTML,
  WIDGET_3D_FILE_URI,
  WIDGET_3D_VIEWER_URI,
} from "./widgets.js";

const site = (path: string) =>
  readFileSync(new URL(`../../website-static/${path}`, import.meta.url), "utf8");
const modelTools = createRequire(import.meta.url)("../../website-static/assets/model-tools.js");

const tool = (name: string) => {
  const found = MODEL_FILE_TOOLS.find((t) => t.name === name);
  if (!found) throw new Error(`${name} is missing`);
  return found;
};

describe("the two file tools", () => {
  it("offers itself for 3D files in ChatGPT, with the dotted form the spec asks for", () => {
    expect(tool("open_3d_file")._meta).toMatchObject({
      ui: { resourceUri: WIDGET_3D_FILE_URI, visibility: ["app"] },
      "openai/ui": {
        entrypoints: [{ type: "file", extensions: [".stl", ".3mf", ".glb", ".obj", ".ply"] }],
      },
    });
    // A .gltf points to files next to it, which the host does not hand over.
    expect(OPENABLE_EXTENSIONS).not.toContain(".gltf");
  });

  it("declares the attachment with exactly the fields that OpenAI accepts", () => {
    const { inputSchema, _meta } = tool("view_3d_file");
    expect(_meta?.["openai/fileParams"]).toEqual(["file"]);
    expect(inputSchema.required).toBeUndefined();
    const file = inputSchema.properties?.file as {
      properties: Record<string, unknown>;
      required: string[];
    };
    expect(Object.keys(file.properties).sort()).toEqual([
      "download_url",
      "file_id",
      "file_name",
      "mime_type",
    ]);
    expect(file.required).toEqual(["download_url", "file_id"]);
  });

  it("answers without repeating the private addresses", async () => {
    const attached = await dispatchTool("view_3d_file", {
      file: {
        download_url: "https://files.example/x?sig=abc",
        file_id: "file_123",
        file_name: "part.stl",
      },
    });
    expect(attached.isError).toBeFalsy();
    expect(JSON.stringify(attached)).toContain("part.stl");
    expect(JSON.stringify(attached)).not.toMatch(/sig=abc|file_123/);

    const opened = await dispatchTool("open_3d_file", {
      file: { name: "part.stl", resourceUri: "host-resource://secret" },
    });
    expect(opened.isError).toBeFalsy();
    expect(JSON.stringify(opened)).not.toContain("host-resource");

    expect((await dispatchTool("open_3d_file", {})).isError).toBe(true);
    expect((await dispatchTool("view_3d_file", {})).isError).toBeFalsy();
  });

  it("is on the hosted server, the one a ChatGPT plugin uses", () => {
    const names = listTools("remote", undefined).map((t) => t.name);
    expect(names).toEqual(expect.arrayContaining(["view_3d_file", "open_3d_file"]));
  });
});

describe("the view as a resource", () => {
  it("names a widget domain, which OpenAI requires, and reaches no model host", () => {
    const content = readWidgetResource(WIDGET_3D_FILE_URI);
    expect(content?._meta["openai/widgetDomain"]).toBe("https://sceneview.dev");
    expect(content?._meta.ui.csp.resourceDomains).toEqual(["https://sceneview.dev"]);
    expect(content?._meta.ui.csp.connectDomains).toEqual([
      "https://sceneview.dev",
      "https://files.oaiusercontent.com",
      "blob:",
      "data:",
    ]);
    // Claude reads `ui.domain` and expects a host of its own there.
    expect(content?._meta.ui).not.toHaveProperty("domain");
    expect(readWidgetResource(WIDGET_3D_VIEWER_URI)?._meta["openai/widgetDomain"]).toBe(
      "https://sceneview.dev"
    );
  });

  it("calls only what the website's scripts provide", () => {
    const used = new Set(
      [...WIDGET_3D_FILE_HTML.matchAll(/(?:SVModelTools|tools)\.(\w+)\(/g)].map((m) => m[1])
    );
    expect(used).toContain("openModel");
    for (const name of used) expect(typeof modelTools[name], name).toBe("function");
    const filament = site("js/sceneview.js");
    for (const method of ["getCameraOrbit()", "setCameraOrbit(orbit)", "onFrame(callback)"])
      expect(filament).toContain(`    ${method} {`);
    expect(filament).toContain("    _assetBox(asset) {");
    const fallback = site("js/widget-fallback.js");
    for (const method of ["getCameraOrbit", "setCameraOrbit", "getModelBounds", "onFrame"])
      expect(fallback).toContain(`${method}(`);
  });
});

const flush = async () => {
  for (let i = 0; i < 15; i++) await new Promise((resolve) => setImmediate(resolve));
};

/** The site's sample: 40 x 30 x 20 mm, as a binary STL. */
function bracket(scale = 1): Uint8Array<ArrayBuffer> {
  const buffer: ArrayBuffer = modelTools.createSampleBracketStl();
  const data = new DataView(buffer);
  for (let t = 0; t < data.getUint32(80, true); t++)
    for (let k = 0; k < 9; k++) {
      const at = 84 + t * 50 + 12 + k * 4;
      data.setFloat32(at, data.getFloat32(at, true) * scale, true);
    }
  return new Uint8Array(buffer);
}

// biome-ignore lint/suspicious/noExplicitAny: a stand-in for the page, not a DOM.
type Loose = any;

function view(
  options: {
    capabilities?: Record<string, unknown>;
    read?: (uri: string) => Uint8Array | null;
    openai?: Record<string, unknown>;
    fetch?: (url: string) => Promise<unknown>;
    userAgent?: string;
    coarse?: boolean;
    noEval?: boolean;
  } = {}
) {
  const make = (id: string): Loose => ({
    id,
    hidden: ["picker", "facts", "error", "ar", "pick-note", "save-glb"].includes(id),
    textContent: "",
    dataset: {},
    children: [],
    attributes: {},
    style: { setProperty: vi.fn() },
    clientWidth: 800,
    clientHeight: 500,
    classList: { add: vi.fn(), remove: vi.fn(), toggle: vi.fn(), contains: () => false },
    setAttribute(name: string, value: string) {
      this.attributes[name] = value;
    },
    getAttribute(name: string) {
      return this.attributes[name] ?? null;
    },
    removeAttribute: vi.fn(),
    querySelectorAll: () => [],
    append(...nodes: Loose[]) {
      this.textContent += nodes.map((n) => (typeof n === "string" ? n : n.textContent)).join("");
    },
    appendChild(node: Loose) {
      this.children.push(node);
    },
    replaceChildren(...nodes: Loose[]) {
      this.children = nodes;
    },
    addEventListener: vi.fn(),
    getContext: () => null,
    remove: vi.fn(),
  });
  const elements = new Map<string, Loose>();
  const element = (id: string) => {
    if (!elements.has(id)) elements.set(id, make(id));
    return elements.get(id);
  };
  const listeners: ((event: Loose) => void)[] = [];
  const messages: Loose[] = [];
  const scripts: string[] = [];
  const blobs: Blob[] = [];
  const revoked: string[] = [];
  const onDocument: Record<string, (event: Loose) => void> = {};
  const documentElement = make("html");
  const viewer = {
    _asset: {},
    _assetBox: () => ({ min: [-0.02, 0, -0.015], max: [0.02, 0.02, 0.015] }),
    loadModel: vi.fn(async () => {}),
    dispose: vi.fn(),
    setAutoRotate: vi.fn(),
    frameModel: vi.fn(),
    getCameraOrbit: () => ({
      target: [0, 0.01, 0],
      radius: 0.12,
      height: 0.03,
      angle: 0.6,
      fov: 30,
    }),
    setCameraOrbit: vi.fn(),
    setStudio: vi.fn(),
    onFrame: vi.fn(),
  };

  const deliver = (data: Loose) => {
    for (const listener of listeners) listener({ source: parent, data });
  };
  function answer(message: Loose): object | undefined {
    if (message.method === "ui/initialize")
      return { result: { hostCapabilities: options.capabilities ?? {}, hostContext: {} } };
    if (message.method !== "resources/read") return { result: {} };
    const bytes = options.read?.(message.params.uri);
    if (!bytes) return { error: { code: -32002, message: "Resource not found" } };
    const blob = Buffer.from(bytes).toString("base64");
    const _meta = { "openai/resource": { etag: blob.slice(120, 400) } };
    return { result: { contents: [{ uri: message.params.uri, blob, _meta }] } };
  }
  const parent = {
    postMessage: (message: Loose) => {
      messages.push(message);
      if (message.id === undefined) return;
      queueMicrotask(() => deliver({ jsonrpc: "2.0", id: message.id, ...answer(message) }));
    },
  };
  const matchMedia = (query: string) => ({
    matches: query.includes("coarse") ? !!options.coarse : query.includes("fine"),
    addEventListener: vi.fn(),
  });
  const window: Loose = {
    parent,
    matchMedia,
    openai: options.openai,
    SVModelTools: modelTools,
    addEventListener: (name: string, listener: (event: Loose) => void) => {
      if (name === "message") listeners.push(listener);
    },
  };
  const document = {
    documentElement,
    getElementById: element,
    createElement: make,
    createElementNS: (_: string, name: string) => make(name),
    addEventListener: (name: string, listener: (event: Loose) => void) => {
      onDocument[name] = listener;
    },
    head: {
      appendChild: (script: Loose) => {
        scripts.push(script.src);
        const create = async () => viewer;
        if (script.src.includes("/js/sceneview.js")) window.SceneView = { create };
        if (script.src.includes("widget-fallback")) window.SceneViewFallback = { create };
        queueMicrotask(() => script.onload?.());
      },
    },
  };
  const fetched = vi.fn(options.fetch ?? (async () => Promise.reject(new TypeError("blocked"))));
  runInNewContext(
    [...WIDGET_3D_FILE_HTML.matchAll(/<script>([\s\S]*?)<\/script>/g)][0][1],
    {
      window,
      document,
      matchMedia,
      navigator: { userAgent: options.userAgent ?? "Mozilla/5.0 (Macintosh)" },
      innerHeight: 700,
      location: { search: "" },
      ResizeObserver: class {
        observe() {}
        disconnect() {}
      },
      URL: {
        createObjectURL: (blob: Blob) => `blob:${blobs.push(blob)}`,
        revokeObjectURL: (url: string) => revoked.push(url),
      },
      URLSearchParams,
      Uint8Array,
      TextDecoder,
      TextEncoder,
      Blob,
      AbortController,
      atob,
      btoa,
      fetch: fetched,
      WebAssembly: { compile: async () => ({}) },
      console: { info: vi.fn(), warn: vi.fn(), error: vi.fn() },
      setTimeout: (run: () => void, ms: number) => setTimeout(run, ms).unref(),
      clearTimeout,
    },
    options.noEval ? { contextCodeGeneration: { strings: false } } : {}
  );
  return {
    element,
    scripts,
    fetched,
    documentElement,
    viewer,
    blobs,
    revoked,
    sent: (method: string) => messages.filter((m) => m.method === method).map((m) => m.params),
    notify: (method: string, params: unknown) => deliver({ jsonrpc: "2.0", method, params }),
    drop: (file: File) => onDocument.drop({ preventDefault() {}, dataTransfer: { files: [file] } }),
  };
}

/** The lengths written next to the dimension lines. */
const lengthsOnPart = (v: ReturnType<typeof view>): string[] =>
  v
    .element("dims")
    .children.filter((c: Loose) => c.id === "g")
    .map((g: Loose) =>
      g.children
        .at(-1)
        .children.map((t: Loose) => t.textContent)
        .join("")
    );

const TOOL_INPUT = "ui/notifications/tool-input";
const SIZE = "40.0 × 30.0 × 20.0 mm";

describe("a file opened from ChatGPT desktop", () => {
  const uri = "host-resource://1";
  const desktop = { experimental: { "openai/resource": {} }, updateModelContext: {} };
  const input = { arguments: { file: { name: "bracket.stl", resourceUri: uri } } };

  it("reads it through the host, shows its size and tells the assistant", async () => {
    const v = view({ capabilities: desktop, read: () => bracket() });
    await flush();
    v.notify(TOOL_INPUT, input);
    v.notify("ui/notifications/tool-result", { content: [] });
    await flush();

    expect(v.sent("resources/read")).toEqual([
      { uri, _meta: { "openai/resource": { representation: "blob" } } },
    ]);
    expect(v.element("facts").hidden).toBe(false);
    expect(v.element("fact-size").textContent).toBe(SIZE);
    expect(v.element("fact-note").textContent).toContain("STL files do not say their unit");
    expect(v.sent("ui/update-model-context").at(-1).structuredContent.openModel).toMatchObject({
      file: "bracket.stl",
      sizeMm: { width: 40, depth: 30, height: 20 },
      closedMesh: true,
    });
    expect(v.element("fact-mesh").textContent).toContain("closed mesh");
    expect(lengthsOnPart(v)).toEqual(["W 40.0 mm", "D 30.0 mm", "H 20.0 mm"]);
    // The bytes stay in the view.
    expect(v.fetched).not.toHaveBeenCalled();
    expect(v.scripts).toContain(MODEL_TOOLS_JS_URL);
  });

  it("follows the file when a program writes it again", async () => {
    let bytes: Uint8Array | null = bracket();
    const v = view({ capabilities: desktop, read: () => bytes });
    await flush();
    v.notify(TOOL_INPUT, input);
    await flush();
    expect(v.sent("resources/subscribe")).toEqual([{ uri }]);
    const changed = async (next: Uint8Array | null) => {
      bytes = next;
      v.notify("notifications/resources/updated", { uri });
      await new Promise((resolve) => setTimeout(resolve, 340));
      await flush();
    };

    // Unreadable while it is being written: what is shown stays.
    await changed(null);
    expect(v.element("fact-size").textContent).toBe(SIZE);
    expect(v.element("picker").hidden).toBe(true);

    await changed(bracket(2));
    expect(v.element("fact-size").textContent).toBe("80.0 × 60.0 × 40.0 mm");
  });

  it("asks for the file when the app is too old to hand it over", async () => {
    const v = view();
    await flush();
    v.notify(TOOL_INPUT, input);
    await flush();
    expect(v.element("picker").hidden).toBe(false);
    expect(v.element("pick-note").textContent).toContain("choose the file here");
  });

  it("keeps its controls clear of the floating composer", async () => {
    const v = view({ capabilities: desktop });
    await flush();
    v.notify("ui/notifications/host-context-changed", {
      "openai/occludingRects": [{ x: 100, y: 580, width: 600, height: 96 }],
    });
    expect(v.documentElement.style.setProperty).toHaveBeenCalledWith(
      "--sv-covered-bottom",
      "128px"
    );
  });
});

describe("a file attached to a conversation", () => {
  const file = {
    file_id: "file_1",
    download_url: "https://old.example/x",
    file_name: "bracket.stl",
  };

  it("reads it from the address that ChatGPT gives the view", async () => {
    const v = view({
      openai: { getFileDownloadUrl: async () => ({ downloadUrl: "https://fresh.example/x" }) },
      fetch: async () => ({ ok: true, arrayBuffer: async () => bracket().buffer }),
    });
    await flush();
    v.notify(TOOL_INPUT, { arguments: { file } });
    await flush();
    expect(v.fetched.mock.calls.map(([url]) => url)).toEqual(["https://fresh.example/x"]);
    expect(v.element("fact-size").textContent).toBe(SIZE);
  });

  it("asks for the same file when the view may not download it", async () => {
    const v = view();
    await flush();
    v.notify(TOOL_INPUT, { arguments: { file } });
    await flush();
    expect(v.element("picker").hidden).toBe(false);
    expect(v.element("pick-note").textContent).toContain("Choose the same file here");
  });
});

describe("a file chosen by the person", () => {
  const dropped = () => new File([bracket()], "secret-project.stl");

  it("waits for it when the tool came without one", async () => {
    const v = view();
    await flush();
    v.notify(TOOL_INPUT, { arguments: {} });
    expect(v.element("picker").hidden).toBe(false);
    v.drop(dropped());
    await flush();
    expect(v.element("picker").hidden).toBe(true);
    expect(v.element("fact-size").textContent).toBe(SIZE);
  });

  it("puts the size in the phone link, and neither the file nor its name", async () => {
    const v = view();
    v.drop(dropped());
    await flush();
    const answer = new URL(v.element("ar-open").href).searchParams.get("answer") ?? "";
    expect(JSON.parse(Buffer.from(answer, "base64url").toString())).toEqual({
      v: 1,
      object: { kind: "box", sizeM: [0.04, 0.02, 0.03] },
      dimensionSource: "estimated",
      placement: "table",
      label: "STL model",
    });
  });

  it("offers no size link on an iPhone, where the app that draws it does not exist", async () => {
    const v = view({ userAgent: "Mozilla/5.0 (iPhone; CPU iPhone OS 27_0)", coarse: true });
    v.drop(dropped());
    await flush();
    expect(v.element("ar").hidden).toBe(true);
    expect(v.element("phone-note").textContent).toBe(
      "To place the model itself in AR, open this file in 3D AR Viewer."
    );
  });

  it("saves the part as a GLB in metres through the host", async () => {
    const v = view({ capabilities: { downloadFile: {} } });
    v.drop(new File([bracket()], "bracket.stl"));
    await flush();
    expect(v.element("save-glb").hidden).toBe(false);
    const [, save] = v
      .element("save-glb")
      .addEventListener.mock.calls.find(([name]: Loose) => name === "click");
    save();
    await flush();

    const { resource } = v.sent("ui/download-file")[0].contents[0];
    expect(resource.mimeType).toBe("model/gltf-binary");
    const glb = Buffer.from(resource.blob, "base64");
    expect(glb.toString("latin1", 0, 4)).toBe("glTF");
    const gltf = JSON.parse(glb.toString("utf8", 20, 20 + glb.readUInt32LE(12)));
    const { min, max } = gltf.accessors.find((x: Loose) => x.min?.length === 3);
    const sides = max.map((value: number, axis: number) => value - min[axis]);
    expect(Math.max(...sides)).toBeCloseTo(0.04, 5);
  });

  it("removes the size of the previous part when the next file is broken", async () => {
    const v = view({ capabilities: { updateModelContext: {} } });
    v.drop(new File([bracket()], "bracket.stl"));
    await flush();
    expect(lengthsOnPart(v)).toHaveLength(3);
    v.drop(new File(["hello"], "part.3mf"));
    await flush();
    expect(v.element("dims").children).toEqual([]);
    expect(v.sent("ui/update-model-context").at(-1)).toEqual({ content: [] });
    expect(v.element("facts").hidden).toBe(true);
  });

  it("says what is wrong with a file it cannot read", async () => {
    const v = view();
    v.drop(new File(["hello"], "part.3mf"));
    await flush();
    expect(v.element("picker").hidden).toBe(false);
    expect(v.element("pick-note").textContent).toContain("not a 3MF file");
  });
});

describe("how the part looks", () => {
  const colorOf = async (blob: Blob) => {
    const glb = Buffer.from(await blob.arrayBuffer());
    const gltf = JSON.parse(glb.toString("utf8", 20, 20 + glb.readUInt32LE(12)));
    return gltf.materials[0].pbrMetallicRoughness.baseColorFactor;
  };

  it("shades a part without color, and lets go of that copy once shown", async () => {
    const v = view();
    v.drop(new File([bracket()], "bracket.stl"));
    await flush();
    expect(v.blobs).toHaveLength(2);
    expect(v.viewer.loadModel).toHaveBeenLastCalledWith("blob:2");
    expect(await colorOf(v.blobs[1])).not.toEqual(await colorOf(v.blobs[0]));
    expect(v.revoked).toEqual(["blob:2"]);
  });

  it("keeps the colors of the file", async () => {
    const vertex = ["0 0 0 255 0 0", "10 0 0 255 0 0", "0 10 0 255 0 0", "0 0 10 255 0 0"];
    const ply = [
      "ply",
      "format ascii 1.0",
      "element vertex 4",
      ...["x", "y", "z"].map((axis) => `property float ${axis}`),
      ...["red", "green", "blue"].map((color) => `property uchar ${color}`),
      "element face 4",
      "property list uchar int vertex_indices",
      "end_header",
      ...vertex,
      ...["3 0 2 1", "3 0 1 3", "3 0 3 2", "3 1 2 3"],
      "",
    ].join("\n");
    const v = view();
    v.drop(new File([ply], "red.ply"));
    await flush();
    expect(v.element("facts").hidden).toBe(false);
    expect(v.blobs).toHaveLength(1);
    expect(v.viewer.loadModel).toHaveBeenLastCalledWith("blob:1");
  });

  it("follows the theme of the app", async () => {
    const v = view();
    v.drop(new File([bracket()], "bracket.stl"));
    await flush();
    v.notify("ui/notifications/host-context-changed", { theme: "dark" });
    expect(v.viewer.setStudio.mock.lastCall?.[0].theme).toBe("dark");
    v.notify("ui/notifications/host-context-changed", { theme: "light" });
    expect(v.viewer.setStudio.mock.lastCall?.[0].theme).toBe("light");
  });
});

it("goes straight to the fallback renderer where the host forbids eval", async () => {
  const v = view({ noEval: true });
  v.drop(new File([bracket()], "bracket.stl"));
  await flush();
  expect(v.scripts.some((src) => src.includes("widget-fallback"))).toBe(true);
  expect(v.scripts.some((src) => src.includes("/js/sceneview.js"))).toBe(false);
});

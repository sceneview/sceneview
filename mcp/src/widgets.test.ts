/**
 * The MCP Apps widget resource: URI, mime type, CSP metadata, and the
 * payload-source order baked into the widget script.
 */

import { describe, expect, it } from "vitest";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { isLocalOnlyTool } from "./surfaces.js";
import { dispatchTool, TOOL_DEFINITIONS } from "./tools/index.js";
import {
  AR_OPEN_URL,
  listWidgetResources,
  MCP_APP_MIME_TYPE,
  OPEN_IN_AR_JS,
  readUiExtension,
  readWidgetResource,
  serveWidgetsTo,
  UI_EXTENSION_ID,
  uiExtensionSettings,
  WIDGET_3D_VIEWER_HTML,
  WIDGET_3D_VIEWER_URI,
  WIDGET_SHOW_IN_SPACE_HTML,
  WIDGET_SHOW_IN_SPACE_URI,
  WIDGET_UI_META,
} from "./widgets.js";

describe("widget resource registry", () => {
  it("lists the 3D viewer with the MCP Apps mime type and _meta.ui", () => {
    const resources = listWidgetResources();
    const viewer = resources.find((r) => r.uri === WIDGET_3D_VIEWER_URI);
    expect(viewer).toBeDefined();
    expect(viewer?.uri).toBe("ui://widget/3d-viewer.html");
    // The current MCP Apps value — NOT the older `text/html+skybridge`.
    expect(viewer?.mimeType).toBe("text/html;profile=mcp-app");
    expect(MCP_APP_MIME_TYPE).toBe("text/html;profile=mcp-app");
    expect(viewer?._meta.ui).toEqual(WIDGET_UI_META);
  });

  it("declares the CSP the host needs: SceneView CDN + the model hosts", () => {
    expect(WIDGET_UI_META.prefersBorder).toBe(true);
    expect(WIDGET_UI_META.csp.resourceDomains).toEqual(["https://sceneview.dev"]);
    expect(WIDGET_UI_META.csp.connectDomains).toEqual([
      "https://sceneview.dev",
      "https://raw.githubusercontent.com",
      "https://modelviewer.dev",
      "https://media.sketchfab.com",
      "https://cdn.shopify.com",
      "https://cdn.jsdelivr.net",
      "https://arcamera-api.mcp-tools-lab.workers.dev",
      "blob:",
      "data:",
    ]);
  });

  it("reads the 3D viewer back with the same _meta and the HTML", () => {
    const contents = readWidgetResource(WIDGET_3D_VIEWER_URI);
    expect(contents).not.toBeNull();
    expect(contents?.mimeType).toBe(MCP_APP_MIME_TYPE);
    expect(contents?.text).toBe(WIDGET_3D_VIEWER_HTML);
    expect(contents?._meta.ui.csp.resourceDomains).toContain("https://sceneview.dev");
  });

  it("returns null for an unknown widget URI", () => {
    expect(readWidgetResource("ui://widget/nope.html")).toBeNull();
    expect(readWidgetResource("sceneview://api")).toBeNull();
  });
});

describe("3D viewer widget HTML", () => {
  it("loads the pinned primary scripts only after the WASM probe", () => {
    expect(WIDGET_3D_VIEWER_HTML).toContain(
      `FILAMENT_URL = "https://sceneview.dev/js/filament/filament.js?v=${LATEST_SCENEVIEW_RELEASE}"`
    );
    expect(WIDGET_3D_VIEWER_HTML).toContain(
      `SCENEVIEW_URL = "https://sceneview.dev/js/sceneview.js?v=${LATEST_SCENEVIEW_RELEASE}"`
    );
    expect(WIDGET_3D_VIEWER_HTML).not.toMatch(/<script src=/);
    const choose = WIDGET_3D_VIEWER_HTML.slice(
      WIDGET_3D_VIEWER_HTML.indexOf("function chooseRenderer")
    );
    expect(choose.indexOf("WebAssembly.compile")).toBeLessThan(
      choose.indexOf("loadScript(FILAMENT_URL)")
    );
  });

  it("reads the payload from the bridge, then window.openai, then the query string", () => {
    const html = WIDGET_3D_VIEWER_HTML;
    const bridge = html.indexOf('"ui/notifications/tool-result"');
    const toolOutput = html.indexOf("o.toolOutput");
    const legacy = html.indexOf("o.structuredContent");
    const query = html.indexOf('p.get("modelUrl")');
    for (const idx of [bridge, toolOutput, legacy, query]) expect(idx).toBeGreaterThan(-1);
    expect(bridge).toBeLessThan(toolOutput);
    expect(toolOutput).toBeLessThan(legacy);
    expect(legacy).toBeLessThan(query);
    // The bridge handshake is the MCP Apps one.
    expect(html).toContain('method: "ui/initialize"');
    expect(html).toContain('"ui/notifications/initialized"');
  });

  it("retains the viewer before loading a resolved URL and uses an absolute IBL", () => {
    // `url`, not `data.modelUrl`: a 3MF is converted to a blob GLB first (#3482),
    // and the renderer must be handed the resolved URL, never the raw one.
    expect(WIDGET_3D_VIEWER_HTML).toContain(
      'kind === "filament" ? window.SceneView : window.SceneViewFallback'
    );
    expect(WIDGET_3D_VIEWER_HTML).toContain("factory.create(targetCanvas");
    expect(WIDGET_3D_VIEWER_HTML).toContain("instance.loadModel(url)");
    expect(WIDGET_3D_VIEWER_HTML).toContain(
      'IBL_URL = "https://sceneview.dev/environments/neutral_ibl.ktx"'
    );
  });

  it("converts a 3MF in the browser rather than handing it to the glTF renderer (#3482)", () => {
    const html = WIDGET_3D_VIEWER_HTML;
    // The converter is the compiled KMP core, loaded from the CDN — never a
    // second parser written into this widget.
    expect(html).toContain("sceneview-web.js");
    expect(html).toContain("window.sceneview.threeMfToGlb(payload.buffer)");
    expect(html).toContain("window.sceneview.isThreeMf(payload.buffer)");
    // The MIME type routes a payload to the converter just as the extension does.
    expect(html).toContain('indexOf("model/3mf")');
    // The result reaches Filament as a GLB blob, and the format pill says so.
    expect(html).toContain('new Blob([glb], { type: "model/gltf-binary" })');
    expect(html).toContain('formatEl.textContent = "3MF"');
  });

  it("does not download the converter for a plain GLB", () => {
    // The lazy-load gate: a `.glb` / `.gltf` URL short-circuits before any
    // fetch, so the common preview costs one download and no extra script.
    expect(WIDGET_3D_VIEWER_HTML).toContain(
      "if (!isThreeMfUrl && isKnownGltf) return Promise.resolve(url);"
    );
  });

  it("treats a load a later render() replaced as no error (#4566)", () => {
    const html = WIDGET_3D_VIEWER_HTML;
    // sceneview.js rejects a superseded loadModel() with an AbortError: a theme
    // change or a new payload mid-load must not paint the error card.
    expect(html).toContain('if (err && err.name === "AbortError") return;');
    // A model that loads clears whatever error an earlier payload left.
    const reveal = html.slice(html.indexOf("function reveal("), html.indexOf("function fail("));
    expect(reveal).toContain("errorEl.hidden = true;");
  });
});

describe("Open in AR action", () => {
  it.each([WIDGET_3D_VIEWER_HTML, WIDGET_SHOW_IN_SPACE_HTML])(
    "keeps a compact desktop overlay and a full-width phone action",
    (html) => {
      const rule = (selector: string) => html.split(`${selector} {`)[1]?.split("}")[0];
      expect(rule("#ar.wide")).toMatch(/position:\s*absolute/);
      expect(rule("#ar.wide")).toMatch(/bottom:\s*12px/);
      expect(rule("#ar.wide")).toMatch(/right:\s*12px/);
      expect(rule("#ar.wide.has-qr #ar-qr")).toMatch(/width:\s*96px/);
      expect(rule("#ar.wide.has-qr #ar-qr")).toMatch(/height:\s*96px/);
      expect(rule("#ar .long, #ar-qr, #ar-scan")).toMatch(/display:\s*none/);
      for (const selector of ["#ar-card", "#ar-copy", "#ar-open"]) {
        expect(rule(selector)).toMatch(/width:\s*100%/);
      }
      expect(rule("#ar.wide #ar-card")).toContain("var(--sv-surface)");
      expect(html).toContain('<span>Open in AR<span class="long"> on your phone</span></span>');
      // The card overlays the preview on desktop, outside the canvas flex child,
      // so it can return to document flow below the canvas on a phone.
      const stack: (string | undefined)[] = [];
      const parents: Record<string, string | undefined> = {};
      for (const match of html.split("<script>")[0].matchAll(/<\/?div\b[^>]*>/g)) {
        if (match[0].startsWith("</")) stack.pop();
        else {
          const id = match[0].match(/id="([^"]+)"/)?.[1];
          if (id) parents[id] = stack.at(-1);
          stack.push(id);
        }
      }
      expect(parents["canvas-wrap"]).toBe("preview");
      expect(parents.ar).toBe("preview");
      expect(parents.footer).toBe("stage");
    }
  );
  // The exact function the widget runs, evaluated from the same source string.
  const openInArUrl = new Function(`${OPEN_IN_AR_JS}; return openInArUrl;`)() as (
    modelUrl: unknown,
    source: string
  ) => string | null;

  it("links an https model to ar.sceneview.dev/open, URL-encoded and tagged", () => {
    const model = "https://modelviewer.dev/shared-assets/models/Astronaut.glb";
    const link = openInArUrl(model, "claude");
    expect(link).toBe(
      "https://ar.sceneview.dev/open?url=https%3A%2F%2Fmodelviewer.dev%2Fshared-assets%2Fmodels%2FAstronaut.glb&utm_source=claude"
    );
    expect(AR_OPEN_URL).toBe("https://ar.sceneview.dev/open");
  });

  it("round-trips a model URL that carries its own query and fragment", () => {
    const model = "https://cdn.example.com/files/chair.glb?token=a&b=c d#frag";
    const link = new URL(openInArUrl(model, "claude") as string);
    expect(link.origin + link.pathname).toBe("https://ar.sceneview.dev/open");
    // The model's own `&b=` must not leak into the /open query as a parameter.
    expect([...link.searchParams.keys()]).toEqual(["url", "utm_source"]);
    expect(link.searchParams.get("url")).toBe(model);
    expect(link.searchParams.get("utm_source")).toBe("claude");
  });

  it("offers no action for a URL a phone cannot fetch", () => {
    expect(openInArUrl("http://example.com/chair.glb", "claude")).toBeNull();
    expect(openInArUrl("data:model/gltf-binary;base64,Z2xURg==", "claude")).toBeNull();
    expect(openInArUrl("blob:https://example.com/0f4c7c1e-1d2e", "claude")).toBeNull();
    expect(openInArUrl("/models/chair.glb", "claude")).toBeNull();
    expect(openInArUrl("not a url", "claude")).toBeNull();
    expect(openInArUrl("", "claude")).toBeNull();
    expect(openInArUrl(undefined, "claude")).toBeNull();
    // Longer than the 1024 characters the /open route accepts.
    expect(openInArUrl(`https://example.com/${"a".repeat(1020)}.glb`, "claude")).toBeNull();
  });

  it("ships that function inside the widget and honours ar: false", () => {
    const html = WIDGET_3D_VIEWER_HTML;
    expect(html).toContain(OPEN_IN_AR_JS);
    expect(html).toContain("data.ar === false ? null : openInArUrl(data.modelUrl, linkSource())");
    // Tagged for the assistant that actually rendered the widget.
    expect(html).toContain('return window.openai ? "chatgpt" : "claude";');
    // The action appears whether or not the in-chat preview manages to load.
    const updateAt = html.indexOf("updateArAction(data);");
    expect(updateAt).toBeGreaterThan(html.indexOf("function render(data)"));
    expect(updateAt).toBeLessThan(html.indexOf("await chooseRenderer();"));
  });

  it("follows the link through the host, with a plain anchor as the last resort", () => {
    const html = WIDGET_3D_VIEWER_HTML;
    expect(html).toMatch(
      /<a id="ar-open" href="https:\/\/ar\.sceneview\.dev\/open" target="_blank" rel="noopener">/
    );
    const openai = html.indexOf("openai.openExternal({ href: link })");
    const bridge = html.indexOf('request("ui/open-link", { url: link }');
    expect(openai).toBeGreaterThan(-1);
    expect(bridge).toBeGreaterThan(openai);
    // The bridge is only used once the host has answered `ui/initialize`.
    expect(html).toContain("if (hostCapabilities && (");
  });

  it("draws the desktop QR in the browser with SceneView's own vendored encoder", () => {
    const html = WIDGET_3D_VIEWER_HTML;
    const qrSrc = `https://sceneview.dev/js/qrcode-vendor.js?v=${LATEST_SCENEVIEW_RELEASE}`;
    expect(html).toContain(`QRCODE_JS_URL = "${qrSrc}"`);
    // Same origin as every other widget script: the CSP gains no domain.
    expect(WIDGET_UI_META.csp.resourceDomains.some((d) => qrSrc.startsWith(`${d}/`))).toBe(true);
    // Lazy and desktop-only: no <script> tag, loaded when the wide query matches.
    expect(html).not.toContain(`<script src="${qrSrc}"`);
    expect(html).toContain('"(min-width: 600px) and (hover: hover) and (pointer: fine)"');
    expect(html).toContain(
      'if (wide && arLink && !arEl.classList.contains("has-qr")) drawQr(arLink);'
    );
    // No QR image service anywhere in the page.
    expect(html).not.toMatch(/qrserver|chart\.googleapis|quickchart|qrcode\.show/i);
  });
});

describe("widget theme", () => {
  it("follows the host theme and falls back to the OS preference", () => {
    const html = WIDGET_3D_VIEWER_HTML;
    expect(html).toContain("@media (prefers-color-scheme: dark)");
    expect(html).toContain(':root[data-theme="dark"]');
    expect(html).toContain("applyTheme(init.hostContext && init.hostContext.theme)");
    expect(html).toContain('msg.method === "ui/notifications/host-context-changed"');
    expect(html).toContain("applyTheme(window.openai && window.openai.theme)");
  });
});

describe("view_3d_model tool", () => {
  const def = TOOL_DEFINITIONS.find((t) => t.name === "view_3d_model");

  it("is declared, remotely served, and bound to the widget on the declaration", () => {
    expect(def).toBeDefined();
    expect(isLocalOnlyTool("view_3d_model")).toBe(false);
    expect(def?.inputSchema.required).toEqual(["modelUrl"]);
    // 3MF is a first-class input, not a footnote: the assistant only reaches for
    // this tool on a `.3mf` if the schema says it is accepted (#3482).
    expect(def?.description).toContain("3MF");
    const properties = (def as NonNullable<typeof def>).inputSchema.properties as Record<
      string,
      { description: string }
    >;
    expect(properties.modelUrl.description).toContain(".3mf");
    expect(properties.modelUrl.description).toContain("model/3mf");
    expect(def?.annotations).toMatchObject({
      readOnlyHint: true,
      openWorldHint: true,
      destructiveHint: false,
    });
    expect(def?._meta).toEqual({
      ui: { resourceUri: "ui://widget/3d-viewer.html" },
      "openai/outputTemplate": "ui://widget/3d-viewer.html",
      "openai/toolInvocation/invoking": "Rendering 3D model with SceneView",
      "openai/toolInvocation/invoked": "3D model rendered",
    });
  });

  it("returns structuredContent + the widget pointer on the result", async () => {
    const result = await dispatchTool("view_3d_model", {
      modelUrl: "https://sceneview.dev/models/Astronaut.glb",
      title: "Astronaut",
      autoRotate: false,
    });
    expect(result.isError).toBeFalsy();
    expect(result.structuredContent).toEqual({
      modelUrl: "https://sceneview.dev/models/Astronaut.glb",
      title: "Astronaut",
      autoRotate: false,
      ar: true,
      alt: "Astronaut",
    });
    expect(result._meta).toEqual({ ui: { resourceUri: "ui://widget/3d-viewer.html" } });
    expect(result.content[0]?.text).toContain("Astronaut");
    expect(result.content[0]?.text).toContain("AR mode");
  });

  it("keeps posterUrl only when given (outputSchema forbids extra keys)", async () => {
    const result = await dispatchTool("view_3d_model", {
      modelUrl: "https://sceneview.dev/chair.glb",
      posterUrl: "https://example.com/chair.webp",
    });
    expect(result.structuredContent).toMatchObject({
      posterUrl: "https://example.com/chair.webp",
      title: "3D model",
    });
    expect("posterUrl" in (result.structuredContent ?? {})).toBe(true);
    const without = await dispatchTool("view_3d_model", {
      modelUrl: "https://sceneview.dev/x.glb",
    });
    expect("posterUrl" in (without.structuredContent ?? {})).toBe(false);
  });

  it("says that a file cannot be shown, instead of a viewer that stays empty", async () => {
    for (const modelUrl of [
      "https://dl.polyhaven.org/file/chair.gltf",
      "http://sceneview.dev/models/Fox.glb",
      "chair.glb",
    ]) {
      const result = await dispatchTool("view_3d_model", { modelUrl });
      expect(result.isError).toBe(true);
      expect(result.structuredContent).toBeUndefined();
      expect(result.content[0]?.text).toContain("https://sceneview.dev");
    }
  });

  it.each(["data:model/gltf-binary;base64,Z2xURg==", "blob:https://sceneview.dev/id"])(
    "requires a public HTTPS model URL even for %s",
    async (modelUrl) => {
      const result = await dispatchTool("view_3d_model", { modelUrl });
      expect(result.isError).toBe(true);
      expect(result.structuredContent).toBeUndefined();
    }
  );

  it("bounds rejected URLs even when the preview link would repeat them", async () => {
    for (const prefix of ["data:model/gltf-binary;base64,", "https://example.org/a.glb?q="]) {
      const modelUrl = prefix + "x".repeat(10_000);
      const result = await dispatchTool("view_3d_model", { modelUrl });
      expect(result.isError).toBe(true);
      expect(result.content[0]?.text).toContain("…");
      expect(result.content[0]?.text.length).toBeLessThan(1_000);
    }
    const modelUrl = "https://example.org/a.glb";
    const result = await dispatchTool("view_3d_model", { modelUrl });
    expect(result.content[0]?.text).toContain(`/view?url=${encodeURIComponent(modelUrl)}`);
  });

  it("refuses a missing modelUrl", async () => {
    const result = await dispatchTool("view_3d_model", {});
    expect(result.isError).toBe(true);
    expect(result.content[0]?.text).toContain("modelUrl");
    expect(result.structuredContent).toBeUndefined();
  });
});

describe("MCP Apps extension negotiation (#3192)", () => {
  it("uses the spec's extension identifier", () => {
    // SEP-1724 / ext-apps 2026-01-26. A typo here is invisible at runtime —
    // the host simply never sees a widget — so it is pinned literally.
    expect(UI_EXTENSION_ID).toBe("io.modelcontextprotocol/ui");
  });

  it("advertises the mime type it actually serves", () => {
    const settings = uiExtensionSettings();
    expect(settings.mimeTypes).toEqual([MCP_APP_MIME_TYPE]);
    // The value the widget resource is really served with, so the declaration
    // and the resource cannot promise different content types.
    expect(settings.mimeTypes).toContain(readWidgetResource(WIDGET_3D_VIEWER_URI)?.mimeType);
  });

  it("hands out a fresh settings object each call", () => {
    uiExtensionSettings().mimeTypes.push("text/plain");
    expect(uiExtensionSettings().mimeTypes).toEqual([MCP_APP_MIME_TYPE]);
  });

  it("reads a peer's declaration out of its capabilities", () => {
    const settings = readUiExtension({
      roots: {},
      extensions: { [UI_EXTENSION_ID]: { mimeTypes: [MCP_APP_MIME_TYPE] } },
    });
    expect(settings).toEqual({ mimeTypes: [MCP_APP_MIME_TYPE] });
  });

  it("returns null when the peer named no extension", () => {
    expect(readUiExtension(undefined)).toBeNull();
    expect(readUiExtension({})).toBeNull();
    expect(readUiExtension({ extensions: {} })).toBeNull();
    expect(readUiExtension({ extensions: { "io.modelcontextprotocol/tasks": {} } })).toBeNull();
  });

  it("survives a malformed declaration instead of throwing", () => {
    expect(readUiExtension({ extensions: { [UI_EXTENSION_ID]: {} } })).toEqual({ mimeTypes: [] });
    expect(readUiExtension({ extensions: { [UI_EXTENSION_ID]: { mimeTypes: "html" } } })).toEqual({
      mimeTypes: [],
    });
    expect(readUiExtension({ extensions: { [UI_EXTENSION_ID]: { mimeTypes: [1, "a"] } } })).toEqual(
      {
        mimeTypes: ["a"],
      }
    );
    expect(readUiExtension("nonsense")).toBeNull();
  });

  it("keeps serving widgets to a peer that declared nothing", () => {
    // ChatGPT today: no `extensions` block, drives the widget off `openai/*`.
    // Gating on silence would dark-ship the live listing.
    expect(serveWidgetsTo(null)).toBe(true);
    expect(serveWidgetsTo(undefined)).toBe(true);
    // An explicit empty list counts as silence too: `mimeTypes` is REQUIRED by
    // the spec, so an empty one is malformed rather than a stated refusal, and
    // reading a client bug as "render nothing" would dark-ship the widget
    // (#3485 — decided here rather than left ambiguous).
    expect(serveWidgetsTo({ mimeTypes: [] })).toBe(true);
  });

  it("serves widgets to a peer that negotiated our mime type", () => {
    expect(serveWidgetsTo({ mimeTypes: [MCP_APP_MIME_TYPE] })).toBe(true);
    expect(serveWidgetsTo({ mimeTypes: ["text/uri-list", MCP_APP_MIME_TYPE] })).toBe(true);
  });

  it("degrades to text only when the peer excluded our mime type itself", () => {
    expect(serveWidgetsTo({ mimeTypes: ["text/uri-list"] })).toBe(false);
    // `text/html+skybridge` is the WITHDRAWN OpenAI spelling, not ours (#3189).
    expect(serveWidgetsTo({ mimeTypes: ["text/html+skybridge"] })).toBe(false);
  });
});

describe("show_in_space widget resource", () => {
  it("lists and reads the resource with the same CSP as the viewer", () => {
    const resource = listWidgetResources().find((r) => r.uri === WIDGET_SHOW_IN_SPACE_URI);
    expect(resource).toMatchObject({
      uri: "ui://widget/show-in-space.html",
      mimeType: MCP_APP_MIME_TYPE,
      _meta: { ui: WIDGET_UI_META },
    });
    const read = readWidgetResource(WIDGET_SHOW_IN_SPACE_URI);
    expect(read?.text).toBe(WIDGET_SHOW_IN_SPACE_HTML);
    expect(read?._meta).toEqual(readWidgetResource(WIDGET_3D_VIEWER_URI)?._meta);
    expect(Buffer.byteLength(read?.text || "")).toBeLessThan(60_000);
    expect(read?.text).toContain('canvas.getContext("2d")');
    expect(read?.text).toContain("data.sizeCm[0] / 100");
    expect(read?.text).toContain("data.sizeCm[1] / 100");
    expect(read?.text).toContain("data.sizeCm[2] / 100");
    expect(read?.text).toContain("estimated size");
    expect(read?.text).toContain("Open in AR");
  });
  it("binds both metadata conventions and returns the dimension provenance", async () => {
    const def = TOOL_DEFINITIONS.find((t) => t.name === "show_in_space");
    expect(def?._meta).toMatchObject({
      ui: { resourceUri: WIDGET_SHOW_IN_SPACE_URI },
      "openai/outputTemplate": WIDGET_SHOW_IN_SPACE_URI,
    });
    const result = await dispatchTool("show_in_space", {
      widthCm: 80,
      heightCm: 75,
      depthCm: 40,
      label: "Desk",
      dimensionSource: "estimated",
    });
    expect(result._meta).toEqual({ ui: { resourceUri: WIDGET_SHOW_IN_SPACE_URI } });
    expect(result.structuredContent).toMatchObject({
      sizeCm: [80, 75, 40],
      dimensionSource: "estimated",
    });
    expect(def?.outputSchema?.required).toContain("dimensionSource");
  });
});

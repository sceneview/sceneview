import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { buildPreviewUrl, formatPreviewResponse, validatePreviewInput } from "./preview.js";

const MODEL = "https://example.com/model.glb";

describe("buildPreviewUrl", () => {
  it("links to the page that opens a model by URL", () => {
    expect(buildPreviewUrl({ modelUrl: `${MODEL}?v=1&x=2` })).toEqual({
      previewUrl:
        "https://sceneview.dev/view?url=https%3A%2F%2Fexample.com%2Fmodel.glb%3Fv%3D1%26x%3D2",
      modelUrl: `${MODEL}?v=1&x=2`,
      title: "3D Model Preview",
    });
  });

  it("adds the .usdz", () => {
    const { previewUrl } = buildPreviewUrl({
      modelUrl: MODEL,
      usdzUrl: "https://example.com/m.usdz",
    });
    expect(previewUrl).toMatch(/&usdz=https%3A%2F%2Fexample\.com%2Fm\.usdz$/);
  });

  it("only uses parameters and buttons that the page has", () => {
    // The tool promised a code panel, a title and an AR switch for nine months: the page read none.
    const page = readFileSync(new URL("../../website-static/view.html", import.meta.url), "utf8");
    const answer = formatPreviewResponse(
      buildPreviewUrl({ modelUrl: MODEL, usdzUrl: "https://example.com/m.usdz" })
    );
    const [, query] = answer.match(/sceneview\.dev\/view\?([^)\s]+)/) ?? [];
    for (const name of new URLSearchParams(query).keys()) {
      expect(page).toContain(`params.get('${name}')`);
    }
    for (const [, button] of answer.matchAll(/"([^"]+)"/g)) expect(page).toContain(button);
  });
});

describe("validatePreviewInput", () => {
  it("accepts what the page opens", () => {
    for (const file of ["model.glb", "scene.gltf", "print.3mf", "model.glb?token=abc"]) {
      expect(validatePreviewInput(`https://example.com/${file}`)).toBeNull();
    }
    expect(validatePreviewInput(MODEL, "https://example.com/m.usdz")).toBeNull();
  });

  it("needs a model", () => {
    expect(validatePreviewInput()).toContain("`modelUrl` is required");
    expect(validatePreviewInput("")).toContain("`modelUrl` is required");
  });

  it("refuses what the page refuses", () => {
    expect(validatePreviewInput("http://example.com/model.glb")).toContain("https://");
    expect(validatePreviewInput("ftp://example.com/model.glb")).toContain("https://");
    expect(validatePreviewInput("https://example.com/model.obj")).toContain(".glb, .gltf or .3mf");
    expect(validatePreviewInput(MODEL, "https://example.com/m.glb")).toContain(".usdz");
  });
});

describe("formatPreviewResponse", () => {
  it("gives the link, the model and the title", () => {
    const text = formatPreviewResponse(buildPreviewUrl({ modelUrl: MODEL, title: "My chair" }));
    expect(text).toContain("## My chair");
    expect(text).toContain("https://sceneview.dev/view?url=https%3A%2F%2Fexample.com%2Fmodel.glb");
    expect(text).toContain(`**Model:** ${MODEL}`);
  });

  it("says what AR needs on an iPhone", () => {
    expect(formatPreviewResponse(buildPreviewUrl({ modelUrl: MODEL }))).toContain("pass `usdzUrl`");
    const usdzUrl = "https://example.com/m.usdz";
    expect(formatPreviewResponse(buildPreviewUrl({ modelUrl: MODEL, usdzUrl }))).toContain(
      '"View in AR" opens the .usdz'
    );
  });
});

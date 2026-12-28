import { describe, expect, it } from "vitest";
import { closestSamples, findSample, listSamples, unknownSample } from "./find-sample.js";
import { SAMPLE_IDS, SAMPLES } from "./samples.js";

describe("findSample", () => {
  it.each([
    ["ar-model-viewer", "ar-model-viewer"],
    ["AR model viewer", "ar-model-viewer"],
    ["ar_model_viewer", "ar-model-viewer"],
    ["ar-tap-to-place", "ar-model-viewer"],
    ["tap-to-place", "ar-model-viewer"],
    ["ar-placement", "ar-model-viewer"], // its screen in the demo app
    ["augmented image", "ar-augmented-image"],
    ["wall placement", "ar-wall-placement"],
    ["Model Viewer", "model-viewer"],
    ["Product Configurator", "product-configurator"],
  ])("%s is %s", (asked, id) => {
    expect(findSample(asked)?.id).toBe(id);
  });

  it("does not guess between several", () => {
    for (const asked of ["ar", "camera", "car configurator", "", undefined, 3]) {
      expect(findSample(asked), String(asked)).toBeUndefined();
    }
  });
});

describe("the samples it proposes", () => {
  it.each([
    ["Camera paths", "camera-path"],
    ["Custom geometry", "custom-geometry"],
    ["Draw in 3D", "finger-drawing"],
    ["Spatial audio", "spatial-audio"],
    ["Photographic 3D", "splat-preview"],
    ["Panels & media", "two-d-in-three-d"],
    ["Performance test", "debug-overlay"],
    ["Model thumbnails", "model-thumbnails"],
  ])("suggests the recipe for the demo titled %s first", (title, id) => {
    expect(closestSamples(title)[0]?.id).toBe(id);
  });

  it("puts the closest first, Android unless the question names another platform", () => {
    expect(closestSamples("annotations on a 3D model in Compose")[0].id).toBe("hotspots");
    expect(listSamples("annotations")).toContain("`hotspots`");
    expect(closestSamples("hang a picture on the wall")[0].id).toBe("ar-wall-placement");
    expect(closestSamples("animation").map(({ id }) => id)).toContain("animated-model");
    expect(closestSamples("physics").every(({ id }) => !id.startsWith("ios-"))).toBe(true);
    expect(closestSamples("ios physics")[0].id).toBe("ios-physics");
  });

  it("names them in the refusal", () => {
    expect(unknownSample("shadows on a floor")).toMatch(/closest ones:\n- `[\w-]*shadow/);
    expect(unknownSample("zzz")).toContain("Call `list_samples`");
  });
});

describe("listSamples", () => {
  it("keeps every id, description and tag under the character budget", () => {
    const list = listSamples();
    const lines = list.split("\n");
    for (const id of SAMPLE_IDS) {
      const line = lines.find((row) => row.startsWith(`- \`${id}\``));
      expect(line).toContain(SAMPLES[id].description);
      expect(line).toContain(SAMPLES[id].tags.join(", "));
    }
    expect(list.length).toBeLessThan(10_000);
  });

  it("reads a tag in any case, and helps with a word that is no tag", () => {
    expect(listSamples("AR")).toBe(listSamples("ar"));
    expect(listSamples("wall")).toMatch(/No samples found.*closest ones:\n- `ar-wall-placement`/);
    expect(listSamples("zzz")).toContain("Available tags: 3d, ");
  });
});

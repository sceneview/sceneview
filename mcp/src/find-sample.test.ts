import { describe, expect, it } from "vitest";
import { closestSamples, findSample, listSamples, unknownSample } from "./find-sample.js";
import { SAMPLE_IDS } from "./samples.js";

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
  it("puts the closest first, Android unless the question names another platform", () => {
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
  it("holds every id in a third of the characters of the former list", () => {
    const list = listSamples();
    for (const id of SAMPLE_IDS) expect(list).toContain(`- \`${id}\``);
    expect(list.length).toBeLessThan(10_000);
  });

  it("reads a tag in any case, and helps with a word that is no tag", () => {
    expect(listSamples("AR")).toBe(listSamples("ar"));
    expect(listSamples("wall")).toMatch(/No samples found.*closest ones:\n- `ar-wall-placement`/);
    expect(listSamples("zzz")).toContain("Available tags: 3d, ");
  });
});

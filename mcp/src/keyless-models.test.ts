import { readFileSync } from "node:fs";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { MODEL_CATALOG } from "./generated/model-catalog.js";
import { clearModelSearchCache } from "./keyless-models.js";
import { formatSearchResults, searchModels } from "./search-models.js";

const recorded = JSON.parse(
  readFileSync(new URL("./__fixtures__/keyless-models.json", import.meta.url), "utf8")
);
const foxUrl = "https://sceneview.dev/models/platforms/Fox.glb";
const icoRoot =
  "https://s3.us-east-005.backblazeb2.com/icosa-gallery/poly/0-oQ-btTsl8/model_(GLTFupdated).gltf";
const icoBin = "https://s3.us-east-005.backblazeb2.com/icosa-gallery/poly/0-oQ-btTsl8/model.bin";
const polyFile = recorded.polyFiles.gltf["1k"].gltf as {
  url: string;
  include: Record<string, { url: string; size: number }>;
  size: number;
};
const json = (body: unknown) => Response.json(body);
const header = (data: number[], size?: number) =>
  new Response(Uint8Array.from(data), {
    status: 206,
    headers: size === undefined ? {} : { "Content-Range": `bytes 0-${data.length - 1}/${size}` },
  });
const recordedGltf = (body: string) =>
  new Response(body, { headers: { "Content-Type": "model/gltf+json" } });

beforeEach(() => {
  vi.stubEnv("SKETCHFAB_API_KEY", undefined);
  clearModelSearchCache();
});
afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

describe("keyless public catalogs", () => {
  it("returns a verified hosted model first, with attribution, bytes and a copyable loader", async () => {
    const fetch = vi.fn(async () => header(recorded.foxHeader));
    vi.stubGlobal("fetch", fetch);
    const result = await searchModels({ query: "fox", maxResults: 1 });
    expect(result).toMatchObject({
      ok: true,
      keyless: true,
      results: [
        {
          fileUrl: foxUrl,
          source: "SceneView",
          author: expect.stringContaining("PixelMannen"),
          license: "CC-BY-4.0",
          sizeBytes: 162852,
          loader: `rememberModelInstance(modelLoader, "${foxUrl}")`,
        },
      ],
    });
    expect(fetch).toHaveBeenCalledTimes(1);
    expect(fetch).toHaveBeenCalledWith(
      foxUrl,
      // workerd, which runs the hosted server, throws on `redirect: "error"`.
      expect.objectContaining({ headers: { Range: "bytes=0-19" }, redirect: "manual" })
    );
    expect(formatSearchResults(result)).toContain("Direct model URL");
    expect(formatSearchResults(result)).toContain("162,852 bytes");
  });

  it("returns a verified file from the web-demo model library", async () => {
    const url = "https://sceneview.dev/web-demo/models/chess_set.glb";
    vi.stubGlobal(
      "fetch",
      vi.fn(async (requested: string) =>
        requested === url ? header(recorded.chessHeader) : new Response(null, { status: 404 })
      )
    );
    const result = await searchModels({ query: "chess", maxResults: 1 });
    expect(result).toMatchObject({
      ok: true,
      results: [{ fileUrl: url, author: "Riley Queen", license: "CC0-1.0", sizeBytes: 6959336 }],
    });
  });

  it("uses GLTF2 search and verifies Icosa's live root and dependencies, excluding archive URLs", async () => {
    const fetch = vi.fn(async (url: string) => {
      if (url.startsWith("https://api.icosa.gallery/")) return json(recorded.icosa);
      if (url === icoRoot) return recordedGltf(recorded.icosaRootText);
      if (url === icoBin) return header(recorded.icosaResourceHeader, recorded.icosaResourceSize);
      return new Response(null, { status: 404 });
    });
    vi.stubGlobal("fetch", fetch);
    const result = await searchModels({ query: "wheel chair", maxResults: 1 });
    expect(result).toMatchObject({
      ok: true,
      results: [
        { source: "Icosa Gallery", fileUrl: icoRoot, author: "Yuning Ding", license: "CC BY 3.0" },
      ],
    });
    expect(formatSearchResults(result)).toContain(icoBin);
    expect(formatSearchResults(result)).toContain("resourceResolver");
    expect(fetch.mock.calls.some(([url]) => url.includes("format=GLTF2"))).toBe(true);
    expect(fetch.mock.calls.some(([url]) => url.includes("web.archive.org"))).toBe(false);
  });

  it("uses real Poly Haven resource mappings when the alternative source fails", async () => {
    vi.stubEnv("SKETCHFAB_API_KEY", " ");
    const fetch = vi.fn(async (url: string) => {
      if (url === "https://api.polyhaven.com/assets?t=models") return json(recorded.polyIndex);
      if (url === "https://api.polyhaven.com/files/gallinera_chair")
        return json(recorded.polyFiles);
      if (url === polyFile.url) return recordedGltf(recorded.polyRootText);
      const response = recorded.polyResourceResponses[url];
      if (response) return header(response.header, response.size);
      return new Response(null, { status: 503 });
    });
    vi.stubGlobal("fetch", fetch);
    const result = await searchModels({ query: "gallinera", maxResults: 1 });
    expect(result).toMatchObject({
      ok: true,
      results: [
        {
          source: "Poly Haven",
          fileUrl: polyFile.url,
          author: "Ulan Cabanilla",
          license: "CC0",
          sizeBytes: 2358750,
        },
      ],
    });
    const text = formatSearchResults(result);
    for (const [path, file] of Object.entries(polyFile.include)) {
      expect(text).toContain(JSON.stringify(path));
      expect(text).toContain(file.url);
    }
  });

  it("does not return HTML, failed models or glTF with missing dependencies", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (url: string) => {
        if (url.startsWith("https://api.icosa.gallery/")) return json(recorded.icosa);
        if (url === icoRoot) return recordedGltf(recorded.icosaRootText);
        if (url === foxUrl) return new Response("<html>404</html>");
        return new Response(null, { status: 404 });
      })
    );
    expect(await searchModels({ query: "fox", maxResults: 1 })).toMatchObject({
      ok: true,
      results: [],
    });
  });

  it("says the catalogs did not answer instead of finding nothing", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => {
        throw new TypeError("offline");
      })
    );
    const result = await searchModels({ query: "sofa", maxResults: 2 });
    expect(result).toMatchObject({ ok: false, code: "network" });
    expect(formatSearchResults(result)).toContain("did not answer");
  });

  it("looks for the thing asked, not for its adjectives, and asks the catalogs once", async () => {
    const asked: string[] = [];
    const fetch = vi.fn(async (url: string) => {
      if (url.startsWith("https://api.icosa.gallery/")) {
        asked.push(new URL(url).searchParams.get("keywords") ?? "");
        return json({ assets: [] });
      }
      if (url.startsWith("https://api.polyhaven.com/")) return json({});
      return new Response(null, { status: 404 });
    });
    vi.stubGlobal("fetch", fetch);
    // "Low Poly Night City" shares two of the three words, and is not a tree.
    const result = await searchModels({ query: "low poly tree", maxResults: 2 });
    expect(result).toMatchObject({ ok: true, results: [] });
    expect(asked).toEqual(["low poly tree", "tree"]);
    // A skyline is not a tree, even when no catalog has one.
    expect(fetch.mock.calls.some(([url]) => url.includes("NightCity"))).toBe(false);
  });

  it("never offers a model that shares only an adjective", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (url: string) =>
        url.startsWith("https://api.")
          ? json(url.includes("icosa") ? { assets: [] } : {})
          : header(recorded.foxHeader)
      )
    );
    const result = await searchModels({ query: "low-poly pine tree", maxResults: 2 });
    expect(result).toMatchObject({ ok: true, results: [] });
    expect(formatSearchResults(result)).toContain("Try a broader query");
  });

  it("does not take a refusal of every catalog for an empty answer", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(
        async (url: string) => new Response(null, { status: url.includes("icosa") ? 429 : 503 })
      )
    );
    const result = await searchModels({ query: "zeppelin", maxResults: 1 });
    expect(result).toMatchObject({ ok: false, code: "network" });
  });

  it("asks again for a file that was down a moment ago, and says why the list was empty", async () => {
    let down = true;
    vi.stubGlobal(
      "fetch",
      vi.fn(async (url: string) => {
        if (url.startsWith("https://api."))
          return json(url.includes("icosa") ? { assets: [] } : {});
        return down ? new Response(null, { status: 503 }) : header(recorded.foxHeader);
      })
    );
    const first = await searchModels({ query: "fox", maxResults: 1 });
    expect(first).toMatchObject({ ok: true, results: [], partial: true });
    expect(formatSearchResults(first)).toContain("did not answer");
    down = false;
    expect(await searchModels({ query: "fox", maxResults: 1 })).toMatchObject({
      results: [{ fileUrl: foxUrl }],
    });
  });

  it.each([
    ["toy car red", "ToyCar"],
    ["car low poly", "Car"],
    ["iphone 15", "iphone"],
    ["comfortable armchair", "armchair"],
    ["3d model of a car", "Car"],
    ["model of a chair", "hair"],
  ])("finds the subject of %j wherever it stands", async (query, name) => {
    const fetch = vi.fn(async (_url: string) => new Response(null, { status: 404 }));
    vi.stubGlobal("fetch", fetch);
    await searchModels({ query, maxResults: 1 });
    expect(fetch.mock.calls[0][0]).toContain(name);
  });

  it("never searches for a filler word, and does not take an armchair for hair", async () => {
    const asked: string[] = [];
    const fetch = vi.fn(async (url: string) => {
      const keywords = new URL(url).searchParams.get("keywords");
      if (keywords) asked.push(keywords);
      return new Response(JSON.stringify(keywords ? { assets: [] } : {}));
    });
    vi.stubGlobal("fetch", fetch);
    await searchModels({ query: "a 3d model of the red zeppelin", maxResults: 1 });
    await searchModels({ query: "hair", maxResults: 1 });
    await searchModels({ query: "the red", maxResults: 1 });
    expect(asked).toEqual(["red zeppelin", "zeppelin", "hair", "red"]);
    expect(fetch.mock.calls.some(([url]) => url.includes("armchair"))).toBe(false);
  });

  it("does not keep an answer that misses a catalog", async () => {
    const fetch = vi.fn(async () => new Response(null, { status: 503 }));
    vi.stubGlobal("fetch", fetch);
    await searchModels({ query: "zeppelin", maxResults: 1 });
    const first = fetch.mock.calls.length;
    await searchModels({ query: "zeppelin", maxResults: 1 });
    expect(fetch.mock.calls.length).toBe(first * 2);
  });

  it("answers a repeated search without another request", async () => {
    const fetch = vi.fn(async () => header(recorded.foxHeader));
    vi.stubGlobal("fetch", fetch);
    const first = await searchModels({ query: "fox", maxResults: 1 });
    expect(await searchModels({ query: "Fox", maxResults: 1 })).toMatchObject({
      results: (first as { results: unknown[] }).results,
    });
    expect(fetch).toHaveBeenCalledTimes(1);
  });

  it("catalog entries are files in the two hosted prefixes with known metadata", () => {
    const manifest = JSON.parse(
      readFileSync(new URL("../../assets/manifest.json", import.meta.url), "utf8")
    );
    for (const model of MODEL_CATALOG) {
      const file = model.url
        .replace("https://sceneview.dev/models/platforms/", "website-static/models/platforms/")
        .replace("https://sceneview.dev/web-demo/models/", "samples/web-demo/site/models/");
      expect(
        manifest.files.some(
          (entry: { path: string; size: number }) =>
            entry.path === file && entry.size === model.sizeBytes
        )
      ).toBe(true);
      expect(model.author).toBeTruthy();
      expect(model.license).toBeTruthy();
    }
  });
});

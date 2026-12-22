// ─── 3D Preview Link Generator ───────────────────────────────────────────────
//
// Links to sceneview.dev/view (website-static/view.html), the page that opens a model by URL.

const PREVIEW_BASE = "https://sceneview.dev/view";

export interface PreviewOptions {
  /** Public HTTPS URL to a .glb, .gltf or .3mf model */
  modelUrl: string;
  /** Public HTTPS URL to a .usdz of the same model, for AR on iPhone and iPad */
  usdzUrl?: string;
  /** Heading of the answer */
  title?: string;
}

export interface PreviewResult {
  previewUrl: string;
  modelUrl: string;
  title: string;
}

export function buildPreviewUrl({ modelUrl, usdzUrl, title }: PreviewOptions): PreviewResult {
  const usdz = usdzUrl ? `&usdz=${encodeURIComponent(usdzUrl)}` : "";
  return {
    previewUrl: `${PREVIEW_BASE}?url=${encodeURIComponent(modelUrl)}${usdz}`,
    modelUrl,
    title: title || "3D Model Preview",
  };
}

/** What is wrong with the input, or null. The page itself opens https links only. */
export function validatePreviewInput(modelUrl?: string, usdzUrl?: string): string | null {
  if (!modelUrl) {
    return "`modelUrl` is required: the https link to a .glb, .gltf or .3mf file. The page shows a model, not code.";
  }
  if (!modelUrl.startsWith("https://")) return "modelUrl must be an https:// URL.";
  if (!/\.(glb|gltf|3mf)(\?|$)/i.test(modelUrl)) {
    return "modelUrl should point to a .glb, .gltf or .3mf file.";
  }
  if (usdzUrl && !/^https:\/\/.+\.usdz(\?|$)/i.test(usdzUrl)) {
    return "usdzUrl must be an https:// URL to a .usdz file.";
  }
  return null;
}

/**
 * Format the preview result as a rich text response for the MCP tool.
 */
export function formatPreviewResponse({ previewUrl, modelUrl, title }: PreviewResult): string {
  const iPhoneAr = previewUrl.includes("&usdz=")
    ? 'on iPhone and iPad, "View in AR" opens the .usdz'
    : "on iPhone and iPad, AR needs a .usdz of the model: pass `usdzUrl`";
  return [
    `## ${title}`,
    ``,
    `**[Open the 3D model →](${previewUrl})**`,
    ``,
    `- Drag to orbit, Ctrl + scroll or pinch to zoom`,
    `- AR: on Android, "Open in 3D AR Viewer" opens the model in that app, or the app's Play Store page; ${iPhoneAr}`,
    `- On a computer, "View in AR" shows a QR code that opens the same page on a phone`,
    ``,
    `**Link:** ${previewUrl}`,
    ``,
    `**Model:** ${modelUrl}`,
    ``,
    `---`,
    `*Powered by SceneView — 3D & AR for every platform*`,
  ].join("\n");
}

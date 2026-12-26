"use client";
// sceneview-web/react — <ModelViewer>, the viewer of sceneview-web/viewer as a React component.
import { createElement, forwardRef, useEffect, useImperativeHandle, useRef, useState } from "react";

// What create() reads once. A change of any of these rebuilds the viewer.
const CREATE_OPTIONS = ["transparent", "renderMode", "fov", "iblUrl", "iblIntensity", "lightIntensity"];

/** "#RRGGBB", "#RGB" or [r, g, b, a?] (0-1, as displayed) to [r, g, b, a]. */
function toColor(value) {
  if (Array.isArray(value)) return [value[0], value[1], value[2], value[3] ?? 1];
  const hex = /^#([0-9a-f]{6})$/i.exec(String(value).replace(/^#(.)(.)(.)$/, "#$1$1$2$2$3$3"));
  if (!hex) throw new TypeError(`sceneview-web/react: background takes "#RRGGBB" or [r, g, b, a], not ${JSON.stringify(value)}`);
  const bits = parseInt(hex[1], 16);
  return [(bits >> 16) / 255, ((bits >> 8) & 255) / 255, (bits & 255) / 255, 1];
}

export const ModelViewer = forwardRef(function ModelViewer(props, ref) {
  const {
    src, alt = "", autoRotate = true, studio, background, frontYaw,
    loading, error: errorContent, onLoad, onError,
    transparent, renderMode, fov, iblUrl, iblIntensity, lightIntensity,
    className, style, children, ...rest
  } = props;
  const createOptions = { transparent, renderMode, fov, iblUrl, iblIntensity, lightIntensity };

  const host = useRef(null);
  const canvasRef = useRef(null);
  const stagedStudio = useRef(null);
  const studioKey = JSON.stringify(studio ?? null);
  const backgroundKey = JSON.stringify(background ?? null);
  const [viewer, setViewer] = useState(null);
  const [state, setState] = useState({ status: "loading", error: null });
  // The latest callbacks, so that passing a new function does not reload the model.
  const callbacks = useRef({});
  callbacks.current = { onLoad, onError };

  useImperativeHandle(ref, () => viewer, [viewer]);

  function fail(error) {
    setState({ status: "error", error });
    callbacks.current.onError?.(error);
  }

  // One viewer per mount, on a canvas of its own: React StrictMode mounts twice, and a
  // canvas keeps the WebGL context of the viewer that was disposed on it.
  useEffect(() => {
    let disposed = false;
    let instance = null;
    const canvas = document.createElement("canvas");
    // Hidden until the first model is drawn: an empty WebGL canvas is black.
    canvas.style.cssText = "display:block;width:100%;height:100%;opacity:0;transition:opacity .25s";
    canvasRef.current = canvas;
    host.current.append(canvas);
    setState({ status: "loading", error: null });
    const options = Object.fromEntries(Object.entries(createOptions).filter(([, value]) => value !== undefined));
    try {
      if (background != null) options.backgroundColor = toColor(background);
    } catch { /* the background effect reports it */ }
    stagedStudio.current = studioKey;
    import("./index.mjs")
      .then(({ create }) => (disposed ? null : create(canvas, { ...options, studio, autoRotate, fallback: false })))
      .then((created) => {
        if (!created) return;
        if (disposed) created.dispose();
        else setViewer((instance = created));
      })
      .catch((error) => {
        const report = () => { if (!disposed) fail(error); };
        // Vite's dev server drops this file when it finds one more dependency, and then reloads
        // the page: that is still loading, unless no reload comes.
        if (/\/\.vite\//.test(error?.message)) setTimeout(report, 5000);
        else report();
      });
    return () => {
      disposed = true;
      instance?.dispose();
      setViewer(null);
      canvas.remove();
    };
  }, CREATE_OPTIONS.map((name) => createOptions[name]));

  useEffect(() => { viewer?.setAutoRotate(autoRotate); }, [viewer, autoRotate]);

  useEffect(() => {
    // create() staged the studio of the first render; it may have changed while it ran.
    if (!viewer || stagedStudio.current === studioKey) return;
    stagedStudio.current = studioKey;
    viewer.setStudio(studio ?? false);
  }, [viewer, studioKey]);

  useEffect(() => {
    if (!viewer) return;
    try {
      viewer.setBackgroundColor(...(background == null ? [] : toColor(background)));
    } catch (error) {
      // The model is still there: only the color was refused.
      callbacks.current.onError?.(error);
    }
  }, [viewer, backgroundKey]);

  useEffect(() => {
    if (!viewer || !src) return undefined;
    let stale = false;
    setState({ status: "loading", error: null });
    viewer.loadModel(src, frontYaw === undefined ? undefined : { frontYaw })
      .then(() => viewer.whenReady())
      .then(() => {
        if (stale) return;
        canvasRef.current.style.opacity = "1";
        setState({ status: "ready", error: null });
        callbacks.current.onLoad?.(viewer);
      })
      // Aborted: this viewer was replaced, and the next one loads the model.
      .catch((error) => { if (!stale && error?.name !== "AbortError") fail(error); });
    return () => { stale = true; };
  }, [viewer, src, frontYaw]);

  const overlay = state.status === "loading" ? loading
    : state.status === "error" ? (typeof errorContent === "function" ? errorContent(state.error) : errorContent)
    : null;
  return createElement(
    "div",
    { ...rest, className, style: { position: "relative", ...style }, "data-status": state.status },
    createElement("div", { ref: host, role: "img", "aria-label": alt, style: { position: "absolute", inset: 0 } }),
    overlay != null && createElement("div", { role: state.status === "error" ? "alert" : "status", style: { position: "absolute", inset: 0, display: "grid", placeItems: "center", pointerEvents: "none" } }, overlay),
    children
  );
});

export default ModelViewer;

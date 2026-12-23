// TypeScript declarations for `sceneview-web/react`.
import type { ForwardRefExoticComponent, HTMLAttributes, ReactNode, RefAttributes } from "react";
import type { CreateOptions, Rgb, Rgba, SceneView, StudioOptions } from "./index.mjs";

export interface ModelViewerProps
  extends Omit<HTMLAttributes<HTMLDivElement>, "onLoad" | "onError">,
    Pick<CreateOptions, "transparent" | "renderMode" | "fov" | "iblUrl" | "iblIntensity" | "lightIntensity"> {
  /** URL of a glTF or GLB file. A new one replaces the model. */
  src: string;
  /** What the model shows, for screen readers. */
  alt?: string;
  /** Default `true`. */
  autoRotate?: boolean;
  /** Stage the model in a lit photo studio. */
  studio?: boolean | "light" | "dark" | StudioOptions;
  /** `"#RRGGBB"`, `"#RGB"`, or `[r, g, b, a]` as displayed. */
  background?: string | Rgb | Rgba;
  /** Where the front of the model faces, in degrees from +Z. */
  frontYaw?: number;
  /** Shown over the viewer while the model loads. */
  loading?: ReactNode;
  /** Shown over the viewer when it fails. */
  error?: ReactNode | ((error: Error) => ReactNode);
  /** The model is on screen, textures included. */
  onLoad?: (viewer: SceneView) => void;
  onError?: (error: Error) => void;
}

/** The element needs a height. The ref gives the viewer, or `null` until it exists. */
export const ModelViewer: ForwardRefExoticComponent<ModelViewerProps & RefAttributes<SceneView | null>>;
export default ModelViewer;

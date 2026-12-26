/**
 * How the viewer of `widget-file.ts` looks: its style, its markup, its studio and the shading of a
 * part that has no color of its own. What it does with a file is in `widget-file.ts`.
 *
 * The strings are `String.raw`: a backslash reaches the browser as written.
 */

import { OPENABLE_EXTENSIONS } from "./widget-file.js";

export const FILE_CSS = String.raw`
    /* ── SceneView Studio Tokens (DESIGN.md brand-sceneview) ───────────── */
    :root {
      color-scheme: light;
      --sv-surface: #ffffff;
      --sv-surface-elevated: #f6f7fa;
      --sv-on-surface: #111318;
      --sv-on-surface-dim: #4a5262;
      --sv-on-surface-faint: #6c7484;
      --sv-outline-subtle: rgba(17, 19, 24, 0.09);
      --sv-outline-strong: rgba(17, 19, 24, 0.16);
      --sv-chip: #eef1f6;
      --sv-chip-hover: #e2e6ef;
      --sv-link: #1346d1;
      --sv-primary: #1346d1;
      --sv-primary-hover: #0e38ae;
      --sv-on-primary: #ffffff;
      --sv-card: #ffffff;
      --sv-stage: radial-gradient(ellipse 78% 68% at 50% 56%, #f6f8fc 0%, #e4e9f2 60%, #d2dae7 100%);
      --sv-stage-flat: #e4e9f2;
      --sv-grid-dot: rgba(19, 70, 209, 0.11);
      --sv-glass-bg: rgba(255, 255, 255, 0.78);
      --sv-glass-border: rgba(17, 19, 24, 0.10);
      --sv-glass-text: #1b2232;
      --sv-dim-stroke: #1346d1;
      --sv-dim-pill-bg: rgba(255, 255, 255, 0.92);
      --sv-dim-pill-border: rgba(19, 70, 209, 0.24);
      --sv-dim-text: #111827;
      --sv-dim-axis: #1346d1;
      --sv-warn: #9a4d00;
    }
    @media (prefers-color-scheme: dark) {
      :root:not([data-theme="light"]) {
        color-scheme: dark;
        --sv-surface: #14171f;
        --sv-surface-elevated: #191d27;
        --sv-on-surface: #f2f4f8;
        --sv-on-surface-dim: #9fa8b8;
        --sv-on-surface-faint: #7b8496;
        --sv-outline-subtle: rgba(255, 255, 255, 0.09);
        --sv-outline-strong: rgba(255, 255, 255, 0.16);
        --sv-chip: rgba(255, 255, 255, 0.07);
        --sv-chip-hover: rgba(255, 255, 255, 0.12);
        --sv-link: #7d9bff;
        --sv-primary: #7d9bff;
        --sv-primary-hover: #96afff;
        --sv-on-primary: #091229;
        --sv-card: #1d222e;
        --sv-stage: radial-gradient(ellipse 76% 66% at 50% 56%, #182336 0%, #0d121c 58%, #090d14 100%);
        --sv-stage-flat: #0d121c;
        --sv-grid-dot: rgba(125, 155, 255, 0.11);
        --sv-glass-bg: rgba(16, 21, 31, 0.72);
        --sv-glass-border: rgba(255, 255, 255, 0.12);
        --sv-glass-text: #eef2fa;
        --sv-dim-stroke: #8aa6ff;
        --sv-dim-pill-bg: rgba(14, 19, 29, 0.88);
        --sv-dim-pill-border: rgba(125, 155, 255, 0.30);
        --sv-dim-text: #f3f6fc;
        --sv-dim-axis: #7d9bff;
        --sv-warn: #ffd8a8;
      }
    }
    :root[data-theme="dark"] {
      color-scheme: dark;
      --sv-surface: #14171f;
      --sv-surface-elevated: #191d27;
      --sv-on-surface: #f2f4f8;
      --sv-on-surface-dim: #9fa8b8;
      --sv-on-surface-faint: #7b8496;
      --sv-outline-subtle: rgba(255, 255, 255, 0.09);
      --sv-outline-strong: rgba(255, 255, 255, 0.16);
      --sv-chip: rgba(255, 255, 255, 0.07);
      --sv-chip-hover: rgba(255, 255, 255, 0.12);
      --sv-link: #7d9bff;
      --sv-primary: #7d9bff;
      --sv-primary-hover: #96afff;
      --sv-on-primary: #091229;
      --sv-card: #1d222e;
      --sv-stage: radial-gradient(ellipse 76% 66% at 50% 56%, #182336 0%, #0d121c 58%, #090d14 100%);
      --sv-stage-flat: #0d121c;
      --sv-grid-dot: rgba(125, 155, 255, 0.11);
      --sv-glass-bg: rgba(16, 21, 31, 0.72);
      --sv-glass-border: rgba(255, 255, 255, 0.12);
      --sv-glass-text: #eef2fa;
      --sv-dim-stroke: #8aa6ff;
      --sv-dim-pill-bg: rgba(14, 19, 29, 0.88);
      --sv-dim-pill-border: rgba(125, 155, 255, 0.30);
      --sv-dim-text: #f3f6fc;
      --sv-dim-axis: #7d9bff;
      --sv-warn: #ffd8a8;
    }

    /* ── Stage Shell & Insets ──────────────────────────────────────────── */
    #stage {
      display: flex;
      flex-direction: column;
      padding-top: var(--sv-covered-top, 0px);
      padding-bottom: var(--sv-covered-bottom, 0px);
      background: var(--sv-surface);
    }
    #preview { display: contents; }

    /* ── Header ────────────────────────────────────────────────────────── */
    #header {
      order: 1;
      flex: 0 0 auto;
      padding: 10px 16px;
      display: flex;
      align-items: center;
      gap: 10px;
      border-bottom: 1px solid var(--sv-outline-subtle);
      background: var(--sv-surface);
    }
    #heading {
      display: flex;
      align-items: center;
      gap: 8px;
      min-width: 0;
    }
    .sv-mark {
      flex: 0 0 auto;
      color: var(--sv-primary);
      display: block;
    }
    #header strong {
      font-size: 0.92rem;
      font-weight: 600;
      letter-spacing: -0.01em;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    #real-size { display: none !important; }
    #brand {
      font-size: 0.74rem;
      color: var(--sv-on-surface-faint);
      margin-left: auto;
      flex-shrink: 0;
    }
    #brand a {
      color: var(--sv-link);
      font-weight: 600;
      text-decoration: none;
    }
    #brand a:hover { text-decoration: underline; }

    /* ── 3D Stage Canvas ───────────────────────────────────────────────── */
    #canvas-wrap {
      order: 2;
      flex: 1 1 auto;
      min-height: 210px;
      position: relative;
      background: var(--sv-stage);
      overflow: hidden;
    }
    #loader, #placeholder, #error {
      background: var(--sv-stage);
      color: var(--sv-on-surface-dim);
    }
    #loader svg { color: var(--sv-primary); }
    #error { color: #e5484d; }
    :root[data-theme="dark"] #error { color: #ffb4ab; }
    @media (prefers-color-scheme: dark) {
      :root:not([data-theme="light"]) #error { color: #ffb4ab; }
    }

    /* ── SVG Dimension Lines ───────────────────────────────────────────── */
    #dims {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
      pointer-events: none;
      overflow: visible;
    }
    #dims .dim-ext {
      stroke: var(--sv-dim-stroke);
      stroke-opacity: 0.42;
      stroke-width: 1;
      stroke-dasharray: 2.5 3;
    }
    #dims .dim-line {
      stroke: var(--sv-dim-stroke);
      stroke-width: 1.35;
      stroke-linecap: round;
    }
    #dims .dim-tick {
      stroke: var(--sv-dim-stroke);
      stroke-width: 1.35;
      stroke-linecap: round;
    }
    #dims .dim-pill-bg {
      fill: var(--sv-dim-pill-bg);
      stroke: var(--sv-dim-pill-border);
      stroke-width: 1;
    }
    #dims .dim-label {
      text-anchor: middle;
      dominant-baseline: central;
    }
    #dims .dim-axis {
      fill: var(--sv-dim-axis);
      font-size: 10px;
      font-weight: 700;
      letter-spacing: 0.04em;
    }
    #dims .dim-val {
      fill: var(--sv-dim-text);
      font-size: 12px;
      font-weight: 600;
      font-variant-numeric: tabular-nums;
    }

    /* ── Floating Canvas Tools (Dims / Spin / Reset) ───────────────────── */
    #stage-tools {
      position: absolute;
      top: 10px;
      right: 10px;
      z-index: 2;
      display: inline-flex;
      align-items: center;
      gap: 2px;
      padding: 3px;
      border-radius: 9999px;
      background: var(--sv-glass-bg);
      border: 1px solid var(--sv-glass-border);
      backdrop-filter: blur(12px);
      -webkit-backdrop-filter: blur(12px);
      box-shadow: 0 2px 10px rgba(0, 0, 0, 0.08);
    }
    #stage-tools button {
      display: inline-flex;
      align-items: center;
      gap: 5px;
      height: 28px;
      padding: 0 10px;
      border: 0;
      border-radius: 9999px;
      background: transparent;
      color: var(--sv-glass-text);
      font: inherit;
      font-size: 0.72rem;
      font-weight: 600;
      cursor: pointer;
      transition: background-color 0.15s ease, color 0.15s ease;
    }
    #stage-tools button:hover {
      background: var(--sv-chip-hover);
    }
    #stage-tools button[aria-pressed="true"] {
      background: var(--sv-primary);
      color: var(--sv-on-primary);
    }
    #stage-tools button:focus-visible {
      outline: 2px solid var(--sv-link);
      outline-offset: 2px;
    }
    @media (max-width: 479px) {
      #stage-tools button {
        width: 30px;
        padding: 0;
        justify-content: center;
      }
      #stage-tools button span { display: none; }
    }

    /* ── Empty / Drop Picker State ─────────────────────────────────────── */
    #picker {
      position: absolute;
      inset: 0;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 20px;
      color: var(--sv-on-surface);
      background-color: var(--sv-stage-flat);
      background-image:
        radial-gradient(circle at 50% 45%, rgba(19, 70, 209, 0.07) 0%, transparent 62%),
        radial-gradient(var(--sv-grid-dot) 1.1px, transparent 1.1px);
      background-size: 100% 100%, 22px 22px;
      transition: background-color 0.15s ease;
    }
    :root[data-theme="dark"] #picker {
      background-image:
        radial-gradient(circle at 50% 45%, rgba(125, 155, 255, 0.09) 0%, transparent 62%),
        radial-gradient(var(--sv-grid-dot) 1.1px, transparent 1.1px);
    }
    @media (prefers-color-scheme: dark) {
      :root:not([data-theme="light"]) #picker {
        background-image:
          radial-gradient(circle at 50% 45%, rgba(125, 155, 255, 0.09) 0%, transparent 62%),
          radial-gradient(var(--sv-grid-dot) 1.1px, transparent 1.1px);
      }
    }
    .picker-card {
      display: flex;
      flex-direction: column;
      align-items: center;
      text-align: center;
      gap: 11px;
      max-width: 390px;
      width: 100%;
      padding: 24px 22px;
      border-radius: 16px;
      background: var(--sv-glass-bg);
      border: 1px solid var(--sv-glass-border);
      backdrop-filter: blur(14px);
      -webkit-backdrop-filter: blur(14px);
      box-shadow: 0 12px 32px rgba(0, 0, 0, 0.10);
    }
    #picker.over .picker-card {
      border-color: var(--sv-primary);
      box-shadow: 0 0 0 2px var(--sv-primary), 0 14px 36px rgba(0, 0, 0, 0.16);
    }
    .picker-mark { color: var(--sv-on-surface); }
    .picker-card strong {
      font-size: 1.05rem;
      font-weight: 650;
      letter-spacing: -0.015em;
    }
    .picker-formats {
      display: flex;
      flex-wrap: wrap;
      justify-content: center;
      gap: 5px;
    }
    .picker-formats span {
      padding: 2px 7px;
      border-radius: 5px;
      font-size: 0.68rem;
      font-weight: 600;
      letter-spacing: 0.04em;
      background: var(--sv-chip);
      color: var(--sv-on-surface-dim);
      border: 1px solid var(--sv-outline-subtle);
    }
    #picker #pick-note {
      color: var(--sv-warn);
      font-size: 0.78rem;
      line-height: 1.4;
      max-width: 36ch;
    }
    .picker-sub {
      color: var(--sv-on-surface-dim);
      font-size: 0.76rem;
      line-height: 1.42;
      max-width: 36ch;
    }
    .action {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      min-height: 42px;
      padding: 10px 22px;
      margin-top: 2px;
      border: 0;
      border-radius: 9999px;
      background: var(--sv-primary);
      color: var(--sv-on-primary);
      font: inherit;
      font-size: 0.85rem;
      font-weight: 600;
      cursor: pointer;
      box-shadow: 0 2px 10px rgba(19, 70, 209, 0.25);
      transition: transform 0.18s cubic-bezier(0.34, 1.56, 0.64, 1), background-color 0.15s ease;
    }
    .action:hover { background: var(--sv-primary-hover); }
    .action:active { transform: scale(0.97); }
    #pick:focus-visible + label, .action:focus-visible, #facts button:focus-visible, #facts select:focus-visible {
      outline: 2px solid var(--sv-link);
      outline-offset: 2px;
    }
    #pick { position: absolute; width: 1px; height: 1px; opacity: 0; }

    /* ── Inspector Panel (#facts) ──────────────────────────────────────── */
    #facts {
      order: 4;
      flex: 0 0 auto;
      display: flex;
      flex-direction: column;
      gap: 6px;
      padding: 9px 12px;
      font-size: 0.75rem;
      color: var(--sv-on-surface-dim);
      background: var(--sv-surface-elevated);
      border-top: 1px solid var(--sv-outline-subtle);
    }
    .facts-main {
      display: flex;
      flex-direction: column;
      gap: 6px;
    }
    .facts-measure {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 6px 10px;
    }
    #facts strong {
      color: var(--sv-on-surface);
      font-size: 0.94rem;
      font-weight: 650;
      letter-spacing: -0.01em;
      font-variant-numeric: tabular-nums;
      margin-right: auto;
    }
    .unit-switch {
      display: inline-flex;
      padding: 2px;
      border-radius: 8px;
      background: var(--sv-chip);
      border: 1px solid var(--sv-outline-subtle);
      gap: 2px;
    }
    #facts .unit-switch button {
      min-height: 26px;
      padding: 2px 8px;
      border: 0;
      border-radius: 6px;
      background: transparent;
      color: var(--sv-on-surface-dim);
      font: inherit;
      font-size: 0.72rem;
      font-weight: 600;
      cursor: pointer;
    }
    #facts .unit-switch button:hover {
      color: var(--sv-on-surface);
    }
    #facts .unit-switch button[aria-pressed="true"] {
      background: var(--sv-primary);
      color: var(--sv-on-primary);
    }
    #fact-source {
      display: inline-flex;
      align-items: center;
      gap: 5px;
      font-size: 0.72rem;
      color: var(--sv-on-surface-dim);
    }
    #facts select {
      min-height: 28px;
      padding: 2px 8px;
      border-radius: 7px;
      font: inherit;
      font-size: 0.72rem;
      font-weight: 500;
      border: 1px solid var(--sv-outline-strong);
      background: var(--sv-surface);
      color: var(--sv-on-surface);
      cursor: pointer;
    }
    .facts-meta {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 6px 10px;
    }
    #fact-mesh {
      font-size: 0.73rem;
      color: var(--sv-on-surface-dim);
      font-variant-numeric: tabular-nums;
      margin-right: auto;
    }
    .facts-actions {
      display: inline-flex;
      align-items: center;
      gap: 6px;
    }
    .facts-actions button {
      min-height: 28px;
      padding: 3px 10px;
      border-radius: 7px;
      font: inherit;
      font-size: 0.72rem;
      font-weight: 550;
      border: 1px solid var(--sv-outline-strong);
      background: var(--sv-surface);
      color: var(--sv-on-surface);
      cursor: pointer;
      white-space: nowrap;
      transition: background-color 0.14s ease, border-color 0.14s ease;
    }
    .facts-actions button:hover {
      background: var(--sv-chip-hover);
    }
    .facts-notes {
      display: flex;
      flex-direction: column;
      gap: 2px;
      font-size: 0.72rem;
      line-height: 1.38;
      color: var(--sv-on-surface-dim);
    }
    #phone-note a {
      color: var(--sv-link);
      font-weight: 550;
      text-decoration: none;
    }
    #phone-note a:hover { text-decoration: underline; }

    /* ── AR Card (Mobile Inline Pill / Desktop Docked Panel) ───────────── */
    #ar {
      order: 3;
      flex: 0 0 auto;
      padding: 8px 12px;
      background: var(--sv-surface-elevated);
      border-top: 1px solid var(--sv-outline-subtle);
      pointer-events: auto;
    }
    #ar-open {
      min-height: 40px;
      padding: 8px 16px;
      font-size: 0.82rem;
      box-shadow: none;
      white-space: nowrap;
    }
    #ar-open svg { width: 16px; height: 16px; }

    /* ── Footer ────────────────────────────────────────────────────────── */
    #footer {
      order: 5;
      flex: 0 0 auto;
      padding: 5px 12px;
      font-size: 0.68rem;
      color: var(--sv-on-surface-faint);
      background: var(--sv-surface);
      border-top: 1px solid var(--sv-outline-subtle);
      display: flex;
      align-items: center;
      gap: 8px;
    }
    .pill {
      background: var(--sv-chip);
      color: var(--sv-on-surface-dim);
      padding: 2px 7px;
      border-radius: 5px;
      font-size: 0.68rem;
      font-weight: 600;
      white-space: nowrap;
    }
    #hint {
      margin-left: auto;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    @media (max-width: 440px) {
      #stage:not([data-state="empty"]) #hint { display: none; }
    }
    #stage[data-state="empty"] #format,
    #stage[data-state="empty"] #engine {
      display: none;
    }

    /* ── Desktop & Wide Inline Layout (>= 600px) ───────────────────────── */
    @media (min-width: 600px) {
      #stage {
        display: grid;
        grid-template-columns: minmax(0, 1fr) auto;
        grid-template-rows: auto minmax(0, 1fr) auto auto;
      }
      #header {
        grid-column: 1 / -1;
        grid-row: 1;
        padding: 10px 18px;
      }
      #canvas-wrap {
        grid-column: 1 / -1;
        grid-row: 2;
        min-height: 0;
      }
      #stage-tools {
        top: 12px;
        right: 14px;
      }
      #facts {
        grid-column: 1;
        grid-row: 3;
        min-width: 0;
        padding: 11px 18px;
        gap: 6px;
        justify-content: center;
      }
      #stage.no-ar #facts {
        grid-column: 1 / -1;
      }
      #facts strong {
        font-size: 1rem;
        margin-right: 0;
      }
      .facts-measure {
        gap: 6px 12px;
      }
      .facts-meta {
        gap: 6px 12px;
      }
      #fact-mesh {
        margin-right: 0;
      }
      #ar {
        position: static;
        grid-column: 2;
        grid-row: 3;
        padding: 11px 18px 11px 16px;
        background: var(--sv-surface-elevated);
        border-top: 1px solid var(--sv-outline-subtle);
        border-left: 1px solid var(--sv-outline-subtle);
        display: flex;
        align-items: center;
      }
      #ar.wide {
        position: static;
        padding: 11px 18px 11px 16px;
        background: var(--sv-surface-elevated);
      }
      #ar.wide #ar-card, #ar #ar-card {
        width: auto;
        max-width: 300px;
        padding: 0;
        border-radius: 0;
        background: transparent;
        box-shadow: none;
        gap: 12px;
      }
      #ar.wide.has-qr #ar-qr {
        width: 76px;
        height: 76px;
        padding: 5px;
        border-radius: 9px;
        background: #ffffff;
        border: 1px solid rgba(17, 19, 24, 0.08);
        box-shadow: 0 2px 6px rgba(0, 0, 0, 0.08);
      }
      #ar-copy {
        gap: 6px;
        align-items: flex-start;
      }
      #ar-scan {
        gap: 2px;
      }
      #ar-scan strong {
        font-size: 0.79rem;
        line-height: 1.25;
      }
      #ar-scan span {
        font-size: 0.71rem;
        line-height: 1.3;
      }
      #ar.wide #ar-open, #ar #ar-open {
        width: auto;
        min-height: 34px;
        padding: 6px 13px;
        font-size: 0.77rem;
        box-shadow: none;
      }
      #ar.wide:not(.has-qr) .long { display: none; }
      #footer {
        grid-column: 1 / -1;
        grid-row: 4;
        padding: 5px 18px;
      }
    }

    @media (prefers-reduced-motion: reduce) {
      #stage-tools button, .action, .facts-actions button { transition: none; }
    }
`;

/** The small cube before the file's name. */
export const FILE_MARK_SVG = `<svg class="sv-mark" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linejoin="round" aria-hidden="true"><path d="M12 2.5 20.5 7.2v9.6L12 21.5 3.5 16.8V7.2L12 2.5Z M3.5 7.2 12 12l8.5-4.8 M12 12v9.5"/></svg>`;

/** Over the canvas: the dimension lines, the view controls, and the way in when there is no file. */
export const FILE_STAGE_HTML = String.raw`
      <svg id="dims" aria-hidden="true"></svg>
      <div id="stage-tools" role="group" aria-label="View controls" hidden>
        <button type="button" id="toggle-dims" aria-pressed="true" title="Toggle dimensions">
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M3 7v10M21 7v10M3 12h18M7 9v6M12 9v6M17 9v6"/>
          </svg>
          <span>Dims</span>
        </button>
        <button type="button" id="toggle-spin" aria-pressed="false" title="Toggle turntable spin">
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M21 12a9 9 0 1 1-3.1-6.8"/><path d="M21 4v5h-5"/>
          </svg>
          <span>Spin</span>
        </button>
        <button type="button" id="reset-view" title="Reset camera view">
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M4 9V5h4M20 9V5h-4M4 15v4h4M20 15v4h-4"/>
            <path d="M12 8.5 15.5 10.5v4L12 16.5l-3.5-2v-4L12 8.5Z"/>
          </svg>
          <span>Reset</span>
        </button>
      </div>
      <div id="picker" hidden>
        <div class="picker-card">
          <div class="picker-mark" aria-hidden="true">
            <svg width="56" height="56" viewBox="0 0 56 56" fill="none">
              <rect x="4" y="4" width="48" height="48" rx="14" stroke="currentColor" stroke-opacity="0.16" stroke-dasharray="3 3"/>
              <path d="M28 13 41 20.5v15L28 43 15 35.5v-15L28 13Z" stroke="currentColor" stroke-width="1.75" stroke-linejoin="round"/>
              <path d="m15 20.5 13 7.5 13-7.5M28 28v15" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"/>
              <circle cx="28" cy="13" r="2.2" fill="var(--sv-primary)"/>
              <circle cx="41" cy="35.5" r="2.2" fill="var(--sv-primary)"/>
              <circle cx="15" cy="35.5" r="2.2" fill="var(--sv-primary)"/>
            </svg>
          </div>
          <strong>Open a 3D file</strong>
          <p id="pick-note" role="status" hidden></p>
          <div class="picker-formats" aria-hidden="true">
            ${OPENABLE_EXTENSIONS.map((e) => `<span>${e.slice(1).toUpperCase()}</span>`).join("")}
          </div>
          <input id="pick" type="file" accept="${OPENABLE_EXTENSIONS.join(",")}" />
          <label class="action" for="pick">Choose a file</label>
          <p class="picker-sub">Or drop it anywhere here.</p>
        </div>
      </div>`;

/** Below the stage: size, unit, mesh facts and the way to the phone. */
export const FILE_PANEL_HTML = String.raw`
    <div id="facts" hidden>
      <div class="facts-main">
        <div class="facts-measure">
          <strong id="fact-size"></strong>
          <span class="unit-switch" role="group" aria-label="Show lengths in">
            <button type="button" data-unit="mm" aria-pressed="true">mm</button>
            <button type="button" data-unit="cm" aria-pressed="false">cm</button>
            <button type="button" data-unit="in" aria-pressed="false">in</button>
          </span>
          <label id="fact-source" hidden><span>File unit</span>
            <select id="source-unit">
              <option value="mm">millimeters</option>
              <option value="cm">centimeters</option>
              <option value="m">meters</option>
              <option value="in">inches</option>
            </select>
          </label>
        </div>
        <div class="facts-meta">
          <span id="fact-mesh"></span>
          <span class="facts-actions">
            <button type="button" id="open-other">Open another file</button>
            <button type="button" id="save-glb" hidden>Save as GLB</button>
          </span>
        </div>
      </div>
      <div class="facts-notes">
        <span id="fact-note"></span>
        <span id="phone-note"></span>
      </div>
    </div>`;

/** Runs inside the shell's script, after `FILE_JS`. */
export const FILE_LOOK_JS = String.raw`
      function currentTheme() {
        var attr = document.documentElement.getAttribute("data-theme");
        if (attr === "light" || attr === "dark") return attr;
        try {
          if (window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches) return "dark";
        } catch (e) { /* default light */ }
        return "light";
      }

      /** Colors of the file itself are never touched. */
      function hasOwnColors(state) { return !!(state.materialsCount || state.vertexColors); }

      function studioOptions(theme) {
        if (theme === "light") {
          return {
            theme: "light",
            environment: IBL_URL,
            shadow: 0.85,
            reflection: 0.12,
            top: "#C9D1DE",
            horizon: "#DFE4ED",
            floor: "#E9EDF4",
            pool: "#F6F8FC",
          };
        }
        return {
          theme: "dark",
          environment: IBL_URL,
          shadow: 0.9,
          reflection: 0.18,
          top: "#090D14",
          horizon: "#121822",
          floor: "#171F2C",
          pool: "#253147",
        };
      }

      function syncStageState(state) {
        if (state) stageEl.dataset.state = state;
        stageEl.classList.toggle("no-ar", arEl.hidden);
        if (stageTools) stageTools.hidden = !(state === "ready" && file && !pending);
        if (hintEl) {
          hintEl.textContent = state === "empty"
            ? "The file is read here and is not sent to SceneView"
            : "Drag to orbit · Scroll to zoom";
        }
      }

      // Enhance uncolored monochrome meshes (STL, monochrome 3MF/OBJ/PLY) so they stay
      // sculptural against both light and dark studios, and remain sharp with crisp face
      // separation + concave crease shading under the shadowless compatibility renderer.
      function buildStyledGlb(glbBytes, kind, theme) {
        var isFallback = kind === "fallback";
        var isLight = theme === "light";
        var buf = glbBytes.buffer.slice(glbBytes.byteOffset, glbBytes.byteOffset + glbBytes.byteLength);
        if (buf.byteLength < 28) return null;
        var dv = new DataView(buf);
        if (dv.getUint32(0, true) !== 0x46546C67) return null;
        var jsonLen = dv.getUint32(12, true);
        if (20 + jsonLen + 8 > buf.byteLength) return null;
        var jsonText = new TextDecoder("utf-8").decode(new Uint8Array(buf, 20, jsonLen));
        var doc = JSON.parse(jsonText);
        if (!doc.meshes || doc.meshes.length !== 1 || !doc.meshes[0].primitives || doc.meshes[0].primitives.length !== 1) return null;
        var prim = doc.meshes[0].primitives[0];
        if (prim.indices !== undefined || !doc.materials || doc.materials.length !== 1) return null;
        var posAcc = doc.accessors && doc.accessors[prim.attributes.POSITION];
        var normAcc = doc.accessors && doc.accessors[prim.attributes.NORMAL];
        if (!posAcc || !normAcc) return null;
        var posBv = doc.bufferViews && doc.bufferViews[posAcc.bufferView];
        var normBv = doc.bufferViews && doc.bufferViews[normAcc.bufferView];
        if (!posBv || !normBv) return null;
        var binChunkOff = 20 + jsonLen;
        var binLen = dv.getUint32(binChunkOff, true);
        var binStart = binChunkOff + 8;
        if ((binStart + (posBv.byteOffset || 0)) % 4 !== 0 || (binStart + (normBv.byteOffset || 0)) % 4 !== 0) return null;

        var mat = doc.materials[0].pbrMetallicRoughness || (doc.materials[0].pbrMetallicRoughness = {});
        if (isFallback) {
          mat.baseColorFactor = isLight ? [0.36, 0.40, 0.47, 1] : [0.46, 0.50, 0.57, 1];
          mat.metallicFactor = 0.0;
          mat.roughnessFactor = 0.86;
        } else {
          mat.baseColorFactor = isLight ? [0.43, 0.47, 0.54, 1] : [0.70, 0.74, 0.81, 1];
          mat.metallicFactor = 0.08;
          mat.roughnessFactor = 0.50;
        }

        var vertCount = posAcc.count;
        var addColors = isFallback && prim.attributes.COLOR_0 === undefined && vertCount > 0;
        var colorBytes = addColors ? vertCount * 12 : 0;
        var colors = null;

        if (addColors) {
          var pos = new Float32Array(buf, binStart + (posBv.byteOffset || 0), vertCount * 3);
          var norm = new Float32Array(buf, binStart + (normBv.byteOffset || 0), vertCount * 3);
          colors = new Float32Array(vertCount * 3);
          var triCount = Math.floor(vertCount / 3);
          var pMin = posAcc.min || [0, 0, 0];
          var pMax = posAcc.max || [1, 1, 1];
          var spanY = Math.max(1e-6, pMax[1] - pMin[1]);
          var spanMax = Math.max(pMax[0] - pMin[0], spanY, pMax[2] - pMin[2], 1e-6);

          // Concave dihedral crease AO so inner bends (e.g. brackets, folds) stay sculptural.
          var aoVert = null;
          if (triCount <= 160000) {
            var inv = 1e4 / spanMax;
            var vMap = new Map();
            var vIds = new Int32Array(vertCount);
            var nextV = 0;
            for (var i = 0; i < vertCount; i++) {
              var s = i * 3;
              var vk = Math.round(pos[s] * inv) + "," + Math.round(pos[s + 1] * inv) + "," + Math.round(pos[s + 2] * inv);
              var id = vMap.get(vk);
              if (id === undefined) { id = nextV++; vMap.set(vk, id); }
              vIds[i] = id;
            }
            var edgeMap = new Map();
            var conc = new Float32Array(nextV);
            for (var t = 0; t < triCount; t++) {
              var i0 = t * 3, i1 = i0 + 1, i2 = i0 + 2;
              var va = vIds[i0], vb = vIds[i1], vc = vIds[i2];
              var pairs = [[va, vb], [vb, vc], [vc, va]];
              for (var e = 0; e < 3; e++) {
                var u = pairs[e][0], v = pairs[e][1];
                if (u === v) continue;
                if (u > v) { var tmp = u; u = v; v = tmp; }
                var ek = u * 1048576 + v;
                var prev = edgeMap.get(ek);
                if (prev === undefined) {
                  edgeMap.set(ek, t);
                } else if (prev >= 0) {
                  edgeMap.set(ek, -1);
                  var pi0 = prev * 3;
                  var n1x = norm[pi0 * 3], n1y = norm[pi0 * 3 + 1], n1z = norm[pi0 * 3 + 2];
                  var n2x = norm[i0 * 3], n2y = norm[i0 * 3 + 1], n2z = norm[i0 * 3 + 2];
                  var dot = n1x * n2x + n1y * n2y + n1z * n2z;
                  if (dot < 0.995) {
                    var c1x = (pos[pi0 * 3] + pos[(pi0 + 1) * 3] + pos[(pi0 + 2) * 3]) / 3;
                    var c1y = (pos[pi0 * 3 + 1] + pos[(pi0 + 1) * 3 + 1] + pos[(pi0 + 2) * 3 + 1]) / 3;
                    var c1z = (pos[pi0 * 3 + 2] + pos[(pi0 + 1) * 3 + 2] + pos[(pi0 + 2) * 3 + 2]) / 3;
                    var c2x = (pos[i0 * 3] + pos[i1 * 3] + pos[i2 * 3]) / 3;
                    var c2y = (pos[i0 * 3 + 1] + pos[i1 * 3 + 1] + pos[i2 * 3 + 1]) / 3;
                    var c2z = (pos[i0 * 3 + 2] + pos[i1 * 3 + 2] + pos[i2 * 3 + 2]) / 3;
                    var dir = (c2x - c1x) * n1x + (c2y - c1y) * n1y + (c2z - c1z) * n1z;
                    if (dir > 0) {
                      var amt = Math.min(1, (1 - dot) * 0.58);
                      if (amt > conc[u]) conc[u] = amt;
                      if (amt > conc[v]) conc[v] = amt;
                    }
                  }
                }
              }
            }
            aoVert = { vIds: vIds, conc: conc };
          }

          var lx = 0.55, ly = 0.78, lz = 0.28;
          var ln = Math.hypot(lx, ly, lz);
          var kx = lx / ln, ky = ly / ln, kz = lz / ln;
          for (var k = 0; k < vertCount; k++) {
            var o = k * 3;
            var nx = norm[o], ny = norm[o + 1], nz = norm[o + 2];
            var ndl = nx * kx + ny * ky + nz * kz;
            var key = 0.5 + 0.5 * ndl;
            var rim = Math.max(0, -nx * 0.60 + ny * 0.30 - nz * 0.65);
            var yNorm = (pos[o + 1] - pMin[1]) / spanY;
            var groundAo = yNorm < 0.09 ? 0.84 + 0.16 * (yNorm / 0.09) : 1;
            var creaseAo = aoVert ? 1 - 0.42 * aoVert.conc[aoVert.vIds[k]] : 1;
            var shade = (0.44 + 0.56 * key + 0.09 * rim) * groundAo * creaseAo;
            colors[o] = Math.min(1, shade * (0.98 + 0.03 * key));
            colors[o + 1] = Math.min(1, shade);
            colors[o + 2] = Math.min(1, shade * (1.03 - 0.03 * key));
          }

          var oldBinPad = (binLen + 3) & ~3;
          var bvIdx = doc.bufferViews.length;
          doc.bufferViews.push({ buffer: 0, byteOffset: oldBinPad, byteLength: colorBytes, target: 34962 });
          var accIdx = doc.accessors.length;
          doc.accessors.push({ bufferView: bvIdx, componentType: 5126, count: vertCount, type: "VEC3" });
          prim.attributes.COLOR_0 = accIdx;
          doc.buffers[0].byteLength = oldBinPad + colorBytes;
        }

        var oldBinBytes = new Uint8Array(buf, binStart, binLen);
        var newBinLen = addColors ? (((binLen + 3) & ~3) + colorBytes) : ((binLen + 3) & ~3);
        var encodedJson = new TextEncoder().encode(JSON.stringify(doc));
        var newJsonLen = (encodedJson.length + 3) & ~3;
        var total = 12 + 8 + newJsonLen + 8 + newBinLen;
        var out = new Uint8Array(total);
        var odv = new DataView(out.buffer);
        odv.setUint32(0, 0x46546C67, true);
        odv.setUint32(4, 2, true);
        odv.setUint32(8, total, true);
        odv.setUint32(12, newJsonLen, true);
        odv.setUint32(16, 0x4E4F534A, true);
        out.fill(0x20, 20, 20 + newJsonLen);
        out.set(encodedJson, 20);
        var newBinOff = 20 + newJsonLen;
        odv.setUint32(newBinOff, newBinLen, true);
        odv.setUint32(newBinOff + 4, 0x004E4942, true);
        out.set(oldBinBytes, newBinOff + 8);
        if (colors) {
          out.set(new Uint8Array(colors.buffer), newBinOff + 8 + ((binLen + 3) & ~3));
        }
        return out;
      }

      // The shell's own functions, for this view: the studio follows the host's theme, and the part
      // opens at three quarters.
      var origApplyTheme = applyTheme;
      applyTheme = function (theme) {
        var before = currentTheme();
        origApplyTheme(theme);
        var after = currentTheme();
        if (viewer && viewer.setStudio) {
          viewer.setStudio(studio());
        }
        if (before !== after && file && !hasOwnColors(file.state) && !pending) {
          var savedOrbit = viewer && viewer.getCameraOrbit ? viewer.getCameraOrbit() : null;
          if (savedOrbit) file.camera = savedOrbit;
          render({ modelUrl: file.blobUrl, title: file.name, alt: "3D view of " + file.name, autoRotate: false });
        }
      };

      studio = function () { return studioOptions(currentTheme()); };

      var origStartWith = startWith;
      startWith = async function (data, url, signal) {
        var styledUrl = null;
        if (file && file.blobUrl === url && !hasOwnColors(file.state)) {
          try {
            var styled = buildStyledGlb(file.glb, rendererKind, currentTheme());
            if (styled) styledUrl = URL.createObjectURL(new Blob([styled], { type: "model/gltf-binary" }));
          } catch (e) { /* the file's own preview does */ }
        }
        try {
          await origStartWith(data, styledUrl || url, signal);
        } finally {
          if (styledUrl) URL.revokeObjectURL(styledUrl);
        }
      };

      function heroAngleFor(box) {
        if (!box) return 0.44;
        var w = box.max[0] - box.min[0];
        var d = box.max[2] - box.min[2];
        // Deep models (like creatures/vehicles along Z) read better slightly more sideways;
        // square or wide front-facing models (chairs, brackets) open cleanly at ~24 deg.
        return d > w * 1.35 ? 0.62 : 0.42;
      }

      framePreview = function () {
        if (!viewer || interacted) return;
        var fill = canvas.clientWidth > 0 && canvas.clientWidth < 500 ? 0.56 : 0.64;
        if (viewer.frameModel) viewer.frameModel({ fill: fill });
        if (viewer.getCameraOrbit && viewer.setCameraOrbit) {
          var orbit = viewer.getCameraOrbit();
          var box = modelBounds();
          var radius = orbit.radius;
          if (box) {
            var sweep = Math.hypot(box.max[0] - box.min[0], box.max[2] - box.min[2]) / 2;
            var aspect = canvas.clientWidth / Math.max(1, canvas.clientHeight);
            var tangent = fill * Math.tan((orbit.fov || 34) * Math.PI / 360) * aspect;
            radius = Math.max(radius, sweep * Math.sqrt(1 + 1 / (tangent * tangent)));
          }
          viewer.setCameraOrbit({
            angle: heroAngleFor(box),
            radius: radius,
            height: orbit.target[1] + radius * 0.24,
          });
        }
      };

      var origFail = fail;
      fail = function (err) {
        origFail(err);
        syncStageState("error");
      };
`;

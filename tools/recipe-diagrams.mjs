/**
 * Crisp theme-adaptive explanatory SVG diagrams and card thumbnails for
 * recipes without a photo capture (architecture bridges, coordinate pipelines,
 * exposure math, funnels, and Asset -> Filament flows).
 *
 * Uses CSS custom properties from `docs/docs/stylesheets/extra.css` and
 * `design-tokens.css` so every diagram adapts seamlessly to light and dark modes.
 * Never emit blank lines inside returned SVG strings so Python-Markdown keeps
 * the raw HTML block intact.
 */

function wrapDetailSvg(ariaLabel, width, height, body) {
  return `<svg class="sv-diagram" viewBox="0 0 ${width} ${height}" role="img" aria-label="${ariaLabel}" xmlns="http://www.w3.org/2000/svg">${body}</svg>`;
}

function wrapThumbSvg(ariaLabel, body) {
  return `<svg class="sv-diagram sv-diagram--thumb" viewBox="0 0 320 240" role="img" aria-label="${ariaLabel}" xmlns="http://www.w3.org/2000/svg">${body}</svg>`;
}

function arrowPath(dAttr, x2, y2, dx = 1, dy = 0) {
  const a = Math.atan2(dy, dx), l = 7, s = 0.48;
  return `<path d="${dAttr}" stroke="var(--brand-sceneview-text)" stroke-width="1.6" fill="none"/><polygon points="${x2},${y2} ${(x2 - l * Math.cos(a - s)).toFixed(1)},${(y2 - l * Math.sin(a - s)).toFixed(1)} ${(x2 - l * Math.cos(a + s)).toFixed(1)},${(y2 - l * Math.sin(a + s)).toFixed(1)}" fill="var(--brand-sceneview-text)"/>`;
}
function arrowLine(x1, y1, x2, y2) {
  const angle = Math.atan2(y2 - y1, x2 - x1);
  const len = 7;
  const spread = 0.48;
  const p1x = (x2 - len * Math.cos(angle - spread)).toFixed(1);
  const p1y = (y2 - len * Math.sin(angle - spread)).toFixed(1);
  const p2x = (x2 - len * Math.cos(angle + spread)).toFixed(1);
  const p2y = (y2 - len * Math.sin(angle + spread)).toFixed(1);
  return `<line x1="${x1}" y1="${y1}" x2="${x2}" y2="${y2}" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="${x2},${y2} ${p1x},${p1y} ${p2x},${p2y}" fill="var(--brand-sceneview-text)"/>`;
}

const BOX = `rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"`;
const ACCENT_BOX = `rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"`;
const MUTED = `fill="var(--text-dim)" font-size="11.5"`;
const TITLE = `fill="var(--text)" font-size="13" font-weight="600"`;
const KICKER = `fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em"`;
const MONO = `class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5"`;

export const DETAIL_DIAGRAMS = {
  'ar-face': wrapDetailSvg(
    'Front camera feed mapped to a 468-vertex AugmentedFace mesh and region anchors',
    720,
    250,
    [
      `<rect x="20" y="34" width="176" height="182" ${BOX}/>`,
      `<text x="108" y="60" text-anchor="middle" ${KICKER}>FRONT CAMERA</text>`,
      `<ellipse cx="108" cy="122" rx="44" ry="56" fill="var(--page)" stroke="var(--hairline)" stroke-width="1.3"/>`,
      `<path d="M84 114c4-5 12-5 16 0M116 114c4-5 12-5 16 0M94 148c8 7 20 7 28 0" stroke="var(--text-dim)" stroke-width="1.4" fill="none"/>`,
      `<text x="108" y="198" text-anchor="middle" ${MUTED}>FacingDirection.FRONT</text>`,
      arrowLine(196, 125, 246, 125),
      `<rect x="252" y="34" width="212" height="182" ${ACCENT_BOX}/>`,
      `<text x="358" y="60" text-anchor="middle" ${KICKER}>ARCORE FACE MESH</text>`,
      `<ellipse cx="358" cy="122" rx="44" ry="56" fill="none" stroke="var(--brand-sceneview-text)" stroke-width="1.3" stroke-dasharray="4 3"/>`,
      `<path d="M358 66v112M314 122h88M326 86l64 72M390 86l-64 72" stroke="var(--hairline)" stroke-width="1"/>`,
      `<circle cx="332" cy="92" r="3.5" fill="var(--brand-sceneview-text)"/>`,
      `<circle cx="384" cy="92" r="3.5" fill="var(--brand-sceneview-text)"/>`,
      `<circle cx="358" cy="130" r="4" fill="#f59e0b"/>`,
      `<text x="358" y="198" text-anchor="middle" ${MONO}>468 vertices · RegionType</text>`,
      arrowLine(464, 125, 514, 125),
      `<rect x="520" y="34" width="180" height="182" ${BOX}/>`,
      `<text x="610" y="60" text-anchor="middle" ${KICKER}>COMPOSED NODES</text>`,
      `<rect x="540" y="78" width="140" height="36" rx="7" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<text x="610" y="100" text-anchor="middle" ${MONO}>NOSE_TIP -> glasses</text>`,
      `<rect x="540" y="124" width="140" height="36" rx="7" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<text x="610" y="146" text-anchor="middle" ${MONO}>FOREHEAD -> hat/crown</text>`,
      `<text x="610" y="198" text-anchor="middle" ${MUTED}>Auto-tracked per frame</text>`,
    ].join(''),
  ),

  'camera-exposure': wrapDetailSvg(
    'Filament camera exposure controls: aperture, shutter speed, and ISO sensitivity feed tone mapping',
    720,
    240,
    [
      `<rect x="20" y="28" width="210" height="184" ${BOX}/>`,
      `<text x="125" y="54" text-anchor="middle" ${KICKER}>OPTICAL INPUTS</text>`,
      `<text x="38" y="88" ${TITLE}>Aperture</text><text x="212" y="88" text-anchor="end" ${MONO}>f/1.8 – f/16</text>`,
      `<text x="38" y="126" ${TITLE}>Shutter</text><text x="212" y="126" text-anchor="end" ${MONO}>1/1000 – 1/15 s</text>`,
      `<text x="38" y="164" ${TITLE}>Sensitivity</text><text x="212" y="164" text-anchor="end" ${MONO}>ISO 100 – 1600</text>`,
      `<text x="125" y="196" text-anchor="middle" ${MUTED}>Match AR camera feed EV</text>`,
      arrowLine(230, 120, 274, 120),
      `<rect x="280" y="42" width="208" height="156" ${ACCENT_BOX}/>`,
      `<text x="384" y="68" text-anchor="middle" ${KICKER}>FILAMENT CAMERA</text>`,
      `<text x="384" y="102" text-anchor="middle" ${MONO}>camera.setExposure(</text>`,
      `<text x="384" y="120" text-anchor="middle" ${MONO}>  aperture, shutter, iso</text>`,
      `<text x="384" y="138" text-anchor="middle" ${MONO}>)</text>`,
      `<text x="384" y="176" text-anchor="middle" ${MUTED}>ACES tone curve scales IBL + lights</text>`,
      arrowLine(488, 120, 532, 120),
      `<rect x="538" y="28" width="162" height="184" ${BOX}/>`,
      `<text x="619" y="54" text-anchor="middle" ${KICKER}>FRAME RESULT</text>`,
      `<rect x="558" y="74" width="122" height="28" rx="6" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<text x="619" y="92" text-anchor="middle" ${MUTED}>Bright sun · EV 15</text>`,
      `<rect x="558" y="112" width="122" height="28" rx="6" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<text x="619" y="130" text-anchor="middle" ${MUTED}>Indoor room · EV 7</text>`,
      `<rect x="558" y="150" width="122" height="28" rx="6" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<text x="619" y="168" text-anchor="middle" ${MUTED}>Zero clipped whites</text>`,
    ].join(''),
  ),

  'arcore-geospatial-compose': wrapDetailSvg(
    'Geospatial API coordinates localized through VPS into meter-scale ARCore world anchors',
    720,
    240,
    [
      `<rect x="18" y="34" width="166" height="172" ${BOX}/>`,
      `<text x="101" y="60" text-anchor="middle" ${KICKER}>WGS84 COORDS</text>`,
      `<text x="101" y="96" text-anchor="middle" ${MONO}>lat: 37.4220</text>`,
      `<text x="101" y="118" text-anchor="middle" ${MONO}>lon: -122.0841</text>`,
      `<text x="101" y="140" text-anchor="middle" ${MONO}>alt: 18.4 m</text>`,
      `<text x="101" y="182" text-anchor="middle" ${MUTED}>Terrain or rooftop</text>`,
      arrowLine(184, 120, 220, 120),
      `<rect x="226" y="34" width="184" height="172" ${ACCENT_BOX}/>`,
      `<text x="318" y="60" text-anchor="middle" ${KICKER}>EARTH + VPS GATE</text>`,
      `<text x="318" y="96" text-anchor="middle" ${TITLE}>Wait for accuracy</text>`,
      `<text x="318" y="122" text-anchor="middle" ${MONO}>TrackingState.TRACKING</text>`,
      `<text x="318" y="144" text-anchor="middle" ${MONO}>horizontalAcc &lt;= 5.0 m</text>`,
      `<text x="318" y="182" text-anchor="middle" ${MUTED}>Requires Street View VPS coverage</text>`,
      arrowLine(410, 120, 446, 120),
      `<rect x="452" y="34" width="250" height="172" ${BOX}/>`,
      `<text x="577" y="60" text-anchor="middle" ${KICKER}>WORLD ANCHOR</text>`,
      `<text x="577" y="96" text-anchor="middle" ${MONO}>earth.createAnchor(lat, lon, alt, q)</text>`,
      `<text x="577" y="126" text-anchor="middle" ${TITLE}>AnchorNode -&gt; ModelNode</text>`,
      `<text x="577" y="152" text-anchor="middle" ${MUTED}>Locks outdoor 3D signage to buildings</text>`,
      `<text x="577" y="182" text-anchor="middle" ${MUTED}>1 unit in SceneView = 1 meter</text>`,
    ].join(''),
  ),

  'measure-ar-funnel': wrapDetailSvg(
    'Five AR funnel events wired from public ARSceneView callbacks with zero SDK telemetry',
    720,
    240,
    [
      `<rect x="16" y="38" width="122" height="164" ${BOX}/>`,
      `<text x="77" y="64" text-anchor="middle" ${KICKER}>STEP 1</text>`,
      `<text x="77" y="94" text-anchor="middle" ${TITLE}>Session created</text>`,
      `<rect x="34" y="114" width="86" height="8" rx="4" fill="var(--brand-sceneview-text)"/>`,
      `<text x="77" y="146" text-anchor="middle" ${MONO}>onSessionCreated</text>`,
      `<text x="77" y="180" text-anchor="middle" ${MUTED}>ARCore + camera ok</text>`,
      arrowLine(138, 120, 156, 120),
      `<rect x="160" y="38" width="122" height="164" ${BOX}/>`,
      `<text x="221" y="64" text-anchor="middle" ${KICKER}>STEP 2</text>`,
      `<text x="221" y="94" text-anchor="middle" ${TITLE}>Tracking ready</text>`,
      `<rect x="178" y="114" width="66" height="8" rx="4" fill="var(--brand-sceneview-text)"/>`,
      `<text x="221" y="146" text-anchor="middle" ${MONO}>TRACKING frame</text>`,
      `<text x="221" y="180" text-anchor="middle" ${MUTED}>World mapped</text>`,
      arrowLine(282, 120, 300, 120),
      `<rect x="304" y="38" width="122" height="164" ${ACCENT_BOX}/>`,
      `<text x="365" y="64" text-anchor="middle" ${KICKER}>STEP 3</text>`,
      `<text x="365" y="94" text-anchor="middle" ${TITLE}>First placement</text>`,
      `<rect x="322" y="114" width="48" height="8" rx="4" fill="#16a34a"/>`,
      `<text x="365" y="146" text-anchor="middle" ${MONO}>Anchor created</text>`,
      `<text x="365" y="180" text-anchor="middle" ${MUTED}>Core activation</text>`,
      arrowLine(426, 120, 444, 120),
      `<rect x="448" y="38" width="122" height="164" ${BOX}/>`,
      `<text x="509" y="64" text-anchor="middle" ${KICKER}>GUARD A</text>`,
      `<text x="509" y="94" text-anchor="middle" ${TITLE}>Tracking lost</text>`,
      `<rect x="466" y="114" width="38" height="8" rx="4" fill="#f59e0b"/>`,
      `<text x="509" y="146" text-anchor="middle" ${MONO}>FailureChanged</text>`,
      `<text x="509" y="180" text-anchor="middle" ${MUTED}>Light / fast motion</text>`,
      arrowLine(570, 120, 588, 120),
      `<rect x="592" y="38" width="112" height="164" ${BOX}/>`,
      `<text x="648" y="64" text-anchor="middle" ${KICKER}>GUARD B</text>`,
      `<text x="648" y="94" text-anchor="middle" ${TITLE}>Session failed</text>`,
      `<rect x="610" y="114" width="24" height="8" rx="4" fill="#dc2626"/>`,
      `<text x="648" y="146" text-anchor="middle" ${MONO}>onSessionFailure</text>`,
      `<text x="648" y="180" text-anchor="middle" ${MUTED}>Typed reason</text>`,
    ].join(''),
  ),

  'android-mobile-jetpack-xr-bridge': wrapDetailSvg(
    'Shared SceneScope composable rendered inside mobile SceneView, PlacementScene, and experimental Jetpack XR preview',
    720,
    250,
    [
      `<rect x="20" y="52" width="212" height="146" ${ACCENT_BOX}/>`,
      `<text x="126" y="78" text-anchor="middle" ${KICKER}>SHARED SCENESCOPE</text>`,
      `<text x="126" y="108" text-anchor="middle" ${MONO}>InspectionContent()</text>`,
      `<text x="126" y="132" text-anchor="middle" ${MUTED}>ModelNode + scaleToUnits</text>`,
      `<text x="126" y="152" text-anchor="middle" ${MUTED}>reused across runtimes</text>`,
      `<text x="126" y="178" text-anchor="middle" ${MUTED}>Single Kotlin UI tree</text>`,
      arrowPath("M232 100C270 100 282 72 322 72", 322, 72, 1, 0),
      arrowPath("M232 150C270 150 282 178 322 178", 322, 178, 1, 0),
      `<rect x="328" y="24" width="372" height="90" ${BOX}/>`,
      `<text x="348" y="50" ${KICKER}>MOBILE 3D &amp; ARCORE</text>`,
      `<text x="348" y="74" ${TITLE}>SceneView / PlacementScene</text>`,
      `<text x="348" y="96" ${MONO}>SceneView { InspectionContent(modelPath) }</text>`,
      `<rect x="328" y="134" width="372" height="90" ${BOX}/>`,
      `<text x="348" y="160" ${KICKER}>JETPACK XR PREVIEW</text>`,
      `<text x="348" y="184" ${TITLE}>Experimental viewport mapped to XR hand</text>`,
      `<text x="348" y="206" ${MONO}>SceneView { Anchor + InspectionContent }</text>`,
    ].join(''),
  ),

  'blender-pipeline': wrapDetailSvg(
    'Blender to SceneView GLB export pipeline: apply transforms, bake Principled BSDF, export binary glTF 2.0',
    720,
    240,
    [
      `<rect x="18" y="34" width="204" height="172" ${BOX}/>`,
      `<text x="120" y="60" text-anchor="middle" ${KICKER}>1. BLENDER PREP</text>`,
      `<text x="120" y="92" text-anchor="middle" ${TITLE}>1 unit = 1 meter</text>`,
      `<text x="120" y="118" text-anchor="middle" ${MUTED}>Ctrl+A Apply Scale/Rot</text>`,
      `<text x="120" y="140" text-anchor="middle" ${MUTED}>Principled BSDF materials</text>`,
      `<text x="120" y="162" text-anchor="middle" ${MUTED}>Pivot at bottom center (y=0)</text>`,
      arrowLine(222, 120, 258, 120),
      `<rect x="264" y="34" width="204" height="172" ${ACCENT_BOX}/>`,
      `<text x="366" y="60" text-anchor="middle" ${KICKER}>2. EXPORT .GLB</text>`,
      `<text x="366" y="92" text-anchor="middle" ${MONO}>glTF 2.0 Binary (.glb)</text>`,
      `<text x="366" y="118" text-anchor="middle" ${MUTED}>+Y Up enabled</text>`,
      `<text x="366" y="140" text-anchor="middle" ${MUTED}>Embedded PBR textures</text>`,
      `<text x="366" y="162" text-anchor="middle" ${MUTED}>Optional Draco compression</text>`,
      arrowLine(468, 120, 504, 120),
      `<rect x="510" y="34" width="192" height="172" ${BOX}/>`,
      `<text x="606" y="60" text-anchor="middle" ${KICKER}>3. SCENEVIEW</text>`,
      `<text x="606" y="92" text-anchor="middle" ${TITLE}>Same asset across</text>`,
      `<text x="606" y="118" text-anchor="middle" ${MONO}>assets/models/item.glb</text>`,
      `<text x="606" y="142" text-anchor="middle" ${MUTED}>Renders identically in</text>`,
      `<text x="606" y="162" text-anchor="middle" ${MUTED}>Android, Compose &amp; Web</text>`,
    ].join(''),
  ),

  'ar-product-viewer-unity-or-native': wrapDetailSvg(
    'Architecture comparison: native Compose SceneView runs in-process while Unity AR Foundation embeds a separate runtime',
    720,
    240,
    [
      `<rect x="18" y="24" width="330" height="192" ${ACCENT_BOX}/>`,
      `<text x="38" y="50" ${KICKER}>NATIVE COMPOSE + SCENEVIEW</text>`,
      `<text x="38" y="76" ${TITLE}>Single Kotlin UI tree &amp; lifecycle</text>`,
      `<rect x="38" y="94" width="290" height="36" rx="7" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<text x="183" y="116" text-anchor="middle" ${MONO}>AutoPlacementScene { AutoPlacementModel() }</text>`,
      `<text x="38" y="156" ${MUTED}>• Direct Compose state, sheets &amp; nav</text>`,
      `<text x="38" y="178" ${MUTED}>• Zero C# bridge · instant Compose mount</text>`,
      `<text x="38" y="200" ${MUTED}>• Fits cleanly inside an existing Android app</text>`,
      `<rect x="372" y="24" width="330" height="192" ${BOX}/>`,
      `<text x="392" y="50" ${KICKER}>EMBEDDED UNITY AS A LIBRARY</text>`,
      `<text x="392" y="76" ${TITLE}>Two runtimes bridged across JNI</text>`,
      `<rect x="392" y="94" width="290" height="36" rx="7" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<text x="537" y="116" text-anchor="middle" ${MONO}>UnityPlayer -&gt; UnitySendMessage()</text>`,
      `<text x="392" y="156" ${MUTED}>• Separate Activity/runtime initialization</text>`,
      `<text x="392" y="178" ${MUTED}>• Full game engine overhead for 1 model</text>`,
      `<text x="392" y="200" ${MUTED}>• Best only for shared multi-scene games</text>`,
    ].join(''),
  ),
};

export const THUMB_DIAGRAMS = {
  'ar-face': wrapThumbSvg(
    '468-point face mesh tracking diagram',
    [
      `<rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<ellipse cx="160" cy="116" rx="52" ry="66" fill="var(--surface)" stroke="var(--brand-sceneview-text)" stroke-width="1.6" stroke-dasharray="5 3"/>`,
      `<path d="M160 50v132M108 116h104M124 76l72 80M196 76l-72 80" stroke="var(--hairline)" stroke-width="1.1"/>`,
      `<circle cx="132" cy="84" r="4" fill="var(--brand-sceneview-text)"/>`,
      `<circle cx="188" cy="84" r="4" fill="var(--brand-sceneview-text)"/>`,
      `<circle cx="160" cy="124" r="4.5" fill="#f59e0b"/>`,
      `<text x="160" y="205" text-anchor="middle" ${MONO}>468-vertex AugmentedFaceNode</text>`,
    ].join(''),
  ),
  'camera-exposure': wrapThumbSvg(
    'Aperture, shutter speed, and ISO exposure diagram',
    [
      `<rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<rect x="34" y="42" width="108" height="44" ${BOX}/><text x="88" y="69" text-anchor="middle" ${MONO}>f/2.0</text>`,
      `<rect x="34" y="98" width="108" height="44" ${BOX}/><text x="88" y="125" text-anchor="middle" ${MONO}>1/125 s</text>`,
      `<rect x="34" y="154" width="108" height="44" ${BOX}/><text x="88" y="181" text-anchor="middle" ${MONO}>ISO 200</text>`,
      arrowLine(144, 120, 178, 120),
      `<rect x="184" y="64" width="102" height="112" ${ACCENT_BOX}/>`,
      `<text x="235" y="112" text-anchor="middle" ${KICKER}>FILAMENT</text>`,
      `<text x="235" y="132" text-anchor="middle" ${MONO}>setExposure</text>`,
    ].join(''),
  ),
  'arcore-geospatial-compose': wrapThumbSvg(
    'Lat/Lon to VPS geospatial anchor diagram',
    [
      `<rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<rect x="34" y="36" width="252" height="44" ${BOX}/><text x="160" y="63" text-anchor="middle" ${MONO}>lat · lon · alt (WGS84)</text>`,
      arrowLine(160, 80, 160, 104),
      `<rect x="34" y="108" width="252" height="44" ${ACCENT_BOX}/><text x="160" y="135" text-anchor="middle" ${MONO}>Earth + accuracy &lt;= 5 m</text>`,
      arrowLine(160, 152, 160, 176),
      `<text x="160" y="198" text-anchor="middle" ${TITLE}>AnchorNode in meter space</text>`,
    ].join(''),
  ),
  'measure-ar-funnel': wrapThumbSvg(
    'Five-step AR funnel telemetry flow',
    [
      `<rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<rect x="44" y="42" width="232" height="20" rx="5" fill="var(--brand-sceneview-text)" opacity="0.9"/>`,
      `<rect x="44" y="72" width="186" height="20" rx="5" fill="var(--brand-sceneview-text)" opacity="0.72"/>`,
      `<rect x="44" y="102" width="136" height="20" rx="5" fill="#16a34a" opacity="0.85"/>`,
      `<rect x="44" y="132" width="96" height="20" rx="5" fill="#f59e0b" opacity="0.85"/>`,
      `<rect x="44" y="162" width="58" height="20" rx="5" fill="#dc2626" opacity="0.8"/>`,
      `<text x="160" y="206" text-anchor="middle" ${MONO}>Created -&gt; Track -&gt; Placed · Guards</text>`,
    ].join(''),
  ),
  'android-mobile-jetpack-xr-bridge': wrapThumbSvg(
    'Shared SceneScope composable across mobile SceneView and Jetpack XR',
    [
      `<rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<rect x="70" y="34" width="180" height="44" ${ACCENT_BOX}/><text x="160" y="61" text-anchor="middle" ${MONO}>InspectionContent()</text>`,
      arrowLine(126, 78, 88, 122),
      arrowLine(194, 78, 232, 122),
      `<rect x="30" y="128" width="118" height="68" ${BOX}/><text x="89" y="166" text-anchor="middle" ${TITLE}>Mobile Scene</text>`,
      `<rect x="172" y="128" width="118" height="68" ${BOX}/><text x="231" y="166" text-anchor="middle" ${TITLE}>XR Preview</text>`,
    ].join(''),
  ),
  'blender-pipeline': wrapThumbSvg(
    'Blender to binary glTF GLB to SceneView pipeline',
    [
      `<rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<rect x="30" y="76" width="72" height="72" ${BOX}/><text x="66" y="116" text-anchor="middle" ${TITLE}>Blender</text>`,
      arrowLine(102, 112, 122, 112),
      `<rect x="126" y="76" width="68" height="72" ${ACCENT_BOX}/><text x="160" y="116" text-anchor="middle" ${MONO}>.glb</text>`,
      arrowLine(194, 112, 214, 112),
      `<rect x="218" y="76" width="72" height="72" ${BOX}/><text x="254" y="116" text-anchor="middle" ${TITLE}>Scene</text>`,
      `<text x="160" y="188" text-anchor="middle" ${MONO}>Meters · +Y up · Baked PBR</text>`,
    ].join(''),
  ),
  'ar-product-viewer-unity-or-native': wrapThumbSvg(
    'Native Compose SceneView vs embedded Unity runtime diagram',
    [
      `<rect x="16" y="16" width="288" height="208" rx="12" fill="var(--page)" stroke="var(--hairline)"/>`,
      `<rect x="32" y="38" width="120" height="140" ${ACCENT_BOX}/><text x="92" y="64" text-anchor="middle" ${KICKER}>NATIVE</text><text x="92" y="112" text-anchor="middle" ${MONO}>AutoPlacement</text><text x="92" y="152" text-anchor="middle" ${MUTED}>1 runtime</text>`,
      `<rect x="168" y="38" width="120" height="140" ${BOX}/><text x="228" y="64" text-anchor="middle" ${KICKER}>UNITY</text><text x="228" y="112" text-anchor="middle" ${MONO}>JNI bridge</text><text x="228" y="152" text-anchor="middle" ${MUTED}>2 runtimes</text>`,
      `<text x="160" y="204" text-anchor="middle" ${MONO}>Kotlin state vs engine IPC</text>`,
    ].join(''),
  ),
};

#!/usr/bin/env python3
"""
generate-credits.py — generate and gate EVERY CREDITS.md the project ships.

CC-BY 4.0 section 3a requires creator identification to be retained when
sharing the licensed material. `assets/catalog.json` holds the raw attribution
metadata; this script turns it into human-readable Markdown.

Usage:
    python3 .claude/scripts/generate-credits.py            # regenerate
    python3 .claude/scripts/generate-credits.py --check    # CI: exit 1 on drift

Paths resolve from this file, so the working directory does not matter.
`GENERATE_CREDITS_ROOT` overrides the repo root — that is how
`test-generate-credits.sh` drives this script against fixture trees.

──────────────────────────────────────────────────────────────────────────────
Every tracked CREDITS.md, and what this script does with it (#2941)
──────────────────────────────────────────────────────────────────────────────
Before #2941 this script wrote ONE file (`assets/CREDITS.md`) and the gate
checked that one file, while `git ls-files | grep -i CREDITS` returned five.
The copy bundled inside the Play Store APK was two months and six assets
behind, and nothing could have said so. A copy nobody generates and nobody
checks is a copy that drifts in silence — so the full list lives here, and
every entry states its treatment. Adding a CREDITS.md without adding it below
is caught by `test-generate-credits.sh`, which enumerates the tracked files
and fails on any this script does not name.

  assets/CREDITS.md                                GENERATED (full catalog)
  samples/android-demo/src/main/assets/CREDITS.md  GENERATED (bundled scope)
  samples/ios-demo/SceneViewDemo/Resources/BundledCredits.json
                                                   GENERATED (bundled scope, JSON, #3214)
  samples/web-demo/site/credits.json               GENERATED (bundled scope, JSON, #3214)
  website-static/credits.html                      GENERATED REGION (bundled scope, HTML):
                                                   only the part between the
                                                   `BEGIN/END GENERATED CREDITS`
                                                   markers; the page around it
                                                   is hand-written
  assets/audio/CREDITS.md                          SOURCE    (hand-written)
  samples/ios-demo/SceneViewDemo/Audio/CREDITS.md  MIRROR    (of the above)
  samples/web-demo/site/audio/CREDITS.md           MIRROR    (of the above)

Rules for the two GENERATED files:
  - Only emit entries with complete metadata (author + license + sourceUrl).
  - Include CC-BY, CC-BY-SA, CC0, and public-domain-ish licenses.
  - EXCLUDE non-commercial (NC) and no-derivatives (ND) licenses that would
    conflict with downstream commercial distribution — we log them to
    stderr so they can be removed from the catalog or re-sourced.
  - Flag entries with missing required fields so they get fixed upstream.

`--check` regenerates in memory and compares against the committed files
without writing. It is a hard CI gate (`ci.yml` → `build`, step "Check asset
credits"; the `repo-hygiene` job that first ran it was deleted by #3244 and the
gate ran nowhere until #4151): CREDITS.md
is what discharges the attribution clause of every model's license, so a model
added to catalog.json but never credited is a compliance gap, not a cosmetic
one. Deterministic regenerate-and-compare has no false-positive risk, so it
blocks — same class as `tools/generate-gpt-knowledge.js --check`.

Exit code:
  0 — every CREDITS.md generated (or, with --check, already in sync)
  1 — catalog.json not found or unreadable; an unknown argument was passed;
      --check found drift; or a bundled file has no attribution at all
  (never fail on an incomplete CATALOG entry — just report it; DO fail on a
   bundled file nobody has declared, see UNCREDITED below)
"""
from __future__ import annotations

import json
import re
import os
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(os.environ.get("GENERATE_CREDITS_ROOT") or Path(__file__).resolve().parent.parent.parent)
CATALOG = ROOT / "assets" / "catalog.json"
CREDITS = ROOT / "assets" / "CREDITS.md"
# Binary assets kept out of git (fetched by tools/fetch-assets.sh). They are
# bundled whether or not they have been materialised in this working tree.
MANIFEST = ROOT / "assets" / "manifest.json"

# Licenses we are allowed to ship in an open-source project intended for
# commercial distribution (Play Store, App Store, Maven Central).
SAFE_LICENSES = {
    "CC-BY-4.0",
    "CC-BY-3.0",
    "CC-BY-SA-4.0",     # share-alike is acceptable for the SDK since SceneView is Apache 2.0 and assets are a separate work
    "CC0-1.0",
    "CC0",
    "Public Domain",
    "Apache-2.0",       # first-party + Google model bundles, see NON_CATALOG_BUNDLED
}

# Licenses we keep but flag as needing review before commercial release.
UNSAFE_LICENSES = {
    "CC-BY-NC-4.0",
    "CC-BY-NC-3.0",
    "CC-BY-NC-SA-4.0",
    "CC-BY-NC-SA-3.0",
    "CC-BY-ND-4.0",
    "CC-BY-NC-ND-4.0",
}

# ─── Bundled scopes ───────────────────────────────────────────────────────────
# A "bundled scope" is a directory whose entire contents ship inside a store
# artefact, plus the CREDITS.md that travels with them. `assets/CREDITS.md`
# lists all 89 catalogue models; only 19 files reach the APK. Crediting the
# catalogue in the APK would be noise, and crediting nothing is what we had —
# so the APK copy is generated from the files that are actually there.
ANDROID_ASSETS = "samples/android-demo/src/main/assets"

# Prose that is NOT derivable from catalog.json and would be lost the moment
# this file became generated. It is engineering documentation about how the
# bundled binaries were produced, kept verbatim from the hand-written file it
# replaces (#934, #2305).
ANDROID_PREAMBLE = """\
> **Optimization note (#934, #2305).** The bundled GLBs and HDRs are compressed
> for a lean APK while preserving on-device visual quality:
> - **GLB models** — geometry is `KHR_draco_mesh_compression`. Textures are
>   **PNG/JPEG**: Filament's Android prebuilt ships `gltfio` with WebP support
>   compiled out (`isWebpSupported() == false`), so `EXT_texture_webp` textures
>   render untextured on Android (#2305). The models are therefore bundled with
>   PNG/JPEG textures the `gltfio` `StbProvider` decodes natively (Draco geometry
>   is decoded natively too). KTX2/Basis is a worthwhile future optimization to
>   reclaim the size PNG costs vs WebP.
> - **HDR environments** — equirect maps are downsampled 2048×1024 → 1024×512
>   in linear-radiance space (2×2 box average, energy-preserving). The `_2k`
>   suffix is kept as a stable filename only; resolution is now 1K.\
"""

BUNDLED_SCOPES = [
    {
        "id": "android-demo",
        "assets_dir": ANDROID_ASSETS,
        "out": f"{ANDROID_ASSETS}/CREDITS.md",
        "title": "Bundled Asset Credits — SceneView Android demo",
        "artefact": "the Play Store APK",
        "preamble": ANDROID_PREAMBLE,
        # Markdown is documentation travelling with the assets, not an asset:
        # the generated CREDITS.md itself lives here and would otherwise
        # demand a credit line for itself.
        "ignore_suffixes": (".md",),
        "format": "markdown",
        # HD pack (2026-09-29): models the app downloads after install. They are not in
        # the APK, but the app shows them, so their credits travel with it — read from the
        # same manifest the download reads, never copied by hand.
        "hd_manifest": "assets/hd-pack/android.json",
        # Media the app plays from a URL and never stores (#4396). Not in the APK and in no
        # manifest, so the credit is declared here, next to the scope that shows it.
        "streamed": [
            {
                "file": "big_buck_bunny_excerpt_720p.mp4",
                "title": "Big Buck Bunny (excerpt)",
                "author": "Blender Foundation",
                "copyright": "© 2008 Blender Foundation",
                "source": "https://www.bigbuckbunny.org",
                "license": "CC-BY-3.0",
                "bytes": 3318043,
                "note": "16 s cut from the film (1:48–2:04), resized to 1280×720, sound "
                        "removed — played by `TwoDInThreeDDemo` (Media).",
            },
        ],
        # Files the app downloads the first time a feature needs them, then keeps. Not in the
        # APK and in no manifest: the URL, SHA-256 and size live in the code that fetches them.
        "downloaded": [
            {
                "file": "yolox_tiny.tflite",
                "title": "YOLOX-Tiny (COCO object detector, TFLite)",
                "author": "Megvii Inc. (Megvii-BaseDetection/YOLOX)",
                "copyright": "© 2021-2022 Megvii Inc.",
                "source": "https://github.com/Megvii-BaseDetection/YOLOX/releases/tag/0.1.1rc0",
                "license": "Apache-2.0",
                "bytes": 10178328,
                "note": "Converted from the release's `yolox_tiny.onnx` to float16 TFLite with "
                        "onnx2tf 1.29.24 — furniture detector of the 3D Scan replay, fetched on "
                        "its first use (`internal/semantic/SceneModel.kt`).",
            },
        ],
    },
    # ── JSON scopes (#3214) ──────────────────────────────────────────────────
    # The iOS and web demos cannot show a Markdown file to a user, so their
    # credits are a machine-readable JSON rendered by the app at runtime:
    # `CreditsSheet.swift` (About → Credits) and the web demo's Credits tab.
    # Same catalogue, same classification, same gate — a bundled file nobody
    # declared fails here exactly as it does for the APK.
    #
    # `subdirs` restricts the scan to the folders that are actually copied
    # into the artefact: `SceneViewDemo/` also holds Swift sources, xcassets
    # and xcconfig files, `site/` holds index.html and the Kotlin/JS bundle.
    {
        "id": "ios-demo",
        "assets_dir": "samples/ios-demo/SceneViewDemo",
        "subdirs": ("Models", "Environments", "Audio", "Resources", "Videos"),
        "out": "samples/ios-demo/SceneViewDemo/Resources/BundledCredits.json",
        "title": "Bundled Asset Credits — SceneView iOS demo",
        "artefact": "the App Store build",
        "ignore_suffixes": (".md", ".json"),
        "format": "json",
        # The Xcode project also copies files that live outside `assets_dir`
        # (`../android-demo/...` references, #4167): read them from the project
        # itself so a new cross-tree reference cannot ship uncredited.
        "pbxproj": "samples/ios-demo/SceneViewDemo.xcodeproj/project.pbxproj",
    },
    {
        "id": "web-demo",
        "assets_dir": "samples/web-demo/site",
        "subdirs": ("models", "environments", "audio"),
        "out": "samples/web-demo/site/credits.json",
        "title": "Bundled Asset Credits — SceneView web demo",
        "artefact": "the sceneview.dev/web-demo deploy",
        "ignore_suffixes": (".md", ".json"),
        "format": "json",
    },
    # ── Website scope ────────────────────────────────────────────────────────
    # sceneview.dev serves the platform-showcase models from
    # `website-static/models/platforms` (fetched from the assets release, see
    # assets/manifest.json). Until this scope existed the site linked to the
    # repo's full-catalogue CREDITS.md, which did not name 26 of its 35 files.
    # The credits are rendered into the public page itself: `format: html`
    # rewrites only the region between WEBSITE_CREDITS_BEGIN and
    # WEBSITE_CREDITS_END in `out`, so the page chrome stays hand-written and
    # `--check` still fails when the list and the served models disagree.
    # `thumbnails/` holds renders of the models credited on the same card, not
    # separate works, so they are not listed twice.
    {
        "id": "website",
        "assets_dir": "website-static",
        "subdirs": ("models/platforms",),
        "ignore_dirs": ("thumbnails",),
        "out": "website-static/credits.html",
        "title": "3D model credits — sceneview.dev",
        "artefact": "the sceneview.dev website",
        "ignore_suffixes": (".md", ".json"),
        "format": "html",
        "thumbnails": "models/platforms/thumbnails",
    },
]

WEBSITE_CREDITS_BEGIN = (
    "<!-- BEGIN GENERATED CREDITS: rendered from assets/catalog.json by "
    ".claude/scripts/generate-credits.py. Do not edit by hand. -->"
)
WEBSITE_CREDITS_END = "<!-- END GENERATED CREDITS -->"

# ─── Mirrors ──────────────────────────────────────────────────────────────────
# `assets/audio/CREDITS.md` is hand-written on purpose: `bell.wav` is generated
# locally by ffmpeg and is NOT a catalog.json asset, so there is nothing to
# generate it from. It is the SOURCE. The two demo copies are byte-for-byte
# mirrors of it (verified identical on 2026-08-16) and are checked as such —
# that is what stops one of the three being edited alone.
AUDIO_SOURCE = "assets/audio/CREDITS.md"
MIRRORS = {
    AUDIO_SOURCE: [
        "samples/ios-demo/SceneViewDemo/Audio/CREDITS.md",
        "samples/web-demo/site/audio/CREDITS.md",
    ],
}

# ─── Known bundled files with no catalog.json entry ───────────────────────────
# Every one of these is first-party or a permissively-licensed third-party
# bundle, so none belongs in a catalogue of downloaded 3D models — but each one
# ships to a user and therefore needs a line in the CREDITS they receive.
# Declaring them here (rather than staying silent) is what lets the coverage
# check below treat "a bundled file I have never heard of" as an error.
# Keys are basenames, not scope-relative paths: the same `bell.wav` ships as
# `audio/bell.wav` in the APK, `Audio/bell.wav` in the .app and `audio/bell.wav`
# on the web, and one declaration must cover all three (#3214).
NON_CATALOG_BUNDLED = {
    "bell.wav": {
        "name": "bell.wav",
        "author": "SceneView project",
        "license": "CC0-1.0",
        "sourceUrl": "https://creativecommons.org/publicdomain/zero/1.0/",
        "note": "Generated locally with ffmpeg (880 Hz sine, 0.6 s) — see `assets/audio/CREDITS.md`",
    },
    "qrcode.png": {
        "name": "qrcode.png",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "QR-like reference pattern drawn for `ARImageDemo`",
    },
    "sceneview_logo.png": {
        "name": "sceneview_logo.png",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "SceneView brand mark, exported from `branding/exports/logo/logo-1024.png`",
    },
    "sample.mp4": {
        "name": "sample.mp4",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Generated with ffmpeg — 10 s / 1280×720 / H.264 brand animation for `TwoDInThreeDDemo`",
    },
    "sample-session.jsonl": {
        "name": "sample-session.jsonl",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Synthetic room walk in the Rerun bridge wire format — QA fixture of `ARRerunDemo`'s in-app 3D view (#3950)",
    },
    # `ARRerunDemo`'s bundled replay: a real room filmed by the project's own Pixel 9 ARCore
    # recording (the debug-only `ar-recordings/bundled-pixel9-sample.mp4`), path and points
    # reconstructed offline with COLMAP, planes fitted to the points.
    "showcase-session.jsonl": {
        "name": "showcase-session.jsonl",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Replay of a room recorded on a Pixel 9, camera path and points reconstructed with COLMAP — `ARRerunDemo`",
    },
    "showcase-media.bin": {
        "name": "showcase-media.bin",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Camera frames and plane photos (WebP) of the same Pixel 9 recording, packed for `ARRerunDemo`",
    },
    "showcase-manifest.json": {
        "name": "showcase-manifest.json",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Lens, plane textures and media index of `ARRerunDemo`'s replay",
    },
    # Compiled in-repo from `samples/android-demo/src/main/materials/*.mat` by matc (#3538).
    "studio_glass.filamat": {
        "name": "studio_glass.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/studio_glass.mat`",
    },
    "studio_pbr.filamat": {
        "name": "studio_pbr.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/studio_pbr.mat`",
    },
    "matter_soft.filamat": {
        "name": "matter_soft.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/matter_soft.mat`",
    },
    "matter_velvet.filamat": {
        "name": "matter_velvet.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/matter_velvet.mat`",
    },
    "matter_leather.filamat": {
        "name": "matter_leather.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/matter_leather.mat`",
    },
    "matter_floor.filamat": {
        "name": "matter_floor.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/matter_floor.mat`",
    },
    "matter_marble.filamat": {
        "name": "matter_marble.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/matter_marble.mat`",
    },
    "matter_steel.filamat": {
        "name": "matter_steel.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/matter_steel.mat`; "
                "its line hash is hash11 from \"Hash without Sine\", Copyright (c) 2014 David Hoskins, "
                "MIT License (https://www.shadertoy.com/view/4djSRW)",
    },
    "matter_gel.filamat": {
        "name": "matter_gel.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/matter_gel.mat`",
    },
    "cosmos_sprite.filamat": {
        "name": "cosmos_sprite.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/cosmos_sprite.mat` (Cosmos demo, #4152)",
    },
    "cosmos_ribbon.filamat": {
        "name": "cosmos_ribbon.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/cosmos_ribbon.mat` (Cosmos demo, #4152)",
    },
    "cosmos_plasma.filamat": {
        "name": "cosmos_plasma.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/cosmos_plasma.mat` (Cosmos demo, #4152)",
    },
    "cosmos_dust.filamat": {
        "name": "cosmos_dust.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/cosmos_dust.mat` (Cosmos demo, #4152)",
    },
    "cosmos_planet.filamat": {
        "name": "cosmos_planet.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/cosmos_planet.mat` (Cosmos ringed world, #4192)",
    },
    "cosmos_ring.filamat": {
        "name": "cosmos_ring.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/cosmos_ring.mat` (Cosmos ringed world, #4192)",
    },
    "cosmos_spacetime.filamat": {
        "name": "cosmos_spacetime.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/cosmos_spacetime.mat` (Cosmos Spacetime view)",
    },
    "scan_surfel.filamat": {
        "name": "scan_surfel.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/scan_surfel.mat` (3D Scan surfels, #4741)",
    },
    "tray_wood.filamat": {
        "name": "tray_wood.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/tray_wood.mat` (Rolling Balls board)",
    },
    "pool_liner.filamat": {
        "name": "pool_liner.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/pool_liner.mat` (Pool in the garden)",
    },
    "pool_water.filamat": {
        "name": "pool_water.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/pool_water.mat` (Pool in the garden)",
    },
    "pool_coping.filamat": {
        "name": "pool_coping.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/pool_coping.mat` (Pool in the garden)",
    },
    "pool_night_veil.filamat": {
        "name": "pool_night_veil.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/pool_night_veil.mat` (Pool in the garden)",
    },
    "showroom_floor.filamat": {
        "name": "showroom_floor.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/showroom_floor.mat` (Model Viewer showroom floor)",
    },
    "replay_grid.filamat": {
        "name": "replay_grid.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/replay_grid.mat` (3D Scan replay floor grid, #4040)",
    },
    "viewer_grid.filamat": {
        "name": "viewer_grid.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/viewer_grid.mat` (3D viewers' ground grid, #4651)",
    },
    "ar_mesh_tint.filamat": {
        "name": "ar_mesh_tint.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/ar_mesh_tint.mat` (AR overlays that tint the camera image, #4623)",
    },
    "canyon_rock.filamat": {
        "name": "canyon_rock.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/canyon_rock.mat` (Canyon Flight)",
    },
    "canyon_water.filamat": {
        "name": "canyon_water.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/canyon_water.mat` (Canyon Flight)",
    },
    "canyon_gate.filamat": {
        "name": "canyon_gate.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/canyon_gate.mat` (Canyon Flight)",
    },
    "canyon_foliage.filamat": {
        "name": "canyon_foliage.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/canyon_foliage.mat` (Canyon Flight)",
    },
    "canyon_mote.filamat": {
        "name": "canyon_mote.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/canyon_mote.mat` (Canyon Flight)",
    },
    "canyon_beam.filamat": {
        "name": "canyon_beam.filamat",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Compiled from `samples/android-demo/src/main/materials/canyon_beam.mat` (Canyon Flight)",
    },
    "canyon_rock_strata.png": {
        "name": "canyon_rock_strata.png",
        "author": "SceneView project",
        "license": "CC0-1.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/tools/bake_canyon_textures.py",
        "note": "Procedural Navajo sandstone stratigraphy baked with Blender for `CameraPathDemo`",
    },
    "canyon_rock_detail.png": {
        "name": "canyon_rock_detail.png",
        "author": "SceneView project",
        "license": "CC0-1.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/tools/bake_canyon_textures.py",
        "note": "Procedural fractured sandstone normal, cavity AO, and roughness map baked with Blender for `CameraPathDemo`",
    },
    "canyon_shore_pebbles.png": {
        "name": "canyon_shore_pebbles.png",
        "author": "SceneView project",
        "license": "CC0-1.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/tools/bake_canyon_textures.py",
        "note": "Procedural river cobble, gravel, and sand normal/AO map baked with Blender for `CameraPathDemo`",
    },
    # Hand-authored 1 kB 3MF fixtures for the web /open page (#3512).
    "printed-icosahedron.3mf": {
        "name": "printed-icosahedron.3mf",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Authored in-repo as a 3MF sample for the web `/open` page",
    },
    "two-colour-cube.3mf": {
        "name": "two-colour-cube.3mf",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Authored in-repo as a 3MF sample for the web `/open` page",
    },
    "raccoon_family.spz": {
        "name": "Raccoon family (SPZ sample capture)",
        "author": "Niantic Labs",
        "license": "MIT",
        "licenseUrl": "https://github.com/nianticlabs/spz/blob/main/LICENSE",
        "sourceUrl": "https://github.com/nianticlabs/spz/blob/main/samples/racoonfamily.spz",
        "note": "Real phone capture shipped with the SPZ format; cropped to the subject "
        "(932 560 → 233 808 splats) by `tools/crop-spz.py` for `SplatPreviewDemo`",
    },
    "rainbow_sphere.ply": {
        "name": "rainbow_sphere.ply",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Generated procedurally by `tools/generate-splat-sphere.py`",
    },
    "pose_landmarker_lite.task": {
        "name": "MediaPipe Pose Landmarker (lite)",
        "author": "Google LLC",
        "license": "Apache-2.0",
        "sourceUrl": "https://ai.google.dev/edge/mediapipe/solutions/vision/pose_landmarker",
        "note": "On-device pose model bundle used by `ARBodyTrackerDemo`",
    },
    "night_circuit.glb": {
        "name": "Night circuit (Khronos Car Concept on a SceneView set)",
        "author": "Darmstadt Graphics Group GmbH (Eric Chadwick); set by SceneView",
        "license": "CC-BY-4.0",
        "licenseUrl": "https://creativecommons.org/licenses/by/4.0/",
        "sourceUrl": "https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/CarConcept",
        "note": "The Car Concept on the night circuit built by `tools/scenes/circuit/build.sh`, "
        "the android-demo home hero (#3948)",
    },
    "circuit_ibl.ktx": {
        "name": "Night circuit environment",
        "author": "SceneView project",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/sceneview/sceneview/blob/main/LICENSE",
        "note": "Rendered from the night circuit's set description and prefiltered with cmgen",
    },
    "neutral_ibl.ktx": {
        "name": "Neutral IBL (Filament default environment)",
        "author": "Google LLC — Filament",
        "license": "Apache-2.0",
        "sourceUrl": "https://github.com/google/filament/tree/main/third_party/environments",
        "note": "Prefiltered KTX environment shipped with Filament, used by the web demo as its default lighting",
    },
    "studio_showroom_dark_2k.hdr": {
        "name": "Studio showroom, dark (synthetic photo studio)",
        "author": "SceneView project",
        "license": "CC0-1.0",
        "licenseUrl": "https://creativecommons.org/publicdomain/zero/1.0/",
        "sourceUrl": "https://github.com/sceneview/sceneview/tree/main/tools/scenes/studio",
        "note": "Generated deterministically by `tools/scenes/studio/build-hdr.mjs` (variant `dark`): "
        "a charcoal room with an overhead softbox and strip lights, no photographic source",
    },
    "studio_showroom_light_2k.hdr": {
        "name": "Studio showroom, light (synthetic photo studio)",
        "author": "SceneView project",
        "license": "CC0-1.0",
        "licenseUrl": "https://creativecommons.org/publicdomain/zero/1.0/",
        "sourceUrl": "https://github.com/sceneview/sceneview/tree/main/tools/scenes/studio",
        "note": "Generated deterministically by `tools/scenes/studio/build-hdr.mjs` (variant `light`): "
        "a white cyclorama with an overhead softbox and strip lights, no photographic source",
    },
}

# ─── Blanket source licenses ──────────────────────────────────────────────────
# Some sources license their whole library uniformly and publish that on one
# page. Six of the eight `environments` entries in catalog.json carry no
# per-asset author/license, and inventing one would be worse than omitting it —
# so a bundled asset from such a source is credited under the source's OWN
# published blanket license, linked, with the per-asset author shown when the
# catalogue happens to know it. This asserts nothing the source does not.
SOURCE_BLANKET_LICENSE = {
    "polyhaven": {
        "license": "CC0-1.0",
        "licenseUrl": "https://polyhaven.com/license",
        "siteUrl": "https://polyhaven.com",
        "label": "Poly Haven",
    },
}

# ─── Scopes that used to be missing ──────────────────────────────────────────
# Until #3214 the iOS and web demos shipped 31 and 12 catalogue assets with no
# bundled-model credits at all (only the audio mirror above). They are now the
# two JSON scopes in BUNDLED_SCOPES: the iOS copy is in the Xcode Resources
# build phase and rendered by `CreditsSheet.swift`; the web copy sits next to
# `site/index.html` and feeds the Credits tab.


def repo_relative(p: Path) -> str:
    return p.relative_to(ROOT).as_posix()


def load_catalog() -> list[dict]:
    if not CATALOG.exists():
        print(f"error: {CATALOG} not found", file=sys.stderr)
        sys.exit(1)
    data = json.loads(CATALOG.read_text(encoding="utf-8"))
    if isinstance(data, list):
        return data
    if isinstance(data, dict) and "models" in data:
        # Credit both 3D models and HDR environments. Environments only
        # surface in CREDITS.md once they carry full attribution metadata
        # (author + license + sourceUrl) — bare entries are reported under
        # "Missing metadata", same as incomplete models.
        return list(data["models"]) + list(data.get("environments", []))
    print(f"error: {CATALOG} has unexpected top-level structure", file=sys.stderr)
    sys.exit(1)


def catalog_by_basename() -> dict[str, dict]:
    """Index every catalog entry by the basename of each file it declares.

    Models declare files under `formats.<fmt>.file`; environments under `file`.
    A bundled binary is matched to its catalog entry by basename because the
    catalogue path (`models/glb/foo.glb`) and the bundled path
    (`models/foo.glb`) differ by layout, not by asset.
    """
    if not CATALOG.exists():
        return {}
    data = json.loads(CATALOG.read_text(encoding="utf-8"))
    if isinstance(data, list):
        models, envs = data, []
    else:
        models, envs = list(data.get("models", [])), list(data.get("environments", []))
    index: dict[str, dict] = {}
    for m in models:
        for fmt in (m.get("formats") or {}).values():
            f = (fmt or {}).get("file")
            if f:
                index.setdefault(Path(f).name, m)
    # `shippedAs` names the other basenames the same asset is served under —
    # the website's `models/platforms/AntiqueCamera.glb` is the catalogue's
    # `khronos_antique_camera.glb`. Declared per entry rather than guessed from
    # the file name, and indexed after every `formats` file so an alias never
    # shadows a real catalogue file.
    for m in models:
        for alias in m.get("shippedAs") or ():
            index.setdefault(Path(alias).name, m)
    for e in envs:
        f = e.get("file")
        if f:
            index.setdefault(Path(f).name, e)
            # The iOS demo bundles the same Poly Haven maps under their
            # catalogue id (`studio.hdr`), without the `_2k` resolution
            # suffix the catalogue file carries (`studio_2k.hdr`) — #3214.
            if e.get("id"):
                index.setdefault(f"{e['id']}{Path(f).suffix}", e)
    return index


def license_url(lic: str) -> str:
    table = {
        "CC-BY-4.0": "https://creativecommons.org/licenses/by/4.0/",
        "CC-BY-3.0": "https://creativecommons.org/licenses/by/3.0/",
        "CC-BY-SA-4.0": "https://creativecommons.org/licenses/by-sa/4.0/",
        "CC0-1.0": "https://creativecommons.org/publicdomain/zero/1.0/",
        "CC0": "https://creativecommons.org/publicdomain/zero/1.0/",
        "CC-BY-NC-4.0": "https://creativecommons.org/licenses/by-nc/4.0/",
        "CC-BY-NC-SA-4.0": "https://creativecommons.org/licenses/by-nc-sa/4.0/",
        "Apache-2.0": "https://www.apache.org/licenses/LICENSE-2.0",
        "SCEA Shared Source License": "https://github.com/KhronosGroup/glTF-Sample-Assets/blob/main/LICENSES/SCEA.txt",
        # HD pack (2026-09-29): NASA 3D Resources models are not copyrighted, but NASA's media
        # guidelines forbid logos and any implied endorsement — the licence string says both.
        "NASA Media Usage Guidelines (no endorsement implied; insignia removed)":
            "https://www.nasa.gov/nasa-brand-center/images-and-media/",
    }
    return table.get(lic, "")


def credit_note(entry: dict, rel: str) -> str:
    """What to say about the bundled file `rel`: the entry's `note`, then the `changes` made to its format.

    A model can ship as a modified GLB and as an untouched USDZ, and CC-BY asks to name the modified one:
    `formats.<fmt>.changes` is shown with the files of that format only.
    """
    fmt = (entry.get("formats") or {}).get(Path(rel).suffix.lower().lstrip(".")) or {}
    return " ".join(text.strip() for text in (entry.get("note"), fmt.get("changes")) if text)


def group_by_source(entries: list[dict]) -> dict[str, list[dict]]:
    groups = defaultdict(list)
    for e in entries:
        key = e.get("source", "other").lower()
        groups[key].append(e)
    return groups


def format_entry(m: dict) -> str:
    name = m.get("name") or m.get("id") or "(unnamed)"
    author = m.get("author", "").strip()
    lic = m.get("license", "").strip()
    lic_link = (m.get("licenseUrl") or "").strip() or license_url(lic)
    src = m.get("sourceUrl", "").strip()
    lic_md = f"[{lic}]({lic_link})" if lic_link else lic
    return f"- **[{name}]({src})** by {author} — {lic_md}"


def human_size(num_bytes: int) -> str:
    """Deterministic, decimal size string. Pure function of the byte count, so
    re-compressing a bundled binary forces a CREDITS regeneration — which is
    the point: the shipped file describes what actually shipped."""
    if num_bytes < 1_000_000:
        return f"{round(num_bytes / 1000)} KB"
    return f"{num_bytes / 1_000_000:.1f} MB"


def render_catalog_credits(models: list[dict]) -> str:
    """`assets/CREDITS.md` — the whole catalogue, unchanged since #2947."""
    complete = []
    incomplete = []
    unsafe = []
    for m in models:
        author = (m.get("author") or "").strip()
        lic = (m.get("license") or "").strip()
        src = (m.get("sourceUrl") or "").strip()
        name = (m.get("name") or m.get("id") or "").strip()
        if not (author and lic and src and name):
            incomplete.append(m)
            continue
        if lic in UNSAFE_LICENSES:
            unsafe.append(m)
            continue
        if lic not in SAFE_LICENSES:
            incomplete.append(m)
            continue
        complete.append(m)

    # Sort alphabetically by name within each group
    complete.sort(key=lambda m: (m.get("name") or "").lower())

    lines: list[str] = []
    lines.append("# 3D Asset Credits")
    lines.append("")
    lines.append("SceneView's sample apps, documentation and website use a catalogue of")
    lines.append("3D models authored by third parties and distributed under open licenses. This")
    lines.append("file lists every model that ships with a public release of the repository, in")
    lines.append("compliance with the attribution clause of each license.")
    lines.append("")
    lines.append("SceneView itself is Apache 2.0. The models listed here are NOT covered by that")
    lines.append("license — each model keeps the license granted by its original author.")
    lines.append("")
    lines.append("Source of truth: [`assets/catalog.json`](catalog.json). This file is generated")
    lines.append("by [`.claude/scripts/generate-credits.py`](../.claude/scripts/generate-credits.py).")
    lines.append("Re-run the script after any catalog edit to keep both files in sync.")
    lines.append("")
    lines.append(f"Total models: **{len(complete)}** (plus {len(incomplete)} pending metadata, {len(unsafe)} pending license review).")
    lines.append("")
    lines.append("---")
    lines.append("")

    # Group by source
    groups = group_by_source(complete)
    order = ["sketchfab", "khronos", "polyhaven", "ambientcg", "other"]
    for key in order + [k for k in groups if k not in order]:
        items = groups.get(key)
        if not items:
            continue
        heading = {
            "sketchfab": "Sketchfab",
            "khronos": "Khronos glTF Sample Assets",
            "polyhaven": "Poly Haven",
            "ambientcg": "AmbientCG",
            "other": "Other sources",
        }.get(key, key.title())
        lines.append(f"## {heading}")
        lines.append("")
        for m in items:
            lines.append(format_entry(m))
        lines.append("")

    if unsafe:
        lines.append("---")
        lines.append("")
        lines.append("## Non-commercial licenses (pending review)")
        lines.append("")
        lines.append("The following models use a non-commercial license. They are kept in the")
        lines.append("catalogue for reference but should NOT be bundled in any release that ships")
        lines.append("via an app store, since app store distribution may be considered commercial.")
        lines.append("Replace or remove before the next store publication:")
        lines.append("")
        for m in unsafe:
            lines.append(format_entry(m))
        lines.append("")

    if incomplete:
        lines.append("---")
        lines.append("")
        lines.append(f"## Missing metadata ({len(incomplete)} entries)")
        lines.append("")
        lines.append("These entries in `catalog.json` lack at least one of `author`, `license`,")
        lines.append("`sourceUrl`, or use a license this script does not recognise. Fill in the")
        lines.append("missing fields so they can be credited properly:")
        lines.append("")
        for m in incomplete:
            mid = m.get("id", "?")
            gaps = []
            for f in ("name", "author", "license", "sourceUrl"):
                if not (m.get(f) or "").strip():
                    gaps.append(f)
            lic = (m.get("license") or "").strip()
            if lic and lic not in SAFE_LICENSES and lic not in UNSAFE_LICENSES:
                gaps.append(f"license `{lic}` unrecognised")
            lines.append(f"- `{mid}` — missing: {', '.join(gaps) or 'unknown'}")
        lines.append("")

    return "\n".join(lines) + "\n", len(complete), len(incomplete), len(unsafe)


def manifest_sizes() -> dict[str, int]:
    """Repo-relative path -> size of every file in assets/manifest.json."""
    if not MANIFEST.exists():
        return {}
    with open(MANIFEST) as f:
        return {e["path"]: e["size"] for e in json.load(f).get("files", [])}


_PBX_FILE_REF = re.compile(
    r"^\s*(?P<id>[0-9A-F]{24,32}) /\*[^*]*\*/ = \{isa = PBXFileReference;(?P<body>[^\n]*)\};\s*$",
    re.M,
)
_PBX_RESOURCE = re.compile(r"/\* [^*]* in Resources \*/ = \{isa = PBXBuildFile; fileRef = (?P<ref>[0-9A-F]{24,32})")


def pbxproj_external_resources(scope: dict) -> dict[Path, str]:
    """Files the Xcode project copies into the app from outside `assets_dir`.

    Only `sourceTree = SOURCE_ROOT` references in the Resources phase whose
    path leaves the assets folder count (the `../android-demo/...` ones). A
    folder reference ships its whole tree. Returns absolute path -> the path
    the file has inside the app bundle (what the credits list shows).
    """
    rel_proj = scope.get("pbxproj")
    if not rel_proj:
        return {}
    proj = ROOT / rel_proj
    if not proj.is_file():
        return {}
    text = proj.read_text()
    in_resources = {m.group("ref") for m in _PBX_RESOURCE.finditer(text)}
    source_root = proj.parent.parent
    base = ROOT / scope["assets_dir"]
    fetched = {ROOT / rel for rel in manifest_sizes()}
    out: dict[Path, str] = {}
    for m in _PBX_FILE_REF.finditer(text):
        if m.group("id") not in in_resources:
            continue
        body = m.group("body")
        path_m = re.search(r"\bpath = (?P<p>\"[^\"]*\"|[^;]+);", body)
        if not path_m or "sourceTree = SOURCE_ROOT" not in body:
            continue
        # normpath, not resolve(): paths stay in the same form as ROOT, which
        # the manifest lookup and relative_to(ROOT) below depend on.
        target = Path(os.path.normpath(source_root / path_m.group("p").strip('"')))
        if base == target or base in target.parents:
            continue
        name = target.name
        if "lastKnownFileType = folder" in body or target.is_dir():
            # A folder reference ships whatever is under it, including files only
            # fetched by tools/fetch-assets.sh and not yet on this checkout's disk.
            on_disk = {q for q in target.rglob("*") if q.is_file()} if target.is_dir() else set()
            for q in sorted(on_disk | {q for q in fetched if target in q.parents}):
                out[q] = f"{name}/{q.relative_to(target).as_posix()}"
        elif target.is_file() or target in fetched:
            out[target] = name
    return out


def bundle_rel(scope: dict, p: Path) -> str:
    """Path of a bundled file as the credits list shows it."""
    base = ROOT / scope["assets_dir"]
    try:
        return p.relative_to(base).as_posix()
    except ValueError:
        pass
    served = {ROOT / src: rel for rel, src in scope.get("served", {}).items()}
    if p in served:
        return served[p]
    return pbxproj_external_resources(scope)[p]


def scan_bundled(scope: dict) -> list[Path]:
    """Every file that ships inside the scope's artefact, sorted.

    Dot-prefixed files and directories are skipped. That is not tidiness: on
    macOS the Finder drops a `.DS_Store` into any folder it displays, it is
    gitignored so CI never sees it, and without this the gate would go red on
    a developer's machine over a file that cannot reach the APK — a false red
    nobody could reproduce in CI.
    """
    base = ROOT / scope["assets_dir"]
    if not base.is_dir():
        return []
    roots = [base / d for d in scope.get("subdirs", ())] or [base]
    out_abs = ROOT / scope["out"]
    out: list[Path] = []
    on_disk = {q for r in roots if r.is_dir() for q in r.rglob("*") if q.is_file()}
    # A file listed in assets/manifest.json ships in the artefact even when this
    # checkout has not run tools/fetch-assets.sh yet: credit it all the same, so
    # the generated files never depend on the state of the working tree.
    fetched = {ROOT / rel for rel in manifest_sizes()}
    in_roots = {p for p in fetched if any(r in p.parents for r in roots)}
    for p in sorted(on_disk | in_roots):
        rel = p.relative_to(base).as_posix()
        if any(part.startswith(".") for part in rel.split("/")):
            continue
        if any(part in scope.get("ignore_dirs", ()) for part in rel.split("/")[:-1]):
            continue
        if p == out_abs:
            continue
        if p.suffix in scope["ignore_suffixes"]:
            continue
        out.append(p)
    for src in scope.get("served", {}).values():
        if (ROOT / src).is_file() or src in manifest_sizes():
            out.append(ROOT / src)
    for p, rel in pbxproj_external_resources(scope).items():
        if any(part.startswith(".") for part in rel.split("/")):
            continue
        if p.suffix in scope["ignore_suffixes"]:
            continue
        out.append(p)
    return out


def classify_bundled(scope: dict, index: dict[str, dict]) -> tuple[list, list, list]:
    """Split the bundled files into (credited, blanket, uncredited).

    credited   — a catalog entry (or NON_CATALOG_BUNDLED declaration) with a
                 full author + license + sourceUrl triple
    blanket    — a catalog entry from a source with a published blanket license
                 but no per-asset license of its own
    uncredited — nothing anywhere describes this file. This is the class the
                 gate exists to make impossible; it is an error, not a note.
    """
    base = ROOT / scope["assets_dir"]
    credited: list[tuple[str, dict, int]] = []
    blanket: list[tuple[str, dict, int]] = []
    uncredited: list[str] = []
    for p in scan_bundled(scope):
        rel = bundle_rel(scope, p)
        size = p.stat().st_size if p.is_file() else manifest_sizes()[p.relative_to(ROOT).as_posix()]
        declared = NON_CATALOG_BUNDLED.get(p.name)
        if declared is not None:
            credited.append((rel, declared, size))
            continue
        entry = index.get(p.name)
        if entry is None:
            uncredited.append(rel)
            continue
        lic = (entry.get("license") or "").strip()
        author = (entry.get("author") or "").strip()
        src = (entry.get("sourceUrl") or "").strip()
        if lic and author and src:
            credited.append((rel, entry, size))
            continue
        source = (entry.get("source") or "").lower()
        if source in SOURCE_BLANKET_LICENSE:
            blanket.append((rel, entry, size))
            continue
        uncredited.append(rel)
    return credited, blanket, uncredited


def _kind(rel: str) -> str:
    suffix = Path(rel).suffix.lower()
    if suffix in (".glb", ".gltf", ".usdz", ".ply"):
        return "3D models"
    if suffix in (".hdr", ".exr", ".ktx"):
        return "HDR environments"
    return "Other bundled assets"


KIND_ORDER = ["3D models", "HDR environments", "Other bundled assets"]


def render_bundled_credits(scope: dict, index: dict[str, dict]) -> tuple[str, list[str]]:
    credited, blanket, uncredited = classify_bundled(scope, index)
    out_rel = scope["out"]
    depth = out_rel.count("/")
    to_root = "../" * depth

    lines: list[str] = []
    lines.append(f"# {scope['title']}")
    lines.append("")
    lines.append(f"Every asset bundled in {scope['artefact']} is listed below with its author,")
    lines.append("license and original source, in compliance with the attribution clause of each")
    lines.append("license (CC-BY 4.0 §3a in particular).")
    lines.append("")
    lines.append("SceneView itself is Apache 2.0. Third-party assets listed here are NOT covered")
    lines.append("by that license — each keeps the license granted by its original author.")
    lines.append("")
    lines.append("<!-- GENERATED FILE — DO NOT EDIT BY HAND. -->")
    lines.append(f"Generated from [`assets/catalog.json`]({to_root}assets/catalog.json) and the")
    lines.append(f"contents of `{scope['assets_dir']}` by")
    lines.append(f"[`.claude/scripts/generate-credits.py`]({to_root}.claude/scripts/generate-credits.py).")
    lines.append("Re-run that script after adding, removing or re-compressing a bundled asset;")
    lines.append("`ci.yml` → `build` (step \"Check asset credits\") fails if this file and the")
    lines.append("assets disagree.")
    lines.append("")
    total = len(credited) + len(blanket)
    lines.append(f"Assets bundled: **{total}**.")
    lines.append("")
    if scope.get("preamble"):
        lines.append(scope["preamble"])
        lines.append("")
    lines.append("---")
    lines.append("")

    by_kind: dict[str, list] = defaultdict(list)
    for rel, entry, size in credited:
        by_kind[_kind(rel)].append((rel, entry, size))

    for kind in KIND_ORDER:
        items = sorted(by_kind.get(kind, []), key=lambda t: t[0])
        if not items:
            continue
        lines.append(f"## {kind}")
        lines.append("")
        for rel, entry, size in items:
            name = entry.get("name") or entry.get("id") or Path(rel).name
            author = (entry.get("author") or "").strip()
            lic = (entry.get("license") or "").strip()
            src = (entry.get("sourceUrl") or "").strip()
            lic_link = (entry.get("licenseUrl") or "").strip() or license_url(lic)
            lic_md = f"[{lic}]({lic_link})" if lic_link else lic
            title = f"[{name}]({src})" if src else name
            line = f"- `{rel}` — **{title}** by {author} — {lic_md} ({human_size(size)})"
            note = credit_note(entry, rel)
            if note:
                line += f"  \n  {note}"
            lines.append(line)
        lines.append("")

    if blanket:
        by_source: dict[str, list] = defaultdict(list)
        for rel, entry, size in blanket:
            by_source[(entry.get("source") or "").lower()].append((rel, entry, size))
        for source, items in sorted(by_source.items()):
            meta = SOURCE_BLANKET_LICENSE[source]
            lines.append(f"## {meta['label']} — blanket {meta['license']}")
            lines.append("")
            lines.append(f"[{meta['label']}]({meta['siteUrl']}) publishes its entire library under")
            lines.append(f"[{meta['license']}]({meta['licenseUrl']}); no attribution is required. The")
            lines.append("per-asset author is shown where `assets/catalog.json` records one.")
            lines.append("")
            for rel, entry, size in sorted(items, key=lambda t: t[0]):
                name = entry.get("name") or entry.get("id") or Path(rel).name
                author = (entry.get("author") or "").strip()
                by = f" by {author}" if author else ""
                lines.append(f"- `{rel}` — **{name}**{by} ({human_size(size)})")
            lines.append("")

    hd = scope.get("hd_manifest")
    if hd:
        lines.extend(render_hd_pack_section(hd, to_root, index))
    lines.extend(render_streamed_section(scope.get("streamed", [])))
    lines.extend(render_downloaded_section(scope.get("downloaded", [])))

    return "\n".join(lines) + "\n", uncredited


def render_streamed_section(streamed: list[dict]) -> list[str]:
    """Credits of the media the app streams: never in the APK, declared on the scope."""
    if not streamed:
        return []
    lines = ["## Streamed media (played from a URL, never stored)", ""]
    lines.append(
        "Not bundled: the app reads each file from the `assets-v1` GitHub Release while the "
        "demo that plays it is open."
    )
    lines.append("")
    for m in sorted(streamed, key=lambda m: m["file"]):
        lines.append(f"- `{m['file']}` — {credit_line(m)}")
        lines.append(f"  - {m['note']}")
    lines.append("")
    return lines


def render_downloaded_section(downloaded: list[dict]) -> list[str]:
    """Credits of the files the app downloads on first use: never in the APK, declared on the scope."""
    if not downloaded:
        return []
    lines = ["## Downloaded on first use (kept on the device)", ""]
    lines.append(
        "Not bundled: the app downloads each file from the `assets-v1` GitHub Release the first "
        "time a feature needs it, checks its SHA-256, and keeps it in its own storage."
    )
    lines.append("")
    for m in sorted(downloaded, key=lambda m: m["file"]):
        lines.append(f"- `{m['file']}` — {credit_line(m)}")
        lines.append(f"  - {m['note']}")
    lines.append("")
    return lines


def credit_line(m: dict) -> str:
    """`**[title](source)** by author (copyright) — [licence](url) (size)`."""
    lic = m["license"].strip()
    lic_link = license_url(lic)
    lic_md = f"[{lic}]({lic_link})" if lic_link else lic
    return (
        f"**[{m['title']}]({m['source']})** by {m['author']} "
        f"({m['copyright']}) — {lic_md} ({human_size(int(m['bytes']))})"
    )


def note_by_sha256(index: dict[str, dict]) -> dict[str, str]:
    """sha256 -> note of every file of assets/manifest.json that has one.

    The HD pack has file names of its own, so its models find their note by content.
    """
    with open(MANIFEST) as f:
        files = json.load(f)["files"]
    notes = {e["sha256"]: credit_note(index.get(Path(e["path"]).name, {}), e["path"]) for e in files}
    return {sha: note for sha, note in notes.items() if note}


def render_hd_pack_section(manifest_rel: str, to_root: str, index: dict[str, dict]) -> list[str]:
    """Credits of the HD pack: downloaded after install, credited from its manifest."""
    manifest = json.loads((ROOT / manifest_rel).read_text(encoding="utf-8"))
    assets = sorted(manifest.get("assets", []), key=lambda a: a["id"])
    if not assets:
        return []
    lines = ["## HD pack (downloaded after install)", ""]
    lines.append(
        "Not bundled: each model downloads from the `hd-pack-v1` GitHub Release when the user "
        "asks for it; only the Flight Helmet is fetched ahead, on Wi-Fi."
    )
    lines.append(f"Listed from [`{manifest_rel}`]({to_root}{manifest_rel}).")
    lines.append("")
    notes = note_by_sha256(index)
    for a in assets:
        lic = a["license"].strip()
        lic_link = license_url(lic)
        lic_md = f"[{lic}]({lic_link})" if lic_link else lic
        lines.append(
            f"- `{a['id']}` — **[{a['title']}]({a['source']})** by {a['author']} — "
            f"{lic_md} ({human_size(int(a['bytes']))})"
        )
        if a["sha256"] in notes:
            lines[-1] += f"  \n  {notes[a['sha256']]}"
    lines.append("")
    return lines


def render_bundled_credits_json(scope: dict, index: dict[str, dict]) -> tuple[str, list[str]]:
    """Machine-readable twin of `render_bundled_credits` (#3214).

    Consumed at runtime by the iOS demo (`CreditsSheet.swift`) and the web
    demo (Credits tab). Sections follow KIND_ORDER; blanket-licensed assets are
    folded into their kind with the source's published license and site URL,
    so a client needs no knowledge of SOURCE_BLANKET_LICENSE to show a
    complete "by author — license" line. Keys are stable API: renaming one
    breaks a shipped app, so add, never rename.
    """
    credited, blanket, uncredited = classify_bundled(scope, index)

    by_kind: dict[str, list[dict]] = defaultdict(list)
    for rel, entry, size in credited:
        lic = (entry.get("license") or "").strip()
        by_kind[_kind(rel)].append({
            "file": rel,
            "name": entry.get("name") or entry.get("id") or Path(rel).name,
            "author": (entry.get("author") or "").strip(),
            "license": lic,
            "licenseUrl": (entry.get("licenseUrl") or "").strip() or license_url(lic),
            "sourceUrl": (entry.get("sourceUrl") or "").strip(),
            "size": size,
            "note": credit_note(entry, rel),
        })
    for rel, entry, size in blanket:
        meta = SOURCE_BLANKET_LICENSE[(entry.get("source") or "").lower()]
        by_kind[_kind(rel)].append({
            "file": rel,
            "name": entry.get("name") or entry.get("id") or Path(rel).name,
            "author": (entry.get("author") or "").strip() or meta["label"],
            "license": meta["license"],
            "licenseUrl": meta["licenseUrl"],
            "sourceUrl": meta["siteUrl"],
            "size": size,
            "note": f"{meta['label']} publishes its whole library under {meta['license']}",
        })

    sections = []
    for kind in KIND_ORDER:
        items = sorted(by_kind.get(kind, []), key=lambda a: a["file"])
        if items:
            sections.append({"title": kind, "assets": items})

    doc = {
        "_comment": (
            "GENERATED FILE — DO NOT EDIT BY HAND. Generated from assets/catalog.json "
            f"and the contents of {scope['assets_dir']} by "
            ".claude/scripts/generate-credits.py; `--check` fails on drift."
        ),
        "scope": scope["id"],
        "title": scope["title"],
        "artefact": scope["artefact"],
        "source": "assets/catalog.json",
        "total": len(credited) + len(blanket),
        "sections": sections,
    }
    return json.dumps(doc, indent=2, ensure_ascii=False) + "\n", uncredited


def render_bundled_credits_html(scope: dict, index: dict[str, dict]) -> tuple[str, list[str]]:
    """The website's credits page: `out` with its generated region re-rendered.

    One card per catalogue entry (the same model served under two file names
    is one work, credited once, both files listed). Blanket-licensed assets are
    not expected here; they would be rendered like the JSON scopes do.
    Returns ("", uncredited) when the page or its markers are missing — main()
    reports that as an error rather than writing a page from scratch.
    """
    from html import escape

    credited, blanket, uncredited = classify_bundled(scope, index)
    page_path = ROOT / scope["out"]
    thumbs_dir = ROOT / scope["assets_dir"] / scope.get("thumbnails", "")

    cards: dict[int, dict] = {}
    for rel, entry, size in credited:
        card = cards.setdefault(id(entry), {"entry": entry, "files": []})
        card["files"].append((rel, size))
    for rel, entry, size in blanket:
        meta = SOURCE_BLANKET_LICENSE[(entry.get("source") or "").lower()]
        shown = dict(entry, license=meta["license"], sourceUrl=meta["siteUrl"],
                     author=(entry.get("author") or "").strip() or meta["label"])
        cards.setdefault(id(entry), {"entry": shown, "files": []})["files"].append((rel, size))

    ordered = sorted(cards.values(), key=lambda c: ((c["entry"].get("name") or "").lower(), c["files"][0][0]))
    licenses: dict[str, int] = defaultdict(int)
    for c in ordered:
        licenses[(c["entry"].get("license") or "").strip()] += 1
    n_files = sum(len(c["files"]) for c in ordered)

    ind = "      "
    out: list[str] = [WEBSITE_CREDITS_BEGIN]
    summary = " · ".join(f"{escape(lic)} × {n}" for lic, n in sorted(licenses.items(), key=lambda t: (-t[1], t[0])))
    out.append(f'{ind}<p class="credits-summary"><strong>{len(ordered)} models</strong> in {n_files} files · {summary}</p>')
    out.append(f'{ind}<ul class="credits-grid app-grid">')
    for c in ordered:
        e = c["entry"]
        name = escape(e.get("name") or e.get("id") or Path(c["files"][0][0]).name)
        author = escape((e.get("author") or "").strip())
        lic = (e.get("license") or "").strip()
        lic_url = (e.get("licenseUrl") or "").strip() or license_url(lic)
        src = escape((e.get("sourceUrl") or "").strip(), quote=True)
        thumbnails = (thumbs_dir / f"{Path(rel).stem}.webp" for rel, _ in c["files"])
        thumb = next((path for path in thumbnails if path.is_file()), None)
        out.append(f'{ind}  <li class="credits-card app-card card">')
        if thumb is not None:
            thumb_url = f"/{scope['thumbnails']}/{thumb.name}"
            out.append(f'{ind}    <img class="credits-card__thumb" src="{thumb_url}" alt="" width="256" height="256" loading="lazy" decoding="async">')
        else:
            out.append(f'{ind}    <div class="credits-card__thumb credits-card__thumb--empty" aria-hidden="true"></div>')
        out.append(f'{ind}    <div class="credits-card__body">')
        out.append(f'{ind}      <h3 class="credits-card__name"><a href="{src}" target="_blank" rel="noopener">{name}</a></h3>')
        out.append(f'{ind}      <p class="credits-card__author">by {author}</p>')
        chip = (f'<a class="credits-card__license badge" href="{escape(lic_url, quote=True)}" target="_blank" rel="noopener license">{escape(lic)}</a>'
                if lic_url else f'<span class="credits-card__license badge">{escape(lic)}</span>')
        out.append(f'{ind}      {chip}')
        files = ", ".join(f"<code>{escape(Path(rel).name)}</code> ({human_size(size).replace(' ', '&nbsp;')})" for rel, size in sorted(c["files"]))
        out.append(f'{ind}      <p class="credits-card__files">{files}</p>')
        out.append(f'{ind}    </div>')
        for note in dict.fromkeys(credit_note(e, rel) for rel, _ in sorted(c["files"])):
            if note:
                out.append(f'{ind}    <p class="credits-card__note">{escape(note)}</p>')
        out.append(f'{ind}  </li>')
    out.append(f'{ind}</ul>')
    out.append(f'{ind}{WEBSITE_CREDITS_END}')
    region = "\n".join(out)

    if not page_path.is_file():
        return "", uncredited
    page = page_path.read_text(encoding="utf-8")
    start = page.find(WEBSITE_CREDITS_BEGIN)
    end = page.find(WEBSITE_CREDITS_END)
    if start < 0 or end < start:
        return "", uncredited
    return page[:start] + region + page[end + len(WEBSITE_CREDITS_END):], uncredited


def main() -> int:
    # Reject unknown arguments instead of falling through to the write path.
    # `--chekc` must NOT silently regenerate the file and exit 0: that turns
    # the blocking CI gate into a false green that also mutates the workspace.
    args = sys.argv[1:]
    unknown = [a for a in args if a != "--check"]
    if unknown:
        print(
            f"error: unknown argument(s): {' '.join(unknown)}\n"
            "usage: generate-credits.py [--check]",
            file=sys.stderr,
        )
        return 1
    check = "--check" in args
    models = load_catalog()
    index = catalog_by_basename()

    # path -> (content, label). Built first, compared or written second, so
    # --check never touches the working tree on any path.
    outputs: list[tuple[Path, str]] = []
    catalog_content, n_complete, n_incomplete, n_unsafe = render_catalog_credits(models)
    outputs.append((CREDITS, catalog_content))

    uncredited_all: list[tuple[str, list[str]]] = []
    for scope in BUNDLED_SCOPES:
        if scope.get("format") == "json":
            content, uncredited = render_bundled_credits_json(scope, index)
        elif scope.get("format") == "html":
            content, uncredited = render_bundled_credits_html(scope, index)
            if not content:
                print(
                    f"error: {scope['out']} is missing or lacks the generated-region markers\n"
                    f"  {WEBSITE_CREDITS_BEGIN}\n  {WEBSITE_CREDITS_END}",
                    file=sys.stderr,
                )
                return 1
        else:
            content, uncredited = render_bundled_credits(scope, index)
        outputs.append((ROOT / scope["out"], content))
        if uncredited:
            uncredited_all.append((scope["id"], uncredited))

    # Mirrors resolve from the SOURCE file on disk, not from anything
    # generated: the source is hand-written by design (see MIRRORS above).
    mirror_pairs: list[tuple[Path, Path]] = []
    for src_rel, dest_rels in MIRRORS.items():
        src = ROOT / src_rel
        if not src.exists():
            print(f"error: mirror source {src_rel} not found", file=sys.stderr)
            return 1
        for dest_rel in dest_rels:
            mirror_pairs.append((src, ROOT / dest_rel))
    for src, dest in mirror_pairs:
        outputs.append((dest, src.read_text(encoding="utf-8")))

    # An uncredited bundled file is the exact hole #2941 is about: something a
    # user receives that no CREDITS file describes. Report it before the drift
    # verdict — regenerating cannot fix it, only a catalog entry or a
    # NON_CATALOG_BUNDLED declaration can.
    if uncredited_all:
        for scope_id, files in uncredited_all:
            print(
                f"UNCREDITED: {len(files)} bundled file(s) in scope `{scope_id}` have no "
                "attribution anywhere:",
                file=sys.stderr,
            )
            for f in files:
                print(f"  - {f}", file=sys.stderr)
        print(
            "Fix: add the asset to assets/catalog.json with author + license + sourceUrl,\n"
            "or declare it in NON_CATALOG_BUNDLED in .claude/scripts/generate-credits.py.",
            file=sys.stderr,
        )
        return 1

    if check:
        drifted: list[str] = []
        for path, content in outputs:
            exists = path.exists()
            current = path.read_text(encoding="utf-8") if exists else ""
            if current != content:
                rel = repo_relative(path)
                reason = (
                    "is out of date" if exists else "is MISSING (expected a generated file)"
                )
                print(f"DRIFT: {rel} {reason}.", file=sys.stderr)
                drifted.append(rel)
        if drifted:
            print(
                "Regenerate and commit:\n"
                "  python3 .claude/scripts/generate-credits.py",
                file=sys.stderr,
            )
            return 1
        for path, _ in outputs:
            print(f"{repo_relative(path)} is in sync.")
        return 0

    for path, content in outputs:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        print(f"Wrote {repo_relative(path)}")
    print(f"  catalog complete: {n_complete}")
    print(f"  catalog non-commercial (flagged): {n_unsafe}")
    print(f"  catalog incomplete metadata: {n_incomplete}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

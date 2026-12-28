#!/usr/bin/env python3
"""compose.py — Render raw captures into Keynote-styled Google Play & App Store PNGs.

Uses headless Chrome/Chromium with local Inter / JetBrains Mono web fonts and
DESIGN.md dark stage tokens (zero external Python dependencies; PIL is imported
lazily only when ``kind == "ar"`` matte merging is used in legacy manifests).

Usage:
    python3 tools/store-screenshots/compose.py --manifest tools/store-screenshots/slots.json
    python3 tools/store-screenshots/compose.py --manifest tools/store-screenshots/slots.json --only feature-graphic
    python3 tools/store-screenshots/compose.py --src raw.png --out out.png --caption "Place it"
"""
from __future__ import annotations

import argparse
import base64
import concurrent.futures
import html
import json
import mimetypes
import os
import pathlib
import shutil
import struct
import subprocess
import tempfile

REPO_ROOT = pathlib.Path(__file__).resolve().parents[2]
FONT_DIR = REPO_ROOT / "website-static" / "assets" / "fonts"
CHROME_BINS = (
    os.environ.get("GOOGLE_CHROME_BIN", ""),
    "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
    "/Applications/Chromium.app/Contents/MacOS/Chromium",
    "google-chrome",
    "chromium",
    "chromium-browser",
)
INTER_FILES = (
    "inter/UcC73FwrK3iLTeHuS_nVMrMxCp50SjIa25L7SUc.woff2",
    "inter/UcC73FwrK3iLTeHuS_nVMrMxCp50SjIa1ZL7.woff2",
)
MONO_FILES = (
    "jetbrains-mono/tDbv2o-flEEny0FZhsfKu5WU4zr3E_BX0PnT8RD8yKwBNntkaToggR7BYRbKPx7cwhsk.woff2",
    "jetbrains-mono/tDbv2o-flEEny0FZhsfKu5WU4zr3E_BX0PnT8RD8yKwBNntkaToggR7BYRbKPxDcwg.woff2",
)

SHARED_CSS = """
* { box-sizing: border-box; margin: 0; padding: 0; }
html, body {
  overflow: hidden; background: #0D1117; color: #F3F4F6;
  font-family: 'Inter', -apple-system, BlinkMacSystemFont, sans-serif;
  -webkit-font-smoothing: antialiased;
}
.shot-viewport { position: relative; width: 100%; height: 100%; overflow: hidden; background: #0B0E14; }
.shot-viewport img.cropped-shot { position: absolute; display: block; max-width: none; max-height: none; image-rendering: high-quality; }
.slot { width: 100%; height: 100%; display: flex; flex-direction: column; align-items: center; }
.header { width: 100%; display: flex; flex-direction: column; align-items: center; justify-content: center; text-align: center; }
.kicker { font-weight: 700; letter-spacing: 0.14em; text-transform: uppercase; }
.caption { font-weight: 800; line-height: 1.04; letter-spacing: -0.032em; color: #F3F4F6; text-wrap: balance; }
.subcaption { font-weight: 500; line-height: 1.3; letter-spacing: -0.01em; color: #C2C9D6; max-width: 92%; }
.code-bar { display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid rgba(255,255,255,0.08); }
.dots { display: flex; }
.dot { border-radius: 50%; background: rgba(255,255,255,0.18); }
.code-body { display: flex; flex-direction: column; justify-content: center; flex: 1; }
.code-line { font-family: 'JetBrains Mono', ui-monospace, monospace; font-weight: 500; line-height: 1.32; white-space: pre; }
.banner { position: relative; display: flex; align-items: center; padding: 0 50px; }
.copy { width: 374px; z-index: 4; display: flex; flex-direction: column; gap: 13px; }
.brand-row { display: flex; align-items: center; gap: 12px; }
.brand-pill { font-size: 12.5px; font-weight: 700; letter-spacing: 0.08em; text-transform: uppercase; color: #C7D7FF; background: rgba(125,155,255,0.14); border: 1px solid rgba(125,155,255,0.3); padding: 6px 13px; border-radius: 999px; }
.headline { font-size: 40px; font-weight: 800; line-height: 1.06; letter-spacing: -0.03em; color: #F3F4F6; }
.subline { font-size: 16.5px; font-weight: 500; line-height: 1.4; color: #C2C9D6; max-width: 365px; text-wrap: balance; }
.showcase { position: absolute; right: 28px; top: 0; width: 396px; z-index: 2; }
.b-card { position: absolute; border-radius: 24px; overflow: hidden; border: 2px solid rgba(255,255,255,0.18); box-shadow: 0 24px 56px rgba(0,0,0,0.72), 0 0 36px rgba(125,155,255,0.16); background: #0A0D13; }
.b-card-back { width: 194px; height: 394px; right: 6px; top: 46px; transform: rotate(4deg); opacity: 0.94; }
.b-card-front { width: 206px; height: 416px; right: 164px; top: 42px; transform: rotate(-3deg); }
.b-card-single { width: 390px; height: 430px; right: 12px; top: 35px; }
"""

CROP_JS = """document.querySelectorAll('[data-crop]').forEach(box => {
  const c = JSON.parse(box.dataset.crop), img = box.querySelector('img.cropped-shot');
  const bw = box.clientWidth, bh = box.clientHeight;
  const sc = Math.max(bw / c.cw, bh / c.ch) * c.zoom;
  img.style.width = (c.iw * sc) + 'px'; img.style.height = (c.ih * sc) + 'px';
  img.style.left = (-(c.cl * sc) - (c.cw * sc - bw) * c.fx) + 'px';
  img.style.top = (-(c.ct * sc) - (c.ch * sc - bh) * c.fy) + 'px';
});"""


def find_chrome() -> str:
    for c in CHROME_BINS:
        if c and ((os.path.isabs(c) and os.path.isfile(c)) or shutil.which(c)):
            return c if os.path.isabs(c) else shutil.which(c)  # type: ignore[return-value]
    raise RuntimeError("Google Chrome or Chromium not found (set GOOGLE_CHROME_BIN).")


def data_uri(path: pathlib.Path, mime_override: str | None = None) -> str:
    mime = mime_override or mimetypes.guess_type(path.name)[0] or "application/octet-stream"
    return f"data:{mime};base64,{base64.b64encode(path.read_bytes()).decode('ascii')}"


def image_dimensions(path: pathlib.Path) -> tuple[int, int]:
    raw = path.read_bytes()
    if raw[:8] == b"\x89PNG\r\n\x1a\n":
        return struct.unpack(">II", raw[16:24])
    if raw[:2] == b"\xff\xd8":
        i = 2
        while i < len(raw) - 8:
            while raw[i] == 0xFF:
                i += 1
            code, i = raw[i], i + 1
            if 0xC0 <= code <= 0xCF and code not in (0xC4, 0xC8, 0xCC):
                h, w = struct.unpack(">HH", raw[i + 3:i + 7])
                return w, h
            i += struct.unpack(">H", raw[i:i + 2])[0]
    return (1080, 2400)


def font_face_css() -> str:
    rules = []
    for family, files, weights in (("Inter", INTER_FILES, (500, 700, 800)), ("JetBrains Mono", MONO_FILES, (500,))):
        for rel in files:
            p = FONT_DIR / rel
            if p.is_file():
                uri = data_uri(p, "font/woff2")
                for w in weights:
                    rules.append(f"@font-face{{font-family:'{family}';font-style:normal;font-weight:{w};src:url('{uri}') format('woff2');}}")
    return "\n".join(rules)


def cropped_img_html(path: pathlib.Path, cfg: dict, fy_default: float = 0.5) -> str:
    iw, ih = image_dimensions(path)
    cl, cr = cfg.get("crop_left", 0), cfg.get("crop_right", 0)
    ct, cb = cfg.get("crop_top", 0), cfg.get("crop_bottom", 0)
    payload = {"iw": iw, "ih": ih, "cl": cl, "ct": ct, "cw": max(1, iw - cl - cr), "ch": max(1, ih - ct - cb),
               "zoom": float(cfg.get("zoom", 1.0)), "fx": float(cfg.get("focus_x", 0.5)), "fy": float(cfg.get("focus_y", fy_default))}
    return f'<div class="shot-viewport" data-crop="{html.escape(json.dumps(payload), quote=True)}"><img src="{data_uri(path)}" class="cropped-shot" alt=""/></div>'


def header_html(item: dict, s: float, accent: str, kicker_default: str = "") -> tuple[str, int]:
    kicker = html.escape(item.get("kicker", kicker_default))
    caption = html.escape(item["caption"]).replace("\\n", "<br/>")
    sub = html.escape(item.get("subcaption", ""))
    lines = item["caption"].count("\\n") + 1
    h = round(((174 if lines == 1 else 244) - (0 if sub else 38) + (34 if kicker else 0)) * s)
    markup = (
        f'<div class="header" style="height:{h}px;gap:{round(11*s)}px">'
        + (f'<div class="kicker" style="font-size:{round(23*s)}px;color:{accent}">{kicker}</div>' if kicker else "")
        + f'<div class="caption" style="font-size:{round(item.get("caption_size", 84)*s)}px">{caption}</div>'
        + (f'<div class="subcaption" style="font-size:{round(31*s)}px">{sub}</div>' if sub else "")
        + '</div>'
    )
    return markup, h


def wrap_page(w: int, h: int, stage_bg: str, body: str, extra_css: str = "") -> str:
    return (
        f"<!DOCTYPE html><html><head><meta charset='utf-8'><style>{font_face_css()}\n{SHARED_CSS}\n"
        f"html,body,.stage{{width:{w}px;height:{h}px;}}\n.stage{{position:relative;overflow:hidden;background:{stage_bg};}}\n{extra_css}"
        f"</style></head><body><div class='stage'>{body}</div><script>{CROP_JS}</script></body></html>"
    )


def build_slot_html(root: pathlib.Path, spec: dict, item: dict, w: int, h: int) -> str:
    kind, accent = item.get("kind", "shot"), item.get("accent", "#7D9BFF")
    if kind == "banner":
        cards = item.get("cards") or ([item] if item.get("src") else [])
        cards_html = ""
        if len(cards) >= 2:
            cards_html = f'<div class="b-card b-card-back">{cropped_img_html(root / cards[0]["src"], cards[0], 0.45)}</div>' \
                         f'<div class="b-card b-card-front">{cropped_img_html(root / cards[1]["src"], cards[1], 0.45)}</div>'
        elif cards:
            cards_html = f'<div class="b-card b-card-single">{cropped_img_html(root / cards[0]["src"], cards[0], 0.45)}</div>'
        svg = '<svg width="44" height="44" viewBox="0 0 64 64" fill="none"><rect width="64" height="64" rx="16" fill="#131B2E" stroke="rgba(125,155,255,0.34)" stroke-width="1.5"/><polygon points="32,12 50,22.5 50,41.5 32,52 14,41.5 14,22.5" fill="#7D9BFF" fill-opacity="0.18" stroke="#7D9BFF" stroke-width="2.6" stroke-linejoin="round"/><polyline points="14,22.5 32,33 50,22.5" fill="none" stroke="#DCE6FF" stroke-width="2.6" stroke-linejoin="round"/><line x1="32" y1="33" x2="32" y2="52" stroke="#DCE6FF" stroke-width="2.6" stroke-linecap="round"/></svg>'
        hl, sub = html.escape(item["headline"]).replace("\\n", "<br/>"), html.escape(item["subline"])
        badge = html.escape(item.get("badge", "SceneView · Open Source"))
        bg = f"radial-gradient(62% 85% at 78% 54%, {accent}32 0%, #1346D11C 45%, transparent 74%), radial-gradient(50% 70% at 18% 20%, rgba(19,70,209,0.22) 0%, transparent 70%), linear-gradient(125deg, #0A0E16 0%, #0E1525 54%, #111A30 100%)"
        body = f'<div class="banner" style="width:{w}px;height:{h}px"><div class="copy"><div class="brand-row">{svg}<div class="brand-pill">{badge}</div></div><div class="headline">{hl}</div><div class="subline">{sub}</div></div><div class="showcase" style="height:{h}px">{cards_html}</div></div>'
        return wrap_page(w, h, bg, body)

    s = w / 1080.0
    pad_x, top_pad, bot_gap = round(58 * s), round(54 * s), round(item.get("bottom_gap", 46) * s)
    header_gap_bot = round(22 * s)
    hdr, hdr_h = header_html(item, s, accent, "JETPACK COMPOSE" if kind == "split" else "")
    bg = f"radial-gradient(110% 58% at 50% 62%, {accent}26 0%, {accent}08 42%, transparent 72%), radial-gradient(75% 40% at 50% 0%, {accent}1A 0%, transparent 65%), linear-gradient(180deg, #0D1117 0%, #101621 56%, #0B0F16 100%)"

    if kind == "split":
        avail_h = h - top_pad - hdr_h - bot_gap - round(16 * s)
        code_h = round(avail_h * float(item.get("code_ratio", 0.31)))
        gap = round(24 * s)
        render_h, radius, bezel = avail_h - code_h - gap, round(34 * s), max(2, round(2.5 * s))
        fs = round(item.get("code_font_size", 25) * s)
        lines_html = "".join(
            f'<div class="code-line" style="font-size:{fs}px;color:rgb({",".join(map(str, e[2])) if isinstance(e[2], list) else e[2]})">{html.escape("  " * int(e[0]) + e[1])}</div>'
            for e in item.get("snippet", spec.get("snippet", []))
        )
        code_card = (
            f'<div style="width:100%;height:{code_h}px;border-radius:{radius}px;background:linear-gradient(180deg,#161E2E 0%,#111622 100%);border:{max(1,round(2*s))}px solid rgba(125,155,255,0.28);box-shadow:0 {round(20*s)}px {round(54*s)}px rgba(0,0,0,0.56);padding:{round(26*s)}px {round(36*s)}px;display:flex;flex-direction:column;justify-content:space-between;margin-top:{round(14*s)}px;margin-bottom:{gap}px">'
            f'<div class="code-bar" style="padding-bottom:{round(14*s)}px"><div class="dots" style="gap:{round(10*s)}px">'
            + (f'<div class="dot" style="width:{round(13*s)}px;height:{round(13*s)}px"></div>' * 3)
            + f'</div><div style="font-family:\'JetBrains Mono\',monospace;font-size:{round(20*s)}px;font-weight:500;color:{accent};background:rgba(125,155,255,0.12);padding:{round(5*s)}px {round(14*s)}px;border-radius:999px">{html.escape(item.get("snippet_file", "ModelScreen.kt"))}</div></div>'
            f'<div class="code-body" style="gap:{round(8*s)}px">{lines_html}</div></div>'
        )
        frame = f'<div style="width:100%;height:{render_h}px;border-radius:{radius}px;padding:{bezel}px;background:linear-gradient(155deg,rgba(255,255,255,0.22) 0%,rgba(255,255,255,0.06) 50%,{accent}33 100%);box-shadow:0 {round(28*s)}px {round(76*s)}px rgba(0,0,0,0.68)"><div style="width:100%;height:100%;border-radius:{max(8,radius-3)}px;overflow:hidden">{cropped_img_html(root / item["src"], item, 0.4)}</div></div>'
        return wrap_page(w, h, bg, f'<div class="slot" style="padding:{top_pad}px {pad_x}px {bot_gap}px">{hdr}{code_card}{frame}</div>')

    src = root / item["src"]
    iw, ih = image_dimensions(src)
    aspect = max(1, iw - item.get("crop_left", 0) - item.get("crop_right", 0)) / max(1, ih - item.get("crop_top", 0) - item.get("crop_bottom", 0))
    max_w, max_h = w - 2 * pad_x, h - top_pad - hdr_h - header_gap_bot - bot_gap
    card_w = min(max_w, round(max_h * aspect))
    card_h = min(max_h, round(card_w / aspect))
    card_w = round(card_h * aspect)
    radius, bezel = round(42 * s), max(2, round(3 * s))
    frame = f'<div style="width:{card_w}px;height:{card_h}px;margin-top:{header_gap_bot}px;margin-bottom:auto;border-radius:{radius}px;padding:{bezel}px;background:linear-gradient(155deg,rgba(255,255,255,0.24) 0%,rgba(255,255,255,0.06) 45%,{accent}38 100%);box-shadow:0 {round(32*s)}px {round(84*s)}px rgba(0,0,0,0.72),0 {round(8*s)}px {round(28*s)}px {accent}24"><div style="width:100%;height:100%;border-radius:{max(8,radius-bezel)}px;overflow:hidden;background:#090C11">{cropped_img_html(src, item)}</div></div>'
    return wrap_page(w, h, bg, f'<div class="slot" style="padding:{top_pad}px {pad_x}px {bot_gap}px">{hdr}{frame}</div>')


def render_html_to_png(chrome_bin: str, html_str: str, out_path: pathlib.Path, w: int, h: int) -> None:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        html_file = pathlib.Path(tmp) / "slot.html"
        html_file.write_text(html_str, encoding="utf-8")
        res = subprocess.run(
            [chrome_bin, "--headless=new", "--disable-gpu", "--no-sandbox", "--mute-audio", "--no-first-run",
             "--disable-background-networking", "--hide-scrollbars", "--force-device-scale-factor=1",
             f"--user-data-dir={tmp}/profile", f"--window-size={w},{h}", f"--screenshot={out_path}", f"file://{html_file}"],
            stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True,
        )
        # macOS headless Chrome occasionally hits its teardown watchdog (exit 2) after writing the PNG.
        if res.returncode != 0 and not (out_path.is_file() and out_path.read_bytes()[:8] == b"\x89PNG\r\n\x1a\n" and image_dimensions(out_path) == (w, h)):
            raise subprocess.CalledProcessError(res.returncode, res.args, stderr=res.stderr)


def merge_ar_legacy(bg_src: pathlib.Path, ui_src: pathlib.Path, item: dict):
    """Legacy Pillow matte composite kept for older slots-ios.json manifests."""
    from PIL import Image, ImageChops, ImageDraw, ImageFilter
    bg, ui = Image.open(bg_src).convert("RGB"), Image.open(ui_src).convert("RGB")
    if item.get("ui_keep"):
        kept = Image.new("RGB", ui.size, (0, 0, 0))
        for y0, y1 in item["ui_keep"]:
            kept.paste(ui.crop((0, y0, ui.width, y1)), (0, y0))
        ui = kept
    if item.get("ui_crop_top", 0):
        ui = ui.crop((0, item["ui_crop_top"], ui.width, ui.height))
    if ui.size != bg.size:
        ui = ui.resize(bg.size, Image.LANCZOS)
    if item.get("shadow"):
        s = item["shadow"]
        cx, cy, rx, ry = [int(v * (bg.width if i % 2 == 0 else bg.height)) for i, v in enumerate(s[:4])]
        mask = Image.new("L", bg.size, 0)
        ImageDraw.Draw(mask).ellipse([cx - rx, cy - ry, cx + rx, cy + ry], fill=int(255 * (s[4] if len(s) > 4 else 0.55)))
        bg = ImageChops.multiply(bg, ImageChops.invert(mask.filter(ImageFilter.GaussianBlur(int(ry * 0.55)))).convert("RGB"))
    r, g, b = ui.split()
    peak = ImageChops.lighter(ImageChops.lighter(r, g), b)
    floor = 8
    alpha = peak.point(lambda v: 0 if v <= floor else v) if item.get("matte") == "add" else peak.point(
        lambda v: 0 if v <= floor / 2 else (255 if v >= floor * 2.2 else int(255 * (v - floor / 2) / (floor * 1.7))))
    solid = alpha.point(lambda v: 255 if v else 0)
    ui = ImageChops.multiply(ui, Image.merge("RGB", (solid, solid, solid)))
    if item.get("matte") != "add":
        ui = ImageChops.multiply(ui, Image.merge("RGB", (alpha, alpha, alpha)))
    return ImageChops.add(ImageChops.multiply(bg, ImageChops.invert(alpha).convert("RGB")), ui)


def render_slot(chrome_bin: str, root: pathlib.Path, spec: dict, item: dict) -> pathlib.Path:
    w, h = (int(x) for x in item["size"].lower().split("x"))
    out = root / item["out"]
    if item.get("kind") == "ar":
        merged = root / item["src"]
        merged.parent.mkdir(parents=True, exist_ok=True)
        merge_ar_legacy(root / item["bg"], root / item["ui"], item).save(merged, "PNG")
    render_html_to_png(chrome_bin, build_slot_html(root, spec, item, w, h), out, w, h)
    return out


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--manifest")
    ap.add_argument("--only")
    ap.add_argument("--src")
    ap.add_argument("--out")
    ap.add_argument("--caption")
    ap.add_argument("--subcaption", default="")
    ap.add_argument("--size", default="1080x1920")
    ap.add_argument("--crop-top", type=int, default=0)
    ap.add_argument("--crop-bottom", type=int, default=0)
    args = ap.parse_args()
    chrome = find_chrome()

    if args.manifest:
        m_path = pathlib.Path(args.manifest).resolve()
        root, spec = m_path.parents[2], json.loads(m_path.read_text(encoding="utf-8"))
        filt = {t.strip() for t in args.only.split(",")} if args.only else None
        selected = [it for it in spec["slots"] if not filt or pathlib.Path(it["out"]).stem in filt or it.get("kind", "shot") in filt]
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            for fut in concurrent.futures.as_completed({pool.submit(render_slot, chrome, root, spec, it): it for it in selected}):
                fut.result()
        for it in selected:
            print(f"{it['out']} <- {it.get('src', 'collage')} [{it['size']}]")
        return

    if not (args.src and args.out and args.caption):
        ap.error("Pass --manifest or all of --src, --out, --caption.")
    w, h = (int(x) for x in args.size.lower().split("x"))
    item = {"src": os.path.abspath(args.src), "out": os.path.abspath(args.out), "caption": args.caption,
            "subcaption": args.subcaption, "crop_top": args.crop_top, "crop_bottom": args.crop_bottom}
    render_html_to_png(chrome, build_slot_html(pathlib.Path("/"), {}, item, w, h), pathlib.Path(args.out), w, h)
    print(args.out)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""One board of every replayed demo's last image, labelled with its verdict.

Reads <out>/ar-qa-summary.json and <out>/ar-replay/<key>-final.png (written by
ARReplayHarnessTest with `-e ar_final_hold_ms`), writes <out>/contact-sheet.png. The board is
the review surface: a green verdict whose image shows no model is a bug in the check, and the
board is where it shows (ARMV#447 had `models=1` and an empty room).

Usage: ar-contact-sheet.py <out-dir> [title]
"""
import json
import subprocess
import sys
from pathlib import Path

try:
    from PIL import Image, ImageDraw, ImageFont
except ImportError:  # CI runners have pip but not always Pillow.
    # Ubuntu 24.04's system Python is "externally managed" (PEP 668): a plain --user install is
    # refused there, which left the first CI run without a board.
    subprocess.run([sys.executable, "-m", "pip", "install", "--quiet", "--user",
                    "--break-system-packages", "pillow"], check=False)
    try:
        from PIL import Image, ImageDraw, ImageFont
    except ImportError:
        print("ar-contact-sheet: Pillow unavailable, no board")
        sys.exit(0)

COLOURS = {"flaky-retried": (191, 135, 0), "replayed": (46, 160, 67), "alive": (88, 96, 105), "skipped": (191, 135, 0),
           "failed": (207, 34, 46), "crashed": (130, 7, 30)}


def main() -> None:
    out = Path(sys.argv[1])
    title = sys.argv[2] if len(sys.argv) > 2 else ""
    summary = json.loads((out / "ar-qa-summary.json").read_text())
    tiles = []
    for demo in summary.get("demos", []):
        key = demo.get("key") or demo.get("id")
        safe = "".join(c if c.isalnum() or c in "._@-" else "_" for c in key)
        shot = out / "ar-replay" / f"{safe}-final.png"
        if not shot.is_file():
            shot = out / "ar-replay" / f"{safe}.png"
        failed = [c.get("check") for c in demo.get("checks", []) if not c.get("passed")]
        last = demo.get("final")
        # What the probe saw with the last image: a lost anchor (ARMV#447) or a model that
        # tracks but does not draw read differently on the board.
        last_txt = (f"last: anchors {last.get('trackedAnchors')}, models {last.get('visibleModels')}"
                    if last else "")
        tiles.append((key, demo.get("verdict", "?"), failed, last_txt, shot if shot.is_file() else None))
    if not tiles:
        print("ar-contact-sheet: no demo in the summary")
        return

    tile_w, tile_h, label_h, cols = 270, 585, 62, min(6, len(tiles))
    rows = (len(tiles) + cols - 1) // cols
    head = 40 if title else 0
    board = Image.new("RGB", (cols * tile_w, head + rows * (tile_h + label_h)), (13, 17, 23))
    draw = ImageDraw.Draw(board)
    font = ImageFont.load_default()
    if title:
        draw.text((10, 12), title, fill=(230, 237, 243), font=font)
    for n, (key, verdict, failed, last_txt, shot) in enumerate(tiles):
        x, y = (n % cols) * tile_w, head + (n // cols) * (tile_h + label_h)
        if shot:
            img = Image.open(shot).convert("RGB")
            img.thumbnail((tile_w - 6, tile_h - 6))
            board.paste(img, (x + 3, y + 3))
        else:
            draw.text((x + 10, y + tile_h // 2), "no image", fill=(139, 148, 158), font=font)
        draw.rectangle([x + 3, y + tile_h, x + tile_w - 3, y + tile_h + label_h - 4],
                       fill=COLOURS.get(verdict, (88, 96, 105)))
        draw.text((x + 8, y + tile_h + 5), key, fill=(255, 255, 255), font=font)
        draw.text((x + 8, y + tile_h + 22), verdict + (" - " + ", ".join(failed) if failed else ""),
                  fill=(255, 255, 255), font=font)
        if last_txt:
            draw.text((x + 8, y + tile_h + 39), last_txt, fill=(255, 255, 255), font=font)
    board.save(out / "contact-sheet.png")
    print(f"ar-contact-sheet: {len(tiles)} demos -> {out / 'contact-sheet.png'}")


if __name__ == "__main__":
    main()

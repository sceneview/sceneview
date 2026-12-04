"""Rebuild real scene cutouts without image generation (Pillow required).

Only pixels matching the uniform studio backdrop are made transparent; RGB scene pixels are unchanged.
"""
from pathlib import Path
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / 'samples/android-demo/src/main/res/drawable-nodpi'
SOURCES = {
    'custom_geometry': ('tools/demo-previews/refs/torus_knot.webp', None, (14, 18, 25), 14),
    'lines_paths': ('tools/demo-previews/refs/lines_paths_route.webp', None, (12, 15, 23), 12),
    # Scene-only crop: all five selectable shapes; excludes the floating panel and app chrome.
    'picking_collision': ('samples/android-demo/src/androidTest/assets/render-goldens/pickingcollision_default.png', (0, 1080, 1080, 1550), (0, 0, 0), 16),
}
for name, (source, crop, backdrop, tolerance) in SOURCES.items():
    image = Image.open(ROOT / source).convert('RGB')
    if crop:
        image = image.crop(crop)
    width, height = image.size
    pixels = image.load()
    mask = Image.new('L', image.size, 255)
    alpha = mask.load()
    for y in range(height):
        for x in range(width):
            pixel = pixels[x, y]
            # The excluded Compose panel casts a blue-only bloom into the empty
            # backdrop above the shapes. Remove that residual backdrop too.
            panel_bloom = name == 'picking_collision' and max(pixel[:2]) <= 16
            if panel_bloom or max(abs(a - b) for a, b in zip(pixel, backdrop)) <= tolerance:
                alpha[x, y] = 0
    image.putalpha(mask.filter(ImageFilter.GaussianBlur(0.5)))
    # Tight scene bounds, with the shared painter providing the display margin.
    bounds = image.getchannel('A').getbbox()
    image = image.crop(bounds)
    image.thumbnail((800, 800), Image.Resampling.LANCZOS)
    image.save(OUT / f'demo_image_{name}.webp', lossless=True)
    print(name, image.size)

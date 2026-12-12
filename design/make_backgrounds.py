"""Generate per-weekday 'liquid glass' widget backgrounds (WebP) + a contact sheet."""
import colorsys
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, "..", "app", "src", "main", "res", "drawable-nodpi")

W, H = 840, 600          # 280x200 dp @3x
RADIUS = 84              # 28 dp
SS = 2                   # supersampling for shapes

ACCENTS = [
    (229, 72, 77),    # РџРќ
    (255, 159, 10),   # Р’Рў
    (255, 214, 10),   # РЎР 
    (48, 209, 88),    # Р§Рў
    (100, 210, 255),  # РџРў
    (191, 90, 242),   # РЎР‘
    (255, 100, 130),  # Р’РЎ
]


def shift(rgb, dh, s_mul=1.0, v_mul=1.0):
    r, g, b = [c / 255.0 for c in rgb]
    h, s, v = colorsys.rgb_to_hsv(r, g, b)
    h = (h + dh) % 1.0
    s = min(1.0, s * s_mul)
    v = min(1.0, v * v_mul)
    return tuple(int(c * 255) for c in colorsys.hsv_to_rgb(h, s, v))


def radial_field(cx, cy, r, power=2.0):
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    d2 = ((xx - cx) ** 2 + (yy - cy) ** 2) / (r * r)
    return np.exp(-np.power(d2, power / 2.0))


def build(accent, index):
    base = np.zeros((H, W, 3), np.float32)
    tint = np.array(accent, np.float32) * 0.10
    # vertical base gradient: near-black top -> faintly tinted bottom
    for y in range(H):
        t = y / (H - 1)
        row = np.array([7, 8, 11], np.float32) * (1 - t) + (np.array([7, 8, 11], np.float32) * 0.5 + tint) * t
        base[y, :, :] = row

    layer = base.copy()
    blobs = [
        (W * 0.16, H * 0.02, W * 0.62, shift(accent, 0.02), 0.20),
        (W * 0.94, H * 0.98, W * 0.58, shift(accent, 0.08, 1.0, 0.85), 0.16),
        (W * 0.64, H * 0.22, W * 0.36, shift(accent, -0.05, 0.6, 1.0), 0.07),
        (W * 0.28, H * 1.05, W * 0.50, (40, 70, 140), 0.10),
    ]
    for cx, cy, r, color, strength in blobs:
        field = radial_field(cx, cy, r, 2.0)[:, :, None]
        layer = layer + field * np.array(color, np.float32) * strength

    img = Image.fromarray(np.clip(layer, 0, 255).astype(np.uint8))
    img = img.filter(ImageFilter.GaussianBlur(56))

    # vignette: darken the corners so the glass reads as a dark panel
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    nx = (xx / W - 0.5) * 2
    ny = (yy / H - 0.5) * 2
    vig = np.clip(1.0 - 0.52 * (nx ** 2 + ny ** 2) ** 1.05, 0.45, 1.0)[:, :, None]
    arr = np.array(img, np.float32) * vig

    # specular "liquid" sheen: two soft white streaks
    sheen = Image.new("L", (W, H), 0)
    sd = ImageDraw.Draw(sheen)
    sd.ellipse([-W * 0.30, -H * 0.85, W * 0.75, H * 0.45], fill=30)
    sd.ellipse([W * 0.45, H * 0.55, W * 1.35, H * 1.9], fill=14)
    sheen = sheen.filter(ImageFilter.GaussianBlur(48))
    sheen_arr = np.array(sheen, np.float32)[:, :, None] / 255.0
    arr = arr * 0.84 + sheen_arr * np.array([235, 240, 255], np.float32) * 0.45
    img = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))

    # fine grain
    rng = np.random.default_rng(1000 + index)
    noise = rng.normal(0, 2.4, (H, W, 1)).repeat(3, axis=2)
    arr = np.array(img, np.float32) + noise
    img = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))

    # glass overlay: faint white wash + inner top highlight
    overlay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    od.rectangle([0, 0, W, H], fill=(255, 255, 255, 8))
    top = Image.new("L", (W, H), 0)
    td = ImageDraw.Draw(top)
    td.rectangle([0, 0, W, int(H * 0.30)], fill=255)
    top = top.filter(ImageFilter.GaussianBlur(30))
    grad = np.array(top, np.float32)[:, :, None] / 255.0
    ov = np.array(overlay, np.float32)
    ov[:, :, :3] += grad * 16
    ov[:, :, 3] = np.maximum(ov[:, :, 3], grad[:, :, 0] * 26 + 8)
    overlay = Image.fromarray(np.clip(ov, 0, 255).astype(np.uint8))
    img = Image.alpha_composite(img.convert("RGBA"), overlay)

    # rounded mask (supersampled for smooth corners)
    mask = Image.new("L", (W * SS, H * SS), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, W * SS - 1, H * SS - 1], radius=RADIUS * SS, fill=255
    )
    mask = mask.resize((W, H), Image.LANCZOS)

    # border + inner hairline
    border = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    bd = ImageDraw.Draw(border)
    bd.rounded_rectangle([1, 1, W - 2, H - 2], radius=RADIUS, outline=(255, 255, 255, 64), width=2)
    bd.rounded_rectangle([3, 3, W - 4, H - 4], radius=RADIUS - 2, outline=(255, 255, 255, 18), width=1)
    border.putalpha(Image.composite(border.getchannel("A"), Image.new("L", (W, H), 0), mask))

    out = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    out = Image.alpha_composite(out, border)
    return out


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    cards = []
    for i, accent in enumerate(ACCENTS):
        card = build(accent, i)
        path = os.path.join(OUT_DIR, f"glass_{i + 1}.webp")
        card.save(path, "WEBP", quality=92, method=6)
        print("saved", path, os.path.getsize(path) // 1024, "KB")
        cards.append(card)

    # contact sheet 2 per row
    pad = 24
    cw, ch = W // 2, H // 2
    sheet = Image.new("RGB", (pad * 2 + cw, pad * 4 + ch * 7 // 2 * 2), (12, 12, 14)) if False else None
    cols = 2
    rows = (len(cards) + cols - 1) // cols
    sheet = Image.new("RGB", (pad * (cols + 1) + cw * cols, pad * (rows + 1) + ch * rows), (12, 12, 14))
    for i, card in enumerate(cards):
        small = card.resize((cw, ch), Image.LANCZOS)
        x = pad + (i % cols) * (cw + pad)
        y = pad + (i // cols) * (ch + pad)
        sheet.paste(small, (x, y), small)
    sheet.save(os.path.join(HERE, "glass_sheet.png"))
    print("sheet saved")


if __name__ == "__main__":
    main()


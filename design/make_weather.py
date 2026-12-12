"""Weather overlay layers for the widget (transparent WebP, 840x408)."""
import math
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "app", "src", "main", "res", "drawable-nodpi")

W, H = 840, 600
RADIUS = 84


def blank():
    return Image.new("RGBA", (W, H), (0, 0, 0, 0))


def rounded_mask():
    ss = 2
    mask = Image.new("L", (W * ss, H * ss), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, W * ss - 1, H * ss - 1], radius=RADIUS * ss, fill=255)
    return mask.resize((W, H), Image.LANCZOS)


MASK = rounded_mask()


def finish(img):
    out = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    out.paste(img, (0, 0), MASK)
    return out


def sun_glow():
    img = blank()
    glow = Image.new("L", (W, H), 0)
    d = ImageDraw.Draw(glow)
    cx, cy, r = W * 0.90, -H * 0.10, W * 0.55
    for i in range(24, 0, -1):
        rr = r * i / 24
        d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=int(8 + 34 * (1 - i / 24)))
    glow = glow.filter(ImageFilter.GaussianBlur(70))
    warm = Image.new("RGBA", (W, H), (255, 214, 150, 255))
    warm.putalpha(glow)
    img = Image.alpha_composite(img, warm)

    rays = Image.new("L", (W, H), 0)
    rd = ImageDraw.Draw(rays)
    for angle in range(-8, 60, 9):
        rad = math.radians(angle)
        length = W * 1.1
        x2 = cx - math.cos(rad) * length
        y2 = cy + math.sin(rad) * length
        rd.line([cx, cy, x2, y2], fill=10, width=26)
    rays = rays.filter(ImageFilter.GaussianBlur(26))
    ray_img = Image.new("RGBA", (W, H), (255, 236, 200, 255))
    ray_img.putalpha(rays)
    return finish(Image.alpha_composite(img, ray_img))


def stars():
    img = blank()
    d = ImageDraw.Draw(img)
    rng = np.random.default_rng(7)
    for _ in range(90):
        x = rng.uniform(0, W)
        y = rng.uniform(0, H * 0.75)
        r = rng.uniform(0.8, 2.4)
        a = int(rng.uniform(60, 190))
        d.ellipse([x, y, x + r, y + r], fill=(255, 255, 255, a))
    glow = Image.new("L", (W, H), 0)
    ImageDraw.Draw(glow).ellipse([W * 0.70, -H * 0.35, W * 1.15, H * 0.40], fill=70)
    glow = glow.filter(ImageFilter.GaussianBlur(60))
    moon = Image.new("RGBA", (W, H), (200, 220, 255, 255))
    moon.putalpha(glow)
    return finish(Image.alpha_composite(img, moon))


def clouds(count, alpha_base, spread_top=0.55, scale=1.0):
    img = blank()
    rng = np.random.default_rng(int(alpha_base) + count)
    for i in range(count):
        layer = Image.new("L", (W, H), 0)
        d = ImageDraw.Draw(layer)
        cx = rng.uniform(0.1, 0.95) * W
        cy = rng.uniform(0.02, spread_top) * H
        base_w = rng.uniform(0.18, 0.34) * W * scale
        base_h = base_w * rng.uniform(0.22, 0.34)
        for _ in range(7):
            ox = rng.uniform(-0.5, 0.5) * base_w
            oy = rng.uniform(-0.25, 0.25) * base_h
            w = base_w * rng.uniform(0.45, 0.9)
            h = base_h * rng.uniform(0.6, 1.1)
            d.ellipse([cx + ox - w / 2, cy + oy - h / 2, cx + ox + w / 2, cy + oy + h / 2],
                      fill=int(alpha_base * rng.uniform(0.6, 1.0)))
        layer = layer.filter(ImageFilter.GaussianBlur(18))
        tint = Image.new("RGBA", (W, H), (255, 255, 255, 255))
        tint.putalpha(layer)
        img = Image.alpha_composite(img, tint)
    return finish(img)


def rain(storm=False):
    img = blank()
    rng = np.random.default_rng(21)
    d = ImageDraw.Draw(img)
    for _ in range(220):
        x = rng.uniform(-40, W)
        y = rng.uniform(0, H)
        length = rng.uniform(18, 42)
        a = int(rng.uniform(25, 70))
        d.line([x, y, x - 9, y + length], fill=(210, 228, 255, a), width=int(rng.uniform(1, 2)))
    # puddles
    puddle = Image.new("L", (W, H), 0)
    pd = ImageDraw.Draw(puddle)
    for _ in range(9):
        cx = rng.uniform(0, W)
        cy = H - rng.uniform(6, 34)
        rw = rng.uniform(40, 150)
        rh = rng.uniform(5, 12)
        pd.ellipse([cx - rw, cy - rh, cx + rw, cy + rh], fill=55)
    puddle = puddle.filter(ImageFilter.GaussianBlur(6))
    water = Image.new("RGBA", (W, H), (190, 215, 255, 255))
    water.putalpha(puddle)
    img = Image.alpha_composite(img, water)

    if storm:
        flash = Image.new("L", (W, H), 0)
        fd = ImageDraw.Draw(flash)
        fd.polygon([(W * 0.62, 0), (W * 0.52, H * 0.45), (W * 0.60, H * 0.44), (W * 0.50, H)],
                   fill=120)
        flash = flash.filter(ImageFilter.GaussianBlur(10))
        bolt = Image.new("RGBA", (W, H), (225, 235, 255, 255))
        bolt.putalpha(flash)
        img = Image.alpha_composite(img, bolt)
        haze = Image.new("RGBA", (W, H), (150, 170, 220, 30))
        img = Image.alpha_composite(img, haze)
    return finish(img)


def snow(with_flakes=True):
    img = blank()
    rng = np.random.default_rng(5)
    if with_flakes:
        d = ImageDraw.Draw(img)
        for _ in range(150):
            x = rng.uniform(0, W)
            y = rng.uniform(0, H * 0.92)
            r = rng.uniform(1.0, 3.4)
            a = int(rng.uniform(90, 225))
            d.ellipse([x, y, x + r * 2, y + r * 2], fill=(255, 255, 255, a))
        for _ in range(10):  # ближние крупные хлопья — размытые
            x = rng.uniform(0, W)
            y = rng.uniform(0, H)
            r = rng.uniform(4, 8)
            flake = Image.new("RGBA", (W, H), (0, 0, 0, 0))
            ImageDraw.Draw(flake).ellipse([x, y, x + r * 2, y + r * 2], fill=(255, 255, 255, 70))
            img = Image.alpha_composite(img, flake.filter(ImageFilter.GaussianBlur(3)))

    drift = Image.new("L", (W, H), 0)
    dd = ImageDraw.Draw(drift)
    points = [(0, H)]
    base = H - 26
    step = W / 9
    for i in range(10):
        x = i * step
        y = base - abs(math.sin(i * 1.7)) * 22
        points.append((x, y))
    points.append((W, H))
    dd.polygon(points, fill=150)
    for i in range(9):
        cx = i * step + step / 2
        cy = base - abs(math.sin(i * 1.7)) * 18
        dd.ellipse([cx - step * 0.7, cy - 14, cx + step * 0.7, cy + 14], fill=170)
    drift = drift.filter(ImageFilter.GaussianBlur(9))
    snow_layer = Image.new("RGBA", (W, H), (250, 252, 255, 255))
    snow_layer.putalpha(drift)
    return finish(Image.alpha_composite(img, snow_layer))


def fog():
    img = blank()
    rng = np.random.default_rng(11)
    for i in range(6):
        band = Image.new("L", (W, H), 0)
        d = ImageDraw.Draw(band)
        y = H * (0.45 + i * 0.09)
        d.ellipse([-W * 0.2, y - 26, W * 1.2, y + 26], fill=int(rng.uniform(18, 34)))
        band = band.filter(ImageFilter.GaussianBlur(24))
        layer = Image.new("RGBA", (W, H), (235, 240, 245, 255))
        layer.putalpha(band)
        img = Image.alpha_composite(img, layer)
    return finish(img)


def main():
    os.makedirs(OUT, exist_ok=True)
    pieces = {
        "wx_clear_day": sun_glow(),
        "wx_clear_night": stars(),
        "wx_partly": clouds(4, 60, 0.5, 0.9),
        "wx_cloudy": clouds(7, 70, 0.75, 1.1),
        "wx_fog": fog(),
        "wx_rain": rain(),
        "wx_storm": rain(storm=True),
        "wx_snow": snow(True),
        "wx_snow_ground": snow(False),
    }
    for name, image in pieces.items():
        path = os.path.join(OUT, name + ".webp")
        image.save(path, "WEBP", quality=90, method=6)
        print("saved", name, os.path.getsize(path) // 1024, "KB")


if __name__ == "__main__":
    main()

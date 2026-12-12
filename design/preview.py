"""Faithful preview of the 4x3 widget: real backgrounds, weather layers, real metrics."""
import os

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
BG = os.path.join(HERE, "..", "app", "src", "main", "res", "drawable-nodpi")
FONTS = os.path.join(os.environ["WINDIR"], "Fonts")

S = 3  # px per dp
CARD_W, CARD_H = 280, 200

LIGHT = "segoeuil.ttf"
REGULAR = "segoeui.ttf"
SEMI = "seguisb.ttf"

ACCENTS = [
    (229, 72, 77), (255, 159, 10), (255, 214, 10), (48, 209, 88),
    (100, 210, 255), (191, 90, 242), (255, 100, 130),
]


def dp(v):
    return int(round(v * S))


def f(name, size_dp):
    return ImageFont.truetype(os.path.join(FONTS, name), dp(size_dp))


def draw_card(day_index, state):
    img = Image.open(os.path.join(BG, f"glass_{day_index}.webp")).convert("RGBA")
    scene = state.get("scene")
    if scene:
        overlay = Image.open(os.path.join(BG, scene + ".webp")).convert("RGBA")
        img = Image.alpha_composite(img, overlay)

    d = ImageDraw.Draw(img)
    accent = ACCENTS[day_index - 1]
    pad = dp(16)

    d.text((pad - dp(1), dp(13)), state["time"], font=f(LIGHT, 40), fill=(255, 255, 255, 255))
    d.text((img.width - pad, dp(16)), state["day"], font=f(SEMI, 11), fill=accent + (255,), anchor="ra")
    d.text((img.width - pad, dp(32)), state["date"], font=f(REGULAR, 9),
           fill=(255, 255, 255, 145), anchor="ra")

    d.text((pad, dp(64)), state["status"], font=f(REGULAR, 12.5), fill=(255, 255, 255, 235))
    if state.get("weather"):
        d.text((img.width - pad, dp(65)), state["weather"], font=f(REGULAR, 10.5),
               fill=(255, 255, 255, 170), anchor="ra")

    pill_top = dp(86)
    pill_h = dp(23)
    label = state["timing"]
    tw = d.textlength(label, font=f(REGULAR, 11))
    pill_w = int(tw + dp(24))
    d.rounded_rectangle([pad, pill_top, pad + pill_w, pill_top + pill_h],
                        radius=pill_h // 2, fill=(255, 255, 255, 33),
                        outline=(255, 255, 255, 56), width=max(1, dp(0.5)))
    d.text((pad + dp(12), pill_top + dp(4)), label, font=f(REGULAR, 11), fill=(255, 255, 255, 240))

    main = state.get("transport_main")
    if main:
        color = accent + (255,) if state.get("transport_urgent") else (255, 255, 255, 240)
        d.text((pad, dp(117)), main, font=f(SEMI, 15), fill=color)
    sub = state.get("transport_sub")
    if sub:
        d.text((pad, dp(138)), sub, font=f(REGULAR, 10.5), fill=(255, 255, 255, 165))

    x = pad
    for dot in state["dots"]:
        color = (255, 255, 255, 38) if dot == 0 else ((255, 255, 255, 120) if dot == 1 else accent + (255,))
        d.ellipse([x, dp(157), x + dp(3), dp(157) + dp(3)], fill=color)
        x += dp(3) + dp(5)
    return img


CARDS = [
    (1, dict(time="07:40", day="ПН", date="12 ГРУД", status="До уроків · 50 хв",
             timing="Вихід 08:09 · через 29 хв", weather="+2° · Ясно",
             scene="wx_clear_day",
             transport_main="Трол. 3 · 4 хв", transport_sub="Трол. 7 · 9 хв",
             dots=[0] * 7)),
    (4, dict(time="10:12", day="ЧТ", date="15 ГРУД", status="Перерва · 13 хв",
             timing="Дзвінок о 10:25", weather="+4° · Дощ",
             scene="wx_rain",
             transport_main="Трол. 7 · 2 хв", transport_urgent=True,
             dots=[1, 1] + [0] * 5)),
    (3, dict(time="08:45", day="СР", date="14 ГРУД", status="Зараз · Укр.мова",
             timing="До 09:15 · ще 30 хв", weather="-6° · Сніг",
             scene="wx_snow",
             transport_main="Авт. 12 · 9 хв", transport_sub="Трол. 3 · 14 хв",
             dots=[2, 0, 0, 0, 0, 0, 0])),
    (7, dict(time="11:35", day="НД", date="18 ГРУД", status="Сьогодні уроків немає",
             timing="Вихід у пн 08:09", weather="-6° · Сніг на землі",
             scene="wx_snow_ground",
             dots=[])),
]


def main():
    pad = dp(10)
    cw, ch = dp(CARD_W), dp(CARD_H)
    canvas = Image.new("RGB", (cw + pad * 2, pad + (ch + pad) * len(CARDS)), (10, 10, 12))
    for i, (day, state) in enumerate(CARDS):
        card = draw_card(day, state)
        canvas.paste(card, (pad, pad + i * (ch + pad)), card)
    out = os.path.join(HERE, "preview.png")
    canvas.save(out)
    print("saved", out, canvas.size)


if __name__ == "__main__":
    main()

"""All seven weekday variants of the widget, side by side."""
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from preview import CARD_H, CARD_W, draw_card, dp  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))

DAYS = [
    ("ПН", "12 ГРУД", True), ("ВТ", "13 ГРУД", True), ("СР", "14 ГРУД", True),
    ("ЧТ", "15 ГРУД", True), ("ПТ", "16 ГРУД", True), ("СБ", "17 ГРУД", False),
    ("НД", "18 ГРУД", False),
]

cards = []
for index, (day, date, school) in enumerate(DAYS, start=1):
    if school:
        state = dict(
            time="07:40", day=day, date=date,
            status="До уроків · 50 хв",
            timing="Вихід 08:09 · через 29 хв",
            weather="+2° · Ясно",
            scene="wx_clear_day",
            transport_main="Трол. 3 · 4 хв",
            dots=[0, 0, 0, 0, 0, 0, 0],
        )
    else:
        state = dict(
            time="11:35", day=day, date=date,
            status="Сьогодні уроків немає",
            timing="Вихід у пн 08:09",
            weather="+2° · Ясно",
            scene="wx_clear_day",
            dots=[],
        )
    cards.append(draw_card(index, state))

pad = dp(10)
cw, ch = dp(CARD_W), dp(CARD_H)
cols = 2
rows = (len(cards) + cols - 1) // cols
canvas = Image.new("RGB", (pad + (cw + pad) * cols, pad + (ch + pad) * rows), (10, 10, 12))
for i, card in enumerate(cards):
    x = pad + (i % cols) * (cw + pad)
    y = pad + (i // cols) * (ch + pad)
    canvas.paste(card, (x, y), card)

out = os.path.join(HERE, "days.png")
canvas.save(out)
print("saved", out, canvas.size)

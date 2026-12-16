"""Builds a fake camera frame (store shelf + Indian price tag) for screenshot tests."""
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import os, random
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
F = os.path.join(ROOT, "app/src/main/res/font")
W, H = 1233, 2673
random.seed(3)
img = Image.new("RGB", (W, H), (40, 34, 30))
d = ImageDraw.Draw(img)
# warm store lighting gradient
for y in range(H):
    t = y / H
    d.line([(0, y), (W, y)], fill=(int(70 - 30*t), int(58 - 26*t), int(50 - 22*t)))
# shelves with boxed products
for row, y0 in enumerate([180, 900, 1650, 2350]):
    d.rectangle([0, y0 + 520, W, y0 + 560], fill=(170, 160, 150))
    x = -40
    while x < W:
        w = random.randint(160, 280); h = random.randint(300, 500)
        col = random.choice([(30, 60, 110), (200, 60, 50), (240, 240, 235), (25, 25, 28), (90, 160, 140), (230, 180, 60)])
        d.rounded_rectangle([x, y0 + 520 - h, x + w - 12, y0 + 520], 14, fill=col)
        d.rectangle([x + 20, y0 + 520 - h + 40, x + w - 40, y0 + 520 - h + 80], fill=tuple(min(255, c + 60) for c in col))
        x += w
img = img.filter(ImageFilter.GaussianBlur(9))
d = ImageDraw.Draw(img)
# The price tag (sharp, in focus)
tag = [250, 1060, 990, 1520]
shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0)); sd = ImageDraw.Draw(shadow)
sd.rounded_rectangle([tag[0]+14, tag[1]+24, tag[2]+14, tag[3]+24], 26, fill=(0, 0, 0, 140))
img.paste(Image.alpha_composite(img.convert("RGBA"), shadow.filter(ImageFilter.GaussianBlur(18))).convert("RGB"))
d = ImageDraw.Draw(img)
d.rounded_rectangle(tag, 26, fill=(250, 248, 242))
d.rectangle([tag[0], tag[1], tag[2], tag[1] + 90], fill=(220, 38, 38))
f = lambda name, s: ImageFont.truetype(os.path.join(F, name), s)
d.text((tag[0] + 36, tag[1] + 18), "SPECIAL OFFER", font=f("inter_tight_bold.ttf", 46), fill="white")
d.text((tag[0] + 36, tag[1] + 120), "boAt Airdopes 141 TWS", font=f("inter_tight_semibold.ttf", 50), fill=(20, 20, 24))
d.text((tag[0] + 36, tag[1] + 184), "Bluetooth Earbuds · Black", font=f("inter_tight_regular.ttf", 36), fill=(90, 90, 96))
d.text((tag[0] + 36, tag[1] + 260), "MRP", font=f("inter_tight_medium.ttf", 44), fill=(90, 90, 96))
d.text((tag[0] + 150, tag[1] + 228), "₹1,299", font=f("inter_tight_bold.ttf", 130), fill=(15, 15, 18))
d.text((tag[0] + 36, tag[1] + 400), "Incl. of all taxes", font=f("inter_tight_regular.ttf", 30), fill=(120, 120, 126))
img.save(os.path.join(ROOT, "app/src/test/resources/scene.jpg"), quality=90)
# price bbox for the test (left, top, right, bottom)
bb = d.textbbox((tag[0] + 150, tag[1] + 228), "₹1,299", font=f("inter_tight_bold.ttf", 130))
print("price box", bb)

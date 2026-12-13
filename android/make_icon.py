#!/usr/bin/env python3
"""Ícone do Um! Vira: metade clara / metade escura, cartas a virar, 'VIRA'."""
import os
from PIL import Image, ImageDraw, ImageFont

APP = os.path.dirname(os.path.abspath(__file__))
S = 1024
def _find_font():
    """Fonte bold do sistema (DejaVu ou equivalente), sem caminhos pessoais."""
    candidates = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
        "/usr/share/fonts/TTF/DejaVuSans-Bold.ttf",
        "/usr/share/fonts/dejavu/DejaVuSans-Bold.ttf",
        "/Library/Fonts/Arial Bold.ttf",
        "C:\\Windows\\Fonts\\arialbd.ttf",
    ]
    for path in candidates:
        if os.path.exists(path):
            return path
    return None  # Pillow usa a fonte incorporada como último recurso


FONT = _find_font()


def load_font(size):
    if FONT:
        return ImageFont.truetype(FONT, size)
    try:
        return ImageFont.load_default(size=size)
    except TypeError:
        return ImageFont.load_default()


def rounded(draw, box, radius, **kw):
    draw.rounded_rectangle(box, radius=radius, **kw)


def make_card(color, symbol, dark):
    w, h = 380, 560
    card = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(card)
    frame = (16, 16, 24, 255) if dark else (255, 255, 255, 255)
    rounded(d, (6, 6, w - 6, h - 6), 52, fill=frame,
            outline=(142, 107, 200, 255) if dark else None, width=6 if dark else 1)
    rounded(d, (26, 26, w - 26, h - 26), 40, fill=color + (255,))
    oval = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    od = ImageDraw.Draw(oval)
    od.ellipse((w * 0.08, h * 0.20, w * 0.92, h * 0.80), fill=frame)
    oval = oval.rotate(24, resample=Image.BICUBIC, center=(w / 2, h / 2))
    card.alpha_composite(oval)
    d = ImageDraw.Draw(card)
    font = load_font(175 if len(symbol) == 1 else 140)
    d.text((w / 2, h / 2), symbol, font=font, fill=color + (255,), anchor="mm")
    small = load_font(60)
    corner = (255, 255, 255, 255)
    d.text((58, 62), symbol, font=small, fill=corner, anchor="mm")
    d.text((w - 58, h - 62), symbol, font=small, fill=corner, anchor="mm")
    return card


def build():
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # metade clara (azul-petróleo luminoso) / metade escura (negro roxo)
    for y in range(S):
        t = y / S
        d.line([(0, y), (S // 2, y)],
               fill=(int(20 + 10 * t), int(80 + 27 * t), int(126 + 12 * t), 255))
        d.line([(S // 2, y), (S, y)],
               fill=(int(7 + 20 * t), int(3 + 7 * t), int(15 + 25 * t), 255))
    for i in range(46):
        x = (i * 173) % S
        y = (i * 311) % S
        col = (255, 122, 192, 120) if x > S // 2 else (255, 214, 120, 110)
        d.ellipse((x, y, x + 7, y + 7), fill=col)
    d.rectangle((S // 2 - 4, 0, S // 2 + 4, S), fill=(255, 201, 77, 220))

    cards = [((214, 40, 57), "7", False, 24, -265),
             ((245, 176, 0), "⟳", False, 8, -92),
             ((0, 168, 168), "⟳", True, -8, 92),
             ((123, 31, 162), "+5", True, -24, 265)]
    for color, symbol, dark, angle, offset in cards:
        card = make_card(color, symbol, dark)
        rotated = card.rotate(angle, resample=Image.BICUBIC, expand=True)
        cx = S // 2 + offset
        cy = int(S * 0.52)
        img.alpha_composite(rotated, (cx - rotated.width // 2, cy - rotated.height // 2))

    d = ImageDraw.Draw(img)
    rounded(d, (S * 0.22, S * 0.78, S * 0.78, S * 0.94), 70, fill=(12, 18, 38, 235),
            outline=(255, 205, 84, 255), width=8)
    font = load_font(118)
    d.text((S / 2, S * 0.862), "VIRA", font=font, fill=(255, 255, 255, 255), anchor="mm")
    return img


def main():
    icon = build()
    os.makedirs(os.path.join(APP, "assets"), exist_ok=True)
    icon.save(os.path.join(APP, "assets", "icon_source.png"))
    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for name, size in densities.items():
        folder = os.path.join(APP, "res", "mipmap-" + name)
        os.makedirs(folder, exist_ok=True)
        icon.resize((size, size), Image.LANCZOS).save(os.path.join(folder, "ic_launcher.png"))
    fg = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    inner = icon.resize((int(S * 0.78), int(S * 0.78)), Image.LANCZOS)
    fg.alpha_composite(inner, (int(S * 0.11), int(S * 0.11)))
    folder = os.path.join(APP, "res", "mipmap-xxxhdpi")
    fg.resize((432, 432), Image.LANCZOS).save(os.path.join(folder, "ic_launcher_foreground.png"))
    values = os.path.join(APP, "res", "values")
    os.makedirs(values, exist_ok=True)
    with open(os.path.join(values, "colors.xml"), "w", encoding="utf-8") as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
                '    <color name="ic_launcher_background">#0D1B3E</color>\n</resources>\n')
    print("Ícone Um! Vira gerado.")


if __name__ == "__main__":
    main()

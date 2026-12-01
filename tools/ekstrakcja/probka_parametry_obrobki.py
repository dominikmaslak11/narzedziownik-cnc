#!/usr/bin/env python3
"""Arkusz do sprawdzenia: wycinki tabel gwintowania i wiercenia obok odczytanych wartości.

Użycie: python3 -I probka_parametry_obrobki.py GWINTY.json WIERCENIE.json KENNAMETAL.pdf ISCAR_HOLE.pdf WYNIK.png
"""
import json
import pathlib
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

DPI = 140


def main(threads, drilling, kennametal, iscar, out):
    threads, drilling = json.load(open(threads, encoding="utf-8")), json.load(open(drilling, encoding="utf-8"))
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 19)
    blocks = []
    with tempfile.TemporaryDirectory() as tmp:
        def crop(pdf, page, box):
            png = pathlib.Path(tmp) / "s"
            subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-f", str(page), "-l", str(page), "-singlefile", pdf,
                            str(png)], check=True, stderr=subprocess.DEVNULL)
            return Image.open(png.with_suffix(".png")).convert("RGB").crop(tuple(int(v * DPI / 72) for v in box))

        def block(image, text):
            lines = text.split("\n")
            sheet = Image.new("RGB", (max(image.width, 1100), image.height + 28 * len(lines) + 24), "white")
            sheet.paste(image, (0, 0))
            ImageDraw.Draw(sheet).multiline_text((8, image.height + 10), text, font=font, fill="black")
            blocks.append(sheet)

        values = [f"M{t['pitch']} {t['side']}: " + "  ".join(f"{p:.3f}" for p in t["passes"]) + f"   razem {t['total']:.3f}"
                  for t in threads["infeed"] if t["standard"] == "M" and t["side"] == "ext" and t["pitch"] in ("1.50", "2.50")]
        block(crop(kennametal, 686, (655, 50, 1160, 425)), "1. Gwint metryczny zewnętrzny, odczytane:\n" + "\n".join(values))
        speed = [f"{s['material']}: " + ", ".join(f"{g} {v[0]}–{v[1]}" for g, v in s["grades"].items())
                 for s in threads["speeds"][:3]]
        block(crop(kennametal, 680, (30, 70, 490, 300)), "2. Prędkości gwintowania (pierwsze wiersze):\n" + "\n".join(speed))
        table = drilling["tables"][1]
        rows = [f"mat. {m['no']}: vc {m['vc'][0]:g}–{m['vc'][1]:g}   " +
                "   ".join(f"{f['min']:g}–{f['max']:g}" for f in m["feeds"])
                for m in table["materials"] if m["no"] in (1, 2, 3, 14, 17, 37, 38)]
        block(crop(iscar, table["page"], (30, 60, 560, 760)),
              "3. Wiertła węglikowe ⌀ 3–20, odczytane (materiały bez prędkości w wierszu pominięte):\n" + "\n".join(rows))
    sheet = Image.new("RGB", (max(b.width for b in blocks), sum(b.height + 10 for b in blocks)), (80, 80, 80))
    top = 0
    for b in blocks:
        sheet.paste(b, (0, top))
        top += b.height + 10
    sheet.save(out)
    print(out, sheet.size)


if __name__ == "__main__":
    main(*sys.argv[1:6])

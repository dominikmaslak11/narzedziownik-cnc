#!/usr/bin/env python3
"""Arkusz do sprawdzenia: tabele głowic z katalogu obok przykładowych odczytów.

Użycie: python3 -I probka_glowice.py GLOWICE.json ISCAR_HOLE.pdf WYNIK.png
"""
import json
import pathlib
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

DPI = 130
# (tytuł, strona, wycinek w punktach, przykłady: wzorzec tabeli, średnica, numer materiału)
BLOCKS = [
    ("QCP (kolumny jak SUMO-CHAM-IQ)", 77, (30, 50, 560, 700), [("^QCP ", 12.0, 2), ("^QCP ", 20.0, 7)]),
    ("ICG", 78, (30, 50, 560, 500), [("^ICG ", 16.0, 7), ("^ICG ", 20.0, 14)]),
    ("QUICK-3-CHAM: F3P i F3B", 101, (30, 50, 560, 500), [("^F3P ", 14.0, 2), ("^F3B ", 20.0, 15)]),
    ("IHP-BD", 104, (30, 540, 575, 815), [("^IHP .*-BD", 14.0, 1), ("^IHP .*-BD", 20.0, 7)]),
    ("IFHP-BD", 105, (30, 450, 400, 800), [("^IFHP ", 34.0, 2)]),
    ("HFP-IQ i IFP-IQ", 111, (30, 90, 290, 500), [("^HFP ", 36.0, 15), ("^IFP ", 36.0, 15), ("^IFP ", 36.0, 36)]),
    ("CHAM-DRILL: IDI", 141, (30, 50, 575, 800), [("^IDI .*-SG", 12.0, 2), ("^IDI .*-SG", 18.0, 14), ("^IDI .*-SK", 14.0, 16)]),
]


def example(tables, pattern, diameter, number):
    table = next(t for t in tables if t.get("codes") == pattern)
    m = next(m for m in table["materials"] if m["no"] == number)
    f = next(f for f in m["feeds"] if f["from"] - .001 <= diameter < f["to"] + .0999)
    speed = f"{m['vc'][0]:g}–{m['vc'][1]:g}" + (f" (zalecana {m['vcStart']:g})" if "vcStart" in m else "")
    feed = f"{f['min']:g}–{f['max']:g}" + (f" (zalecany {f['start']:g})" if "start" in f else "")
    name = table["title"].replace("Głowice Iscar ", "")
    return f"{name}, ⌀ {diameter:g}, materiał nr {number}:  vc {speed} m/min,  f {feed} mm/obr"


def main(data, pdf, out):
    tables = json.load(open(data, encoding="utf-8"))["tables"]
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 18)
    blocks = []
    with tempfile.TemporaryDirectory() as tmp:
        for index, (title, page, box, examples) in enumerate(BLOCKS, 1):
            png = pathlib.Path(tmp) / "s"
            subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-f", str(page), "-l", str(page), "-singlefile", pdf,
                            str(png)], check=True, stderr=subprocess.DEVNULL)
            crop = Image.open(png.with_suffix(".png")).convert("RGB").crop(tuple(int(v * DPI / 72) for v in box))
            lines = [f"{index}. {title} – strona {page} pliku PDF. Odczytane przez program:"]
            lines += [example(tables, *e) for e in examples]
            sheet = Image.new("RGB", (max(crop.width, 1100), crop.height + 27 * len(lines) + 24), "white")
            sheet.paste(crop, (0, 0))
            ImageDraw.Draw(sheet).multiline_text((8, crop.height + 10), "\n".join(lines), font=font, fill="black")
            blocks.append(sheet)
    sheet = Image.new("RGB", (max(b.width for b in blocks), sum(b.height + 10 for b in blocks)), (80, 80, 80))
    top = 0
    for b in blocks:
        sheet.paste(b, (0, top))
        top += b.height + 10
    sheet.save(out)
    print(out, sheet.size)


if __name__ == "__main__":
    main(*sys.argv[1:4])

#!/usr/bin/env python3
"""Arkusz do sprawdzenia: wycinki tabel katalogu Akko i odczytane z nich wartości.

Użycie: python3 -I probka_akko.py WIERTLA.json AKKO_INSERT_CATALOG.pdf WYNIK.png
"""
import json
import pathlib
import random
import re
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

DPI = 170
S = DPI / 72


def main(data, pdf, out):
    items = json.load(open(data, encoding="utf-8"))["items"]
    pick = random.Random(2026)
    bodies = [i for i in items if i["type"] == "body"]
    chosen = pick.sample([i for i in bodies if "caution" not in i], 8) + [i for i in bodies if "caution" in i]
    chosen += pick.sample([i for i in items if i["type"] == "insert"], 3)
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 19)
    strips = []
    with tempfile.TemporaryDirectory() as tmp:
        for n, item in enumerate(chosen, 1):
            png = pathlib.Path(tmp) / f"s{item['page']}"
            if not png.with_suffix(".png").exists():
                subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-f", str(item["page"]), "-l", str(item["page"]),
                                "-singlefile", pdf, str(png)], check=True)
            page = Image.open(png.with_suffix(".png")).convert("RGB")
            xml = subprocess.run(["pdftotext", "-bbox", "-f", str(item["page"]), "-l", str(item["page"]), pdf, "-"],
                                 capture_output=True, check=True).stdout.decode()
            word = "OAL" if item["type"] == "body" else "EDP"
            head_y = max(float(y) for y in re.findall(rf'yMin="([\d.]+)"[^>]*>{word}</word>', xml) if float(y) < item["y"])
            crop = lambda a, b: page.crop((0, int(a * S), page.width, int(b * S)))
            head = crop(head_y - (30 if item["type"] == "body" else 4), head_y + 9)
            half = 5 if item["type"] == "body" else 9
            row = crop(item["y"] - half, item["y"] + half)
            if item["type"] == "body":
                keys = ["DC", "DCONMS", "OAL", "LU", "LS", "XMAX", "DCMAX", "MIID"]
            else:
                keys = ["FEED"]
            values = "   ".join(f"{k}={item[k]}" for k in keys if k in item)
            strip = Image.new("RGB", (page.width, head.height + row.height + 76), "white")
            strip.paste(head, (0, 0))
            strip.paste(row, (0, head.height + 4))
            draw = ImageDraw.Draw(strip)
            draw.rectangle([0, head.height + 2, page.width - 1, head.height + row.height + 6], outline="red", width=2)
            warn = "   ⚠ niespójność w samym katalogu" if "caution" in item else ""
            draw.multiline_text((8, head.height + row.height + 14),
                                f"{n}. str.{item['page']}  {item['code']}{warn}\nodczytane: {values}", font=font, fill="black")
            strips.append(strip)
    sheet = Image.new("RGB", (strips[0].width, sum(s.height + 8 for s in strips)), (80, 80, 80))
    top = 0
    for s in strips:
        sheet.paste(s, (0, top))
        top += s.height + 8
    sheet.save(out)
    print(len(strips), out, sheet.size)


if __name__ == "__main__":
    main(*sys.argv[1:4])

#!/usr/bin/env python3
"""Losowe wiertła: wycinek tabeli katalogu i odczytane wartości.

Użycie: python3 -I probka_wiertla.py WIERTLA.json HOLE_MAKING_CATALOG.pdf KATALOG_WYJSCIOWY [ile_na_typ]
"""
import collections
import json
import pathlib
import random
import re
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

DPI = 150
S = DPI / 72
SHOW = ["DC", "DCN", "DCX", "IC", "LU", "OAL", "DCONMS", "SSC", "LF", "S", "RE", "MIID",
        "operations", "w", "r", "tmax", "Dmin", "Damin", "P", "d", "l1", "l2", "seats"]


def main(data, pdf, out, per_kind="4"):
    items = json.load(open(data, encoding="utf-8"))["items"]
    out = pathlib.Path(out)
    out.mkdir(parents=True, exist_ok=True)
    pick = random.Random(2026)
    kinds = collections.defaultdict(list)
    for item in items:
        kinds[item["type"]].append(item)
    chosen = [i for k in sorted(kinds) for i in pick.sample(kinds[k], int(per_kind))]
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 17)
    strips = []
    with tempfile.TemporaryDirectory() as tmp:
        for n, item in enumerate(chosen, 1):
            png = pathlib.Path(tmp) / f"s{item['page']}"
            if not png.with_suffix(".png").exists():
                subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-f", str(item["page"]), "-l", str(item["page"]),
                                "-singlefile", pdf, str(png)], check=True, stderr=subprocess.DEVNULL)
            page = Image.open(png.with_suffix(".png")).convert("RGB")
            xml = subprocess.run(["pdftotext", "-bbox", "-f", str(item["page"]), "-l", str(item["page"]), pdf, "-"],
                                 capture_output=True, check=True).stdout.decode()
            heads = [(float(x), float(y)) for x, y in re.findall(
                r'<word xMin="([\d.]+)" yMin="([\d.]+)"[^>]*>(?:Designation|Bestellnummer)</word>', xml) if float(y) < item["y"]]
            x, y = max(heads, key=lambda h: h[1])
            width = page.width - int((x - 6) * S) - 30
            crop = lambda a, b: page.crop((int((x - 6) * S), int(a * S), int((x - 6) * S) + width, int(b * S)))
            head, row = crop(y - 40, y + 14), crop(item["y"] - 4.6, item["y"] + 5)
            values = "  ".join(f"{k}={item[k]}" for k in SHOW if k in item)
            extra = f"  gatunki={','.join(item['grades'])}" if "grades" in item else ""
            strip = Image.new("RGB", (max(width, 1100), head.height + row.height + 66), "white")
            draw = ImageDraw.Draw(strip)
            strip.paste(head, (0, 0))
            strip.paste(row, (0, head.height + 4))
            draw.rectangle([0, head.height + 2, width - 1, head.height + row.height + 6], outline="red", width=2)
            draw.multiline_text((6, head.height + row.height + 12),
                                f"{n}. [{item['type']} str.{item['page']}] {item['code']}\n{values}{extra}"
                                + (f"  chłodzenie={item['coolant']}  xD={item.get('ratio')}" if "coolant" in item else ""),
                                font=font, fill="black")
            strips.append(strip)
    parts = ["<!doctype html><meta charset=utf-8><title>Wiertła – sprawdzenie</title><body><h1>Wiertła: sprawdzenie</h1>"]
    for sheet, start in enumerate(range(0, len(strips), 8), 1):
        part = strips[start:start + 8]
        image = Image.new("RGB", (max(s.width for s in part), sum(s.height + 8 for s in part)), (90, 90, 90))
        top = 0
        for s in part:
            image.paste(s, (0, top))
            top += s.height + 8
        image.save(out / f"arkusz{sheet}.png")
        parts.append(f"<p><img src='arkusz{sheet}.png' style='max-width:100%'></p>")
    (out / "sprawdzenie.html").write_text("".join(parts), encoding="utf-8")
    print(len(strips), out / "sprawdzenie.html")


if __name__ == "__main__":
    main(*sys.argv[1:])

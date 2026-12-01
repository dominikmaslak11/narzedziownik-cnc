#!/usr/bin/env python3
"""Arkusz do sprawdzenia części mocujących: wycinek tabeli katalogu i odczytane wartości.

Użycie: python3 -I probka_czesci.py CZESCI.json KATALOG_PDF_KATALOG WYNIK.png [ile]
"""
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


def main(data, folder, out, count="5"):
    root = json.load(open(data, encoding="utf-8"))
    chosen = random.Random(2026).sample(root["items"], int(count))
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 18)
    strips = []
    with tempfile.TemporaryDirectory() as tmp:
        for n, item in enumerate(chosen, 1):
            pdf = str(next(pathlib.Path(folder).rglob(item["catalog"])))
            page_no = str(item["page"])
            png = pathlib.Path(tmp) / f"s{n}"
            subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-f", page_no, "-l", page_no, "-singlefile", pdf, str(png)],
                           check=True, stderr=subprocess.DEVNULL)
            page = Image.open(png.with_suffix(".png")).convert("RGB")
            xml = subprocess.run(["pdftotext", "-bbox", "-f", page_no, "-l", page_no, pdf, "-"], capture_output=True,
                                 check=True).stdout.decode("utf-8", "replace")
            words = [(float(x), float(y), t) for x, y, t in
                     re.findall(r'<word xMin="([-\d.]+)" yMin="([-\d.]+)"[^>]*>([^<]*)</word>', xml)]
            left, right = 0, page.width
            if root["maker"] == "Kennametal":
                x = next((x for x, y, t in words if t == item.get("order")), 0)
                if page.width > 1500:
                    left, right = (0, page.width // 2) if x < 600 else (page.width // 2, page.width)
                header = [y for x2, y, t in words if t == "order" and y < item["y"] and left <= x2 * S < right]
                top, height = (max(header) - 6 if header else item["y"] - 60), 34
            else:
                spare = [y for x, y, t in words if t == "Spare"]
                if root["maker"] == "Horn":
                    # Tabela części Horna stoi pod tabelą wymiarów.
                    top, height = min(spare), 75
                else:
                    above = [y for y in spare if y < item["y"]]
                    top = max(above) - 4 if above else item["y"] - 90
                    height = 75 if root["maker"] == "Akko" else 36
            crop = lambda a, b: page.crop((left, max(0, int(a * S)), right, int(b * S)))
            head = crop(top, top + height)
            row = crop(item["y"] - 6, item["y"] + 7)
            values = ";  ".join(f"{r}: {c}" for r, c in item["parts"])
            lines, current = [], ""
            for piece in values.split(";  "):
                if len(current) + len(piece) > 95:
                    lines.append(current)
                    current = ""
                current += piece + ";  "
            lines.append(current)
            first, second = (row, head) if root["maker"] == "Horn" else (head, row)
            strip = Image.new("RGB", (right - left, first.height + second.height + 40 + 26 * (len(lines) + 1)), "white")
            strip.paste(first, (0, 0))
            strip.paste(second, (0, first.height + 6))
            draw = ImageDraw.Draw(strip)
            y0 = 0 if root["maker"] == "Horn" else first.height + 4
            draw.rectangle([0, y0, right - left - 1, y0 + row.height + 3], outline="red", width=2)
            draw.multiline_text((8, first.height + second.height + 14),
                                f"{n}. {root['maker']} str.{page_no}  {item['tool']}\n" + "\n".join(lines),
                                font=font, fill="black")
            strips.append(strip)
    width = max(s.width for s in strips)
    sheet = Image.new("RGB", (width, sum(s.height + 8 for s in strips)), (80, 80, 80))
    top = 0
    for strip in strips:
        sheet.paste(strip, (0, top))
        top += strip.height + 8
    sheet.save(out)
    print(out, sheet.size)


if __name__ == "__main__":
    main(*sys.argv[1:])

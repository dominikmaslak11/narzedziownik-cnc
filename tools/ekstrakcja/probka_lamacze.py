#!/usr/bin/env python3
"""Wszystkie łamacze: wycinek wiersza z katalogu obok odczytanych wartości.

Użycie: python3 -I probka_lamacze.py LAMACZE.json KENNAMETAL.pdf KATALOG_WYJSCIOWY
"""
import json
import pathlib
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

DPI = 150
S = DPI / 72


def main(data, pdf, out):
    rows = json.load(open(data, encoding="utf-8"))["rows"]
    out = pathlib.Path(out)
    out.mkdir(parents=True, exist_ok=True)
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 22)
    strips = []
    with tempfile.TemporaryDirectory() as tmp:
        for r in rows:
            png = pathlib.Path(tmp) / f"s{r['page']}"
            if not png.with_suffix(".png").exists():
                subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-f", str(r["page"]), "-l", str(r["page"]),
                                "-singlefile", pdf, str(png)], check=True, stderr=subprocess.DEVNULL)
            row = Image.open(png.with_suffix(".png")).convert("RGB").crop(tuple(int(v * S) for v in r["box"]))
            strip = Image.new("RGB", (row.width + 560, row.height + 4), "black")
            strip.paste(row, (0, 0))
            text = (f"{r['style']}  {' '.join(r['materials'])}\nf  {r['f_min']} – {r['f_max']}\n"
                    f"ap {r['ap_min']} – {r['ap_max']}" + ("\nWYKRES SIĘ RÓŻNI" if r.get("chart_mismatch") else ""))
            ImageDraw.Draw(strip).multiline_text((row.width + 14, 10), text, font=font,
                                                 fill="orange" if r.get("chart_mismatch") else "white")
            strips.append(strip)
    html = ["<!doctype html><meta charset=utf-8><title>Łamacze – sprawdzenie</title>"
            "<body style='background:#222;color:#eee;font:15px sans-serif'><h1>Łamacze wióra: posuw i głębokość</h1>"
            "<p>Po lewej wiersz z katalogu, po prawej odczytane wartości. Kolejność kwadratów: P M K N S H.</p>"]
    for sheet, start in enumerate(range(0, len(strips), 10), 1):
        part = strips[start:start + 10]
        image = Image.new("RGB", (max(s.width for s in part), sum(s.height for s in part)), "black")
        y = 0
        for s in part:
            image.paste(s, (0, y))
            y += s.height
        image.save(out / f"arkusz{sheet}.png")
        html.append(f"<p><img src='arkusz{sheet}.png' style='max-width:100%'></p>")
    (out / "sprawdzenie.html").write_text("".join(html), encoding="utf-8")
    print(out / "sprawdzenie.html", len(strips))


if __name__ == "__main__":
    main(*sys.argv[1:4])

#!/usr/bin/env python3
"""Strona do ręcznego sprawdzenia: losowe rekordy obok wycinków katalogu.

Użycie: python3 -I probka.py DANE.json KATALOG.pdf KATALOG_WYJSCIOWY
"""
import html
import importlib.util
import json
import pathlib
import random
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw

spec = importlib.util.spec_from_file_location("extract", pathlib.Path(__file__).with_name("sandvik_toczenie.py"))
extract = importlib.util.module_from_spec(spec)
spec.loader.exec_module(extract)

DPI = 170
SCALE = DPI / 72
LABELS = {"SSC": "Rozmiar gniazda/płytki", "LE": "Krawędź skrawająca [mm]", "S": "Grubość [mm]",
          "RE": "Promień [mm]", "IC": "Okrąg wpisany [mm]", "LF": "Długość [mm]", "WF": "Wymiar WF [mm]",
          "H": "Wysokość trzonka [mm]", "B": "Szerokość trzonka [mm]", "DCONMS": "Średnica chwytu [mm]",
          "MIID": "Płytka wzorcowa"}


def crop(pdf, record, folder):
    page = record["page"]
    png = folder / f"s{page}"
    if not png.with_suffix(".png").exists():
        subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-f", str(page), "-l", str(page), "-singlefile", pdf, str(png)], check=True)
    xml = subprocess.run(["pdftotext", "-bbox", "-f", str(page), "-l", str(page), pdf, "-"], capture_output=True, check=True).stdout.decode()
    words = [extract.Word(*map(float, m.groups()[:4]), m[5]) for m in extract.WORD.finditer(xml)]
    head = max((w for w in words if w.text == "Ordering" and w.y0 < record["y"]), key=lambda w: w.y0)
    image = Image.open(png.with_suffix(".png")).convert("RGB")
    box = lambda top, bottom: image.crop((int((head.x0 - 4) * SCALE), int(top * SCALE), int(575 * SCALE), int(bottom * SCALE)))
    upper, row = box(head.y0 - 48, head.y0 + 20), box(record["y"] - 3, record["y"] + 12)
    out = Image.new("RGB", (upper.width, upper.height + row.height + 4), "white")
    out.paste(upper, (0, 0))
    out.paste(row, (0, upper.height + 4))
    ImageDraw.Draw(out).rectangle([0, upper.height + 2, out.width - 1, out.height - 1], outline="red", width=3)
    return out


def describe(record):
    rows = [(LABELS[k], record[k]) for k in LABELS if k in record]
    if "grades" in record:
        for iso in "PMKNSHO":
            marks = [g["grade"] + (" (pierwszy wybór)" if g["first"] else "") for g in record["grades"] if g["iso"] == iso]
            if marks:
                rows.append((f"Gatunki {iso}", ", ".join(marks)))
    return "".join(f"<tr><th>{html.escape(k)}</th><td>{html.escape(str(v))}</td></tr>" for k, v in rows)


def main(data, pdf, out):
    data = json.load(open(data, encoding="utf-8"))
    out = pathlib.Path(out)
    out.mkdir(parents=True, exist_ok=True)
    pick = random.Random(2026)
    chosen = [("Oprawka", r) for r in pick.sample(data["holders"], 12)] + [("Płytka", r) for r in pick.sample(data["inserts"], 12)]
    parts = ["<!doctype html><meta charset=utf-8><title>Próbka danych Sandvik</title><style>"
             "body{font:15px sans-serif;max-width:1200px;margin:auto;padding:16px}img{max-width:100%;border:1px solid #ccc}"
             "th{text-align:left;padding-right:16px;color:#555}section{border-top:2px solid #ddd;padding:12px 0}</style>"
             "<h1>Próbka danych: Sandvik, toczenie 26.2</h1><p>Porównaj tabelę pod nagłówkiem z wierszem w czerwonej ramce. "
             "Zanotuj numery pozycji, w których coś się nie zgadza.</p>"]
    with tempfile.TemporaryDirectory() as tmp:
        for i, (kind, record) in enumerate(chosen, 1):
            crop(pdf, record, pathlib.Path(tmp)).save(out / f"{i}.png")
            parts.append(f"<section><h2>{i}. {kind}: {html.escape(record['code'])}</h2><p>{html.escape(record['family'])} – "
                         f"strona {record['page']} pliku PDF</p><img src='{i}.png' alt='wiersz katalogu'><table>{describe(record)}</table></section>")
    (out / "sprawdzenie.html").write_text("".join(parts), encoding="utf-8")
    print(out / "sprawdzenie.html")


if __name__ == "__main__":
    main(*sys.argv[1:4])

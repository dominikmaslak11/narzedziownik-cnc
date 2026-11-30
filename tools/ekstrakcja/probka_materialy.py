#!/usr/bin/env python3
"""Strona do ręcznego sprawdzenia listy materiałów: wiersze z katalogu obok wyciągniętych danych.

Użycie: python3 -I probka_materialy.py MATERIALY.json KENNAMETAL.pdf KATALOG_WYJSCIOWY
"""
import html
import json
import pathlib
import random
import re
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw

DPI = 220
SCALE = DPI / 72
FIELDS = ["AISI", "DIN", "BTS", "JIS", "UNS", "EN", "AFNOR", "UNI", "SIS", "SAE", "ASTM", "number", "reference"]
NAMES = {"number": "Nr mat.", "reference": "Ozn. prod."}
# Popularne oznaczenia, które warto sprawdzić jako pierwsze.
COMMON = ["S235JR", "St 37-2", "1.0037", "C45", "1045", "1.0503", "16MnCr5", "1.7131", "42CrMo4", "1.7225",
          "4140", "1.2379", "1.4301", "304", "1.4404", "316L", "GG25", "0.6025", "AlMgSi1", "Ti6Al4V", "2.4668"]


def normal(text):
    return re.sub(r"[\s\-]", "", text).upper()


def main(data, pdf, out):
    rows = json.load(open(data, encoding="utf-8"))["rows"]
    out = pathlib.Path(out)
    out.mkdir(parents=True, exist_ok=True)
    chosen = [r for r in rows if r.get("uncertain")]
    chosen = random.Random(2026).sample([r for r in rows if not r.get("uncertain")], 20) + chosen
    parts = ["<!doctype html><meta charset=utf-8><title>Materiały – sprawdzenie</title><style>"
             "body{font:14px sans-serif;margin:16px}img{max-width:100%;border:1px solid #ccc}"
             "table{border-collapse:collapse;margin:8px 0}td,th{border:1px solid #bbb;padding:3px 7px;text-align:left}"
             "section{border-top:2px solid #ccc;padding:10px 0}</style><h1>Zamienniki materiałów: sprawdzenie</h1>"
             "<h2>A. Popularne materiały – czy grupa się zgadza?</h2><table><tr><th>Szukane</th><th>Grupa</th>"
             "<th>DIN</th><th>Nr mat.</th><th>AISI</th><th>Strona PDF</th></tr>"]
    for query in COMMON:
        hits = [r for r in rows if any(normal(str(r.get(f, ""))) == normal(query) for f in FIELDS)]
        if not hits:
            parts.append(f"<tr><td>{query}</td><td colspan=5><b>brak w tej liście katalogu</b></td></tr>")
        for r in hits:
            cells = [query, r["group"], r.get("DIN", ""), r.get("number", ""), r.get("AISI", ""), r["page"]]
            parts.append("<tr>" + "".join(f"<td>{html.escape(str(c))}</td>" for c in cells) + "</tr>")
    parts.append("</table><h2>B. Wiersze losowe i niepewne</h2><p>Porównaj wiersz w czerwonej ramce z tabelką pod nim.</p>")
    with tempfile.TemporaryDirectory() as tmp:
        for i, r in enumerate(chosen, 1):
            png = pathlib.Path(tmp) / f"s{r['page']}"
            if not png.with_suffix(".png").exists():
                subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-f", str(r["page"]), "-l", str(r["page"]),
                                "-singlefile", pdf, str(png)], check=True, stderr=subprocess.DEVNULL)
            page = Image.open(png.with_suffix(".png")).convert("RGB")
            box = lambda a, b: page.crop((int(r["x0"] * SCALE), int(a * SCALE), int(r["x1"] * SCALE), int(b * SCALE)))
            head, row = box(r["top"] - 26, r["top"] + 20), box(r["y"] - 4.6, r["y"] + 4.8)
            image = Image.new("RGB", (head.width, head.height + row.height + 6), "white")
            image.paste(head, (0, 0))
            image.paste(row, (0, head.height + 6))
            ImageDraw.Draw(image).rectangle([0, head.height + 3, image.width - 1, image.height - 1], outline="red", width=3)
            image.save(out / f"{i}.png")
            fields = [f for f in FIELDS if f in r]
            note = " – <b>niepewny układ</b>" if r.get("uncertain") else ""
            parts.append(f"<section><h3>{i}. grupa {r['group']}, strona {r['page']}{note}</h3><img src='{i}.png' alt=''>"
                         "<table><tr>" + "".join(f"<th>{NAMES.get(f, f)}</th>" for f in fields) + "</tr><tr>"
                         + "".join(f"<td>{html.escape(r[f])}</td>" for f in fields) + "</tr></table></section>")
    (out / "sprawdzenie.html").write_text("".join(parts), encoding="utf-8")
    print(out / "sprawdzenie.html")


if __name__ == "__main__":
    main(*sys.argv[1:4])

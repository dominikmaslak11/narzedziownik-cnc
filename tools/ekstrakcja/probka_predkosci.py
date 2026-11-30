#!/usr/bin/env python3
"""Strona do ręcznego sprawdzenia prędkości: obraz strony katalogu i wyciągnięte z niej wartości.

Użycie: python3 -I probka_predkosci.py PREDKOSCI.json ISCAR_CZESC_1.pdf KENNAMETAL.pdf KATALOG_WYJSCIOWY
"""
import collections
import html
import json
import pathlib
import subprocess
import sys


def main(data, iscar_pdf, kennametal_pdf, out):
    rows = json.load(open(data, encoding="utf-8"))["rows"]
    out = pathlib.Path(out)
    out.mkdir(parents=True, exist_ok=True)

    def image(pdf, page, name):
        subprocess.run(["pdftoppm", "-r", "130", "-png", "-f", str(page), "-l", str(page), "-singlefile",
                        pdf, str(out / name)], check=True, stderr=subprocess.DEVNULL)
        return f"<a href='{name}.png'><img src='{name}.png' alt='strona {page}'></a>"

    def table(head, body):
        cells = lambda tag, r: "".join(f"<{tag}>{html.escape(str(c))}</{tag}>" for c in r)
        return f"<table><tr>{cells('th', head)}</tr>" + "".join(f"<tr>{cells('td', r)}</tr>" for r in body) + "</table>"

    parts = ["<!doctype html><meta charset=utf-8><title>Prędkości skrawania – sprawdzenie</title><style>"
             "body{font:14px sans-serif;margin:16px}img{width:100%;max-width:1500px;border:1px solid #ccc}"
             "table{border-collapse:collapse;margin:8px 0}td,th{border:1px solid #bbb;padding:3px 8px;text-align:left}"
             "section{border-top:3px solid #888;padding:12px 0}</style><h1>Prędkości skrawania: sprawdzenie</h1>"
             "<p>Porównaj wybrane liczby z tabeli z obrazem strony (kliknij obraz, aby powiększyć). "
             "Wystarczy po kilka wartości z każdej sekcji, zwłaszcza dla materiałów, które toczysz.</p>"]

    # Iscar: układ jak w katalogu – wiersz to grupa materiału, kolumna to gatunek.
    iscar = [r for r in rows if r["maker"] == "Iscar"]
    parts.append("<section><h2>Iscar, strony 298–299 pliku PDF (vc min–max, m/min)</h2>"
                 + image(iscar_pdf, 298, "iscar298") + image(iscar_pdf, 299, "iscar299"))
    for iso in "PMKNSH":
        mine = [r for r in iscar if r["iso"] == iso]
        grades = list(dict.fromkeys(r["grade"] for r in mine))
        cell = {(int(r["group"]), r["grade"]): f"{r['min']}–{r['max']}" for r in mine}
        names = {int(r["group"]): r["material"] for r in mine}
        parts.append(f"<h3>ISO {iso}</h3>" + table(
            ["Nr", "Materiał"] + grades, [[n, names[n]] + [cell.get((n, g), "") for g in grades] for n in sorted(names)]))
    parts.append("</section>")

    by_page = collections.defaultdict(list)
    for r in rows:
        if r["maker"] == "Kennametal":
            by_page[r["page"]].append(r)
    for page, mine in sorted(by_page.items()):
        parts.append(f"<section><h2>Kennametal, strona {page} pliku PDF (prędkość startowa)</h2>"
                     f"<p>{html.escape(mine[0]['section'])}</p>" + image(kennametal_pdf, page, f"kenna{page}")
                     + table(["Grupa", "Materiał", "Gatunek", "m/min", "SFM"],
                             [[r["group"], r["material"], r["grade"], r["start"], r["sfm"]] for r in mine]) + "</section>")
    (out / "sprawdzenie.html").write_text("".join(parts), encoding="utf-8")
    print(out / "sprawdzenie.html")


if __name__ == "__main__":
    main(*sys.argv[1:5])

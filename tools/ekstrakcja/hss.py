#!/usr/bin/env python3
"""Parametry wierteł krętych HSS do 5×D z publicznej karty „Application recommendations” firmy Hartner.

Użycie: python3 -I hss.py hartner_448-449.pdf WYNIK.json
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import json
import re
import subprocess
import sys

VARIANTS = [  # (nazwa w aplikacji, numer katalogowy wyznaczający kolumnę, który z kolei nagłówek „m/min”)
    ("Zwykłe HSS (typ N, bez złotej powłoki)", "81010", 0),
    ("HSS z powłoką TiN (złote)", "84405", 2),
]
# Nazwy wierszy tabeli materiałów, w kolejności z katalogu: (grupa ISO, nazwa).
MATERIALS = [
    ("P", "Stal konstrukcyjna do 500 N/mm²"), ("P", "Stal konstrukcyjna do 1000 N/mm² (np. E295, E360)"),
    ("P", "Stal automatowa do 850 N/mm²"), ("P", "Stal automatowa do 1000 N/mm²"),
    ("P", "Stal do ulepszania niestopowa do 700 N/mm² (C22, C30)"), ("P", "Stal C45 do 850 N/mm²"),
    ("P", "Stal C60 do 1000 N/mm²"), ("P", "Stal stopowa do ulepszania do 1000 N/mm²"),
    ("P", "Stal stopowa do ulepszania do 1400 N/mm² (np. 42CrMo4)"), ("P", "Stal do nawęglania niestopowa do 850 N/mm²"),
    ("P", "Stal stopowa do nawęglania do 1000 N/mm²"), ("P", "Stal stopowa do nawęglania do 1400 N/mm² (np. 16MnCr5)"),
    ("P", "Stal do azotowania do 1000 N/mm²"), ("P", "Stal do azotowania do 1400 N/mm²"),
    ("P", "Stal narzędziowa do 850 N/mm²"), ("P", "Stal narzędziowa do 1400 N/mm²"), ("P", "Stal szybkotnąca"),
    ("P", "Stal sprężynowa"), ("H", "Stal hartowana do 48 HRC"), ("H", "Stal hartowana do 66 HRC"),
    ("M", "Nierdzewna automatowa (siarkowana)"), ("M", "Nierdzewna austenityczna (np. 1.4301)"),
    ("M", "Nierdzewna martenzytyczna"), ("K", "Żeliwo szare do 240 HB"), ("K", "Żeliwo szare do 350 HB"),
    ("K", "Żeliwo sferoidalne / ciągliwe do 240 HB"), ("K", "Żeliwo sferoidalne / ciągliwe do 350 HB"),
    ("K", "Żeliwo zabielone"), ("K", "Żeliwo GGV do 220 HB"), ("K", "Żeliwo GGV do 300 HB"),
    ("K", "Żeliwo ADI do 1000 N/mm²"), ("K", "Żeliwo ADI do 1400 N/mm²"), ("S", "Inconel, Monel, Nimonic, Hastelloy"),
    ("S", "Tytan do 850 N/mm²"), ("S", "Stopy tytanu do 1400 N/mm²"), ("N", "Aluminium do 400 N/mm²"),
    ("N", "Aluminium do przeróbki plastycznej do 650 N/mm²"), ("N", "Aluminium odlewnicze do 10% Si"),
    ("N", "Aluminium odlewnicze do 24% Si"), ("N", "Stopy magnezu"), ("N", "Miedź niskostopowa (np. CuSn6)"),
    ("N", "Mosiądz krótkowiórowy (np. CuZn39Pb3)"), ("N", "Mosiądz długowiórowy (np. CuZn37)"),
    ("N", "Brąz krótkowiórowy (np. CuSn7ZnPb)"), ("N", "Brąz / nowe srebro krótkowiórowe do 850 N/mm²"),
    ("N", "Brąz długowiórowy do 850 N/mm² (np. CuSn10, CuAl9Mn)"), ("N", "Brąz długowiórowy do 1000 N/mm² (CuAl11Ni, CuBe2)"),
    ("N", "Tworzywa utwardzalne (duroplasty)"), ("N", "Tworzywa termoplastyczne"), ("N", "Kevlar"),
    ("N", "Tworzywa z włóknem szklanym lub węglowym"),
]


def words(pdf):
    xml = subprocess.run(["pdftotext", "-bbox", pdf, "-"], capture_output=True, check=True).stdout.decode()
    return [((float(a) + float(c)) / 2, (float(b) + float(d)) / 2, t, float(a)) for a, b, c, d, t in
            re.findall(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">([^<]*)</word>', xml)]


def main(pdf, out):
    all_words = words(pdf)
    middle = max(x for x, y, t, _ in all_words) / 2
    left = [w for w in all_words if w[0] < middle]
    right = [w for w in all_words if w[0] > middle]

    # Tabela posuwów: wiersz zaczyna się średnicą z dwoma miejscami po przecinku, dalej 9 posuwów.
    feeds = []
    for x, y, t, _ in sorted(left, key=lambda w: w[1]):
        if re.fullmatch(r"\d{1,2}\.\d{2}", t):
            values = [w for w in sorted(left) if abs(w[1] - y) < 2.5 and w[0] > x + 5 and re.fullmatch(r"\d\.\d{3}", w[2])]
            if len(values) == 9:
                feeds.append({"d": float(t), "f": [float(w[2]) for w in values]})

    # Wiersze materiałów: każdy ma wytrzymałość albo twardość zaczynającą się od „≤” w swojej kolumnie.
    strength_x = next(x for x, y, t, _ in left if t == "Tensile")
    ys = sorted(y for x, y, t, _ in left if t.startswith("≤") and x > strength_x - 20 and y > 330)
    ys = [y for i, y in enumerate(ys) if i == 0 or y - ys[i - 1] > 3]
    if len(ys) != len(MATERIALS):
        raise SystemExit(f"wierszy materiałów {len(ys)}, oczekiwano {len(MATERIALS)}")
    speed_heads = sorted(x for x, y, t, _ in right if t == "m/min")

    variants = []
    for name, order, which in VARIANTS:
        feed_x = next(x for x, y, t, _ in right if t == order)
        speed_x = speed_heads[which]
        rows = []
        for (iso, material), y in zip(MATERIALS, ys):
            def at(column):
                found = [t for x, yy, t, _ in right if abs(x - column) < 9 and abs(yy - y) < 3.2 and t.isdigit()]
                return int(found[0]) if len(found) == 1 else None

            speed, column = at(speed_x), at(feed_x)
            if speed is not None and column is not None:
                rows.append({"iso": iso, "name": material, "vc": speed, "column": column})
        variants.append({"name": name, "order": order, "rows": rows})

    # Kontrole: posuwy nie maleją ze średnicą ani z numerem kolumny.
    problems = []
    for i, row in enumerate(feeds):
        if row["f"] != sorted(row["f"]):
            problems.append(("posuw nie rośnie z kolumną", row["d"], row["f"]))
        if i and any(a < b for a, b in zip(row["f"], feeds[i - 1]["f"])):
            problems.append(("posuw nie rośnie ze średnicą", row["d"]))
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "hss", "maker": "Hartner", "source": pdf.rsplit("/", 1)[-1], "page": 1, "feeds": feeds,
                   "variants": variants}, f, ensure_ascii=False, indent=1)
    print("średnice:", len(feeds), [r["d"] for r in feeds])
    for v in variants:
        print(v["name"], len(v["rows"]))
        for r in v["rows"]:
            print(f"   {r['vc']:3} kol.{r['column']}  {r['name']}")
    print("uwagi:", problems)


if __name__ == "__main__":
    main(*sys.argv[1:3])

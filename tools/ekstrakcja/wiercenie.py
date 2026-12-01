#!/usr/bin/env python3
"""Parametry wiercenia pełnym węglikiem (Iscar, tabele ogólne SCD-AP/ACP) z katalogu Hole Making.

Użycie: python3 -I wiercenie.py HOLE_MAKING_CATALOG.pdf WYNIK.json
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import json
import re
import subprocess
import sys

PAGES = (233, 234)  # potrzebny program mutool
# Rodziny, dla których obowiązują tabele ogólne. SCCD, SCD-AH, SCD-SXC i wiertła głębokie mają własne.
FAMILIES = r"^SCD-(?:AP[3456]N?|ACP[35]N?)(?![0-9A-Z])"
ISO = {**{n: "P" for n in range(1, 14)}, 14: "M", **{n: "K" for n in range(15, 21)}, **{n: "N" for n in range(21, 31)},
       **{n: "S" for n in range(31, 38)}, **{n: "H" for n in range(38, 42)}}
NAMES = {
    1: "Stal niestopowa <0,25% C, wyżarzona (125 HB)", 2: "Stal niestopowa ≥0,25% C, wyżarzona (190 HB)",
    3: "Stal niestopowa <0,55% C, ulepszona (250 HB)", 4: "Stal niestopowa ≥0,55% C, wyżarzona (220 HB)",
    5: "Stal niestopowa ≥0,55% C, ulepszona (300 HB)", 6: "Stal niskostopowa, wyżarzona (200 HB)",
    7: "Stal niskostopowa, ulepszona (275 HB)", 8: "Stal niskostopowa, ulepszona (300 HB)",
    9: "Stal niskostopowa, ulepszona (350 HB)", 10: "Stal wysokostopowa i narzędziowa, wyżarzona (200 HB)",
    11: "Stal wysokostopowa i narzędziowa, ulepszona (325 HB)", 12: "Nierdzewna ferrytyczna / martenzytyczna (200 HB)",
    13: "Nierdzewna martenzytyczna (240 HB)", 14: "Nierdzewna austenityczna / duplex (180 HB)",
    15: "Żeliwo szare ferrytyczne / perlityczne (180 HB)", 16: "Żeliwo szare perlityczne / martenzytyczne (260 HB)",
    17: "Żeliwo sferoidalne ferrytyczne (160 HB)", 18: "Żeliwo sferoidalne perlityczne (250 HB)",
    19: "Żeliwo ciągliwe ferrytyczne (130 HB)", 20: "Żeliwo ciągliwe perlityczne (230 HB)",
    21: "Aluminium do przeróbki plastycznej, nieutwardzalne", 22: "Aluminium do przeróbki plastycznej, utwardzalne",
    23: "Aluminium odlewnicze ≤12% Si, nieutwardzalne", 24: "Aluminium odlewnicze ≤12% Si, utwardzalne",
    25: "Aluminium odlewnicze >12% Si", 26: "Stopy miedzi automatowe (>1% Pb)", 27: "Mosiądz",
    28: "Miedź elektrolityczna", 29: "Tworzywa termoutwardzalne, włókniste", 30: "Twarda guma",
    31: "Superstop na bazie żelaza, wyżarzony (200 HB)", 32: "Superstop na bazie żelaza, utwardzony (280 HB)",
    33: "Superstop Ni/Co, wyżarzony (250 HB)", 34: "Superstop Ni/Co, utwardzony (350 HB)",
    35: "Superstop Ni/Co, odlewany (320 HB)", 36: "Tytan czysty", 37: "Stopy tytanu alfa+beta",
    38: "Stal hartowana 55 HRC", 39: "Stal hartowana 60 HRC", 40: "Żeliwo utwardzone (400 HB)",
    41: "Żeliwo hartowane 55 HRC",
}
RANGE = re.compile(r"^(\d+(?:\.\d+)?)-(\d+(?:\.\d+)?)$")


def words(pdf, page):
    xml = subprocess.run(["pdftotext", "-bbox", "-f", str(page), "-l", str(page), pdf, "-"],
                         capture_output=True, check=True).stdout.decode("utf-8", "replace")
    return [(float(a), (float(b) + float(c)) / 2, t.replace("Ø", "").replace("∅", "")) for a, b, c, t in
            re.findall(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="[\d.]+" yMax="([\d.]+)">([^<]*)</word>', xml)]


def lines_of(pdf, page):
    """Odcinki linii tabeli z warstwy wektorowej (kreski i cienkie wypełnione prostokąty)."""
    xml = subprocess.run(["mutool", "draw", "-F", "trace", pdf, str(page)], capture_output=True).stdout.decode("utf-8", "replace")
    horizontal, vertical = [], []
    for m in re.finditer(r"<(stroke|fill)_path([^>]*)>(.*?)</\1_path>", xml, re.S):
        t = list(map(float, re.search(r'transform="([^"]+)"', m[2])[1].split()))
        points = [(t[0] * float(a) + t[2] * float(b) + t[4], t[1] * float(a) + t[3] * float(b) + t[5])
                  for a, b in re.findall(r'<(?:moveto|lineto) x="([-\d.]+)" y="([-\d.]+)"', m[3])]
        if not points or (m[1] == "stroke" and len(points) != 2):
            continue
        xs, ys = zip(*points)
        width, height = max(xs) - min(xs), max(ys) - min(ys)
        if height < 1.2 and width > 10:
            horizontal.append(((min(ys) + max(ys)) / 2, min(xs), max(xs)))
        elif width < 1.2 and height > 10:
            vertical.append(((min(xs) + max(xs)) / 2, min(ys), max(ys)))
    return horizontal, vertical


def rows(all_words):
    result = []
    for x, y, t in sorted(all_words, key=lambda w: (w[1], w[0])):
        if result and abs(y - result[-1][0]) < 3:
            result[-1][1].append((x, t))
        else:
            result.append((y, [(x, t)]))
    return [(y, sorted(r)) for y, r in result]


def table(pdf, page):
    """Komórki bywają scalone, więc wartość wiersza to zawartość komórki ograniczonej liniami tabeli."""
    all_words = words(pdf, page)
    lines = rows(all_words)
    header = next((r for _, r in lines if sum(bool(RANGE.match(t.lstrip("Dd="))) for _, t in r) >= 4
                   and not any(t.isdigit() and int(t) in ISO for _, t in r[:-1])), None)
    header_y = next(y for y, r in lines if r is header)
    columns = [(x, tuple(map(float, RANGE.match(t.lstrip("Dd=")).groups()))) for x, t in header
               if RANGE.match(t.lstrip("Dd="))]
    horizontal, vertical = lines_of(pdf, page)
    edges = sorted({round(v[0], 1) for v in vertical})
    horizontal = [h for h in horizontal if h[0] > header_y]

    def column(x):
        return max(e for e in edges if e <= x + 1), min((e for e in edges if e > x + 8), default=x + 36)

    speed_head = next(x for x, y, t in all_words if t == "Speed")
    number_head = next(x for x, y, t in all_words if t.startswith("No.") and y < header_y + 3)
    number_column, speed_column = column(number_head), column(speed_head)
    feed_columns = [column(x) for x, _ in columns]
    numbers = [(y, int(t)) for x, y, t in all_words
               if t.isdigit() and int(t) in ISO and y > header_y + 3 and number_column[0] <= x < number_column[1]]

    def cell(col, y):
        middle = sum(col) / 2
        cuts = sorted(h[0] for h in horizontal if h[1] - 1 <= middle <= h[2] + 1)
        low = max([header_y] + [c for c in cuts if c <= y])
        high = min([c for c in cuts if c > y], default=y + 12)
        text = "".join(t for x, yy, t in sorted(all_words, key=lambda w: w[0])
                       if col[0] <= x < col[1] and low < yy < high)
        return RANGE.match(text)

    materials = []
    for y, number in sorted(numbers):
        speed = cell(speed_column, y)
        feeds = [(d, cell(c, y)) for c, (_, d) in zip(feed_columns, columns)]
        if speed is None or any(m is None for _, m in feeds):
            continue  # katalog nie podaje dla tego materiału pełnych danych
        materials.append({"no": number, "iso": ISO[number], "name": NAMES[number], "vc": [float(v) for v in speed.groups()],
                          "feeds": [{"from": d[0], "to": d[1], "min": float(m[1]), "max": float(m[2])} for d, m in feeds]})
    return [d for _, d in columns], materials


def check(tables):
    problems = []
    for t in tables:
        numbers = [m["no"] for m in t["materials"]]
        if numbers != sorted(set(numbers)):
            problems.append(("kolejność materiałów", t["page"], numbers))
        for m in t["materials"]:
            if not m["vc"][0] < m["vc"][1]:
                problems.append(("prędkość", t["page"], m["no"]))
            lows = [f["min"] for f in m["feeds"]]
            highs = [f["max"] for f in m["feeds"]]
            if any(f["min"] >= f["max"] for f in m["feeds"]) or lows != sorted(lows) or highs != sorted(highs):
                problems.append(("posuw nie rośnie ze średnicą", t["page"], m["no"], lows, highs))
    return problems


def main(pdf, out):
    tables = []
    for page in PAGES:
        diameters, materials = table(pdf, page)
        tables.append({"title": f"Wiertła węglikowe Iscar SCD, ⌀ {diameters[0][0]:g}–{diameters[-1][1]:g}", "page": page,
                       "families": FAMILIES, "materials": materials,
                       "notes": ["Na start bierz środek zakresu.", "Wiertło dłuższe niż 6×D: posuw mniejszy o 20%."]})
        print("strona", page, "średnice", diameters, "materiały", len(materials), [m["no"] for m in materials])
    for p in check(tables):
        print("  ", p)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "drilling", "maker": "Iscar", "source": pdf.rsplit("/", 1)[-1], "tables": tables}, f,
                  ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(*sys.argv[1:3])

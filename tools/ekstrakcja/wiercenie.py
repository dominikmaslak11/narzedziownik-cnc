#!/usr/bin/env python3
"""Parametry wiercenia Iscar z katalogu Hole Making: pełny węglik SCD-AP/ACP, głowice wymienne i DR-TWIST.

Użycie: python3 -I wiercenie.py HOLE_MAKING_CATALOG.pdf WEGLIK.json GLOWICE_I_PLYTKI.json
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


HEAD_NOTES = ["Na start bierz wartość zalecaną.", "Chłodzenie tylko z zewnątrz: prędkość mniejsza o 10%.",
              "Nierdzewna austenityczna: chłodzenie przez wiertło."]
START_NOTE = "Na start bierz wartość zalecaną."
COOLANT_NOTE = "Chłodzenie tylko z zewnątrz: prędkość mniejsza o 10%."
# (strona, pas strony od–do, nazwa, głowice objęte tabelą: wzorzec kodu -> grupy ISO, uwagi, zasięg kolumny numerów)
HEAD_TABLES = [
    (76, (0, 9999), "SUMO-CHAM", [(r"^ICP (?!.*MNC)", "P"), (r"^ICK ", "K"), (r"^ICM ", "MS")],
     HEAD_NOTES + ["Otwór głębszy niż 5×D: parametry mniejsze o 10%."], 42),
    # Przy QCP katalog odsyła do stron z tabelami SUMO-CHAM, a przypis pod tabelą IQ wymienia geometrię QCP.
    (77, (0, 9999), "SUMO-CHAM-IQ", [(r"^HCP ", "PK"), (r"^QCP ", "P")], [START_NOTE, COOLANT_NOTE], 42),
    (78, (0, 540), "ICG", [(r"^ICG ", "PMNSH")], [START_NOTE], 110),
    (78, (560, 9999), "ICN", [(r"^ICN ", "N")], HEAD_NOTES + ["Otwór głębszy niż 5×D: parametry mniejsze o 10%."], 42),
    (101, (0, 9999), "QUICK-3-CHAM F3P", [(r"^F3P ", "PK")], [START_NOTE], 42),
    (101, (0, 9999), "QUICK-3-CHAM F3B", [(r"^F3B ", "PK")], ["Głowica tylko do pogłębiania.", START_NOTE], 42),
    (104, (400, 9999), "IHP-BD", [(r"^IHP .*-BD", "P")], [START_NOTE], 42),
    (105, (0, 9999), "IFHP-BD", [(r"^IFHP ", "P")], [START_NOTE], 42),
]
SPADE_PAGE = 111
CHAM_PAGE = 141
CHAM_NOTES = ["Na start bierz środek zakresu.", "Chłodzenie tylko z zewnątrz: prędkość mniejsza o 10%.",
              "Otwór głębszy niż 5×D: parametry mniejsze o 10%.",
              "Tabela dotyczy gatunku IC908; dla IC1008 prędkość większa o 15%."]
TRIPLE = re.compile(r"^(\d+)-(\d+)-(\d+)$")
HEADER = re.compile(r"^D=([\d.]+)-([\d.]+)$")


def head_table(pdf, page, band, reach):
    """Tabele głowic: w komórce stoją trzy wartości – dolna granica, zalecana i górna."""
    top, bottom = band
    all_words = [w for w in words(pdf, page) if top < w[1] < bottom]
    raw = subprocess.run(["pdftotext", "-bbox", "-f", str(page), "-l", str(page), pdf, "-"],
                         capture_output=True, check=True).stdout.decode("utf-8", "replace")
    heads = sorted((float(a), float(d), float(c), t) for a, b, c, d, t in
                   re.findall(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">(D=[^<]*)</word>', raw)
                   if top < float(b) < bottom)
    columns = [((a + c) / 2, tuple(map(float, HEADER.match(t).groups()))) for a, _, c, t in heads]
    header_y = max(h[1] for h in heads)  # dolna krawędź nagłówków, pionowych i poziomych
    horizontal, vertical = lines_of(pdf, page)
    edges = sorted({round(v[0], 1) for v in vertical if v[2] > header_y + 20 and v[1] < header_y + 200})
    horizontal = [h for h in horizontal if h[0] > header_y]

    def column(x):
        return max(e for e in edges if e <= x), min((e for e in edges if e > x), default=x + 18)

    # Kolumnę prędkości wyznaczamy po samych wartościach; nie wszystkie tabele mają tu linie.
    speed_x = next(x for x, y, t in all_words if TRIPLE.match(t) and y > header_y)
    speed_column = (speed_x - 18, speed_x + 22)
    numbers = [(y, int(t)) for x, y, t in all_words
               if t.isdigit() and int(t) in ISO and y > header_y and speed_x - reach <= x < speed_x - 14]

    def inside(col, y):
        middle = sum(col) / 2
        cuts = sorted(h[0] for h in horizontal if h[1] - 1 <= middle <= h[2] + 1)
        low = max([header_y] + [c for c in cuts if c <= y])
        high = min([c for c in cuts if c > y], default=y + 12)
        return [t for x, yy, t in sorted(all_words, key=lambda w: (w[1], w[0])) if col[0] - 1 <= x < col[1] - 2 and low < yy < high]

    materials = []
    for y, number in sorted(numbers):
        speed = next((TRIPLE.match(t) for t in inside(speed_column, y) if TRIPLE.match(t)), None)
        feeds = []
        for centre, diameters in columns:
            values = [float(t) for t in inside(column(centre), y) if re.fullmatch(r"[01]\.\d+", t)]
            if len(values) == 3:
                feeds.append({"from": diameters[0], "to": diameters[1], "min": values[0], "start": values[1], "max": values[2]})
        if speed is None or not feeds:
            continue
        low, start, high = map(float, speed.groups())
        materials.append({"no": number, "iso": ISO[number], "name": NAMES[number], "vc": [low, high], "vcStart": start,
                          "feeds": feeds})
    return [d for _, d in columns], materials


def spade_tables(pdf):
    """HFP-IQ i IFP-IQ: wspólna prędkość, osobne kolumny posuwu; kreska w komórce oznacza brak danych."""
    page = SPADE_PAGE
    raw = subprocess.run(["pdftotext", "-bbox", "-f", str(page), "-l", str(page), pdf, "-"],
                         capture_output=True, check=True).stdout.decode("utf-8", "replace")
    # Tu liczy się środek słowa: wartość wspólna dla obu głowic stoi dokładnie między ich kolumnami.
    all_words = [((float(a) + float(c)) / 2, (float(b) + float(d)) / 2, t) for a, b, c, d, t in
                 re.findall(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">([^<]*)</word>', raw)]
    names = {t: (x, y) for x, y, t in all_words if t in ("HFP-IQ", "IFP-IQ") and y < 200}
    header_y = max(y for _, y in names.values()) + 5
    horizontal, _ = lines_of(pdf, page)
    middle = (names["HFP-IQ"][0] + names["IFP-IQ"][0]) / 2
    reach = (names["IFP-IQ"][0] - names["HFP-IQ"][0]) / 4
    speed_x = next(x for x, y, t in all_words if TRIPLE.match(t) and y > header_y)
    numbers = [(y, int(t)) for x, y, t in all_words
               if t.isdigit() and int(t) in ISO and y > header_y and speed_x - 60 <= x < speed_x - 20]

    def inside(centre, y, spread):
        cuts = sorted(h[0] for h in horizontal if h[1] - 1 <= centre <= h[2] + 1)
        low = max([header_y] + [c for c in cuts if c <= y])
        high = min([c for c in cuts if c > y], default=y + 12)
        return [t for x, yy, t in all_words if abs(x - centre) < spread and low < yy < high]

    result = {}
    for name, (x, _) in names.items():
        materials = []
        for y, number in sorted(numbers):
            speed = next((TRIPLE.match(t) for t in inside(speed_x, y, 20) if TRIPLE.match(t)), None)
            cells = inside(x, y, reach) or inside(middle, y, reach)
            found = [m for t in cells for m in [re.match(r"^(0\.\d+)-(0\.\d+)-(0\.\d+)$", t)] if m]
            if speed is None or not found:
                continue
            if len(found) != 1:
                raise SystemExit(f"{name}, materiał {number}: kilka posuwów w jednej komórce")
            low, start, high = map(float, speed.groups())
            f_low, f_start, f_high = map(float, found[0].groups())
            materials.append({"no": number, "iso": ISO[number], "name": NAMES[number], "vc": [low, high], "vcStart": start,
                              "feeds": [{"from": 33.0, "to": 40.0, "min": f_low, "start": f_start, "max": f_high}]})
        result[name] = materials
    return result


DR_PAGE = 163
DR_COLOURS = {(1, 0, 0): "GF", (.885, .12, .149): "GF", (0, .419, .716): "DT", (0, .558, .516): "AL",
              (.58, .587, .596): "HD", (.548, .566, .591): "HD", (0, 0, 0): ""}
DR_SIZES = [("04",), ("05",), ("06",), ("07",), ("09", "10"), ("11", "12"), ("14", "16")]


def coloured(pdf, page):
    """Początki napisów z kolorem; kolor liczby mówi, którego łamacza dotyczy posuw."""
    xml = subprocess.run(["mutool", "draw", "-F", "trace", pdf, str(page)], capture_output=True).stdout.decode("utf-8", "replace")
    found = []
    for m in re.finditer(r"<fill_text([^>]*)>(.*?)</fill_text>", xml, re.S):
        colour = tuple(map(float, re.search(r'color="([^"]+)"', m[1])[1].split()))
        t = list(map(float, re.search(r'transform="([^"]+)"', m[1])[1].split()))
        for span in re.findall(r"<span[^>]*>(.*?)</span>", m[2], re.S):
            for x, y in re.findall(r'<g [^>]*?x="([-\d.]+)" y="([-\d.]+)"', span):
                found.append((t[0] * float(x) + t[2] * float(y) + t[4], t[1] * float(x) + t[3] * float(y) + t[5], colour))
    return found


def dr_table(pdf):
    page = DR_PAGE
    all_words = words(pdf, page)
    glyphs = coloured(pdf, page)
    horizontal, vertical = lines_of(pdf, page)
    header_y = max(y for x, y, t in all_words if t.startswith("GF/")) + 5
    edges = sorted({round(v[0], 1) for v in vertical if v[2] > header_y + 300})
    sizes_x = sorted(x for x, y, t in all_words if re.fullmatch(r"DR-[\d/]+", t))
    speed_heads = sorted(x for x, y, t in all_words if t == "m/min" and y < header_y)

    def column(x):
        return max(e for e in edges if e <= x), min((e for e in edges if e > x), default=x + 40)

    numbers = [(y, int(t)) for x, y, t in all_words
               if t.isdigit() and int(t) in ISO and y > header_y and x < column(speed_heads[0])[0]]

    def inside(col, y):
        middle = sum(col) / 2
        cuts = sorted(h[0] for h in horizontal if h[1] - 1 <= middle <= h[2] + 1)
        low = max([header_y] + [c for c in cuts if c <= y])
        high = min([c for c in cuts if c > y], default=y + 14)
        return [(x, yy, t) for x, yy, t in sorted(all_words, key=lambda w: w[1]) if col[0] <= x < col[1] and low < yy < high]

    def label(x, y):
        # Szukamy glifu zaczynającego się w tym samym miejscu, na linii bazowej tuż pod środkiem słowa.
        starting = [g for g in glyphs if abs(g[0] - x) < 1.5 and abs(g[1] - y - 2.5) < 4]
        if not starting:
            raise SystemExit(f"nie znalazłem koloru napisu przy {x:.0f}, {y:.0f}")
        return DR_COLOURS[min(starting, key=lambda g: abs(g[1] - y - 2.5))[2]]

    materials = []
    for y, number in sorted(numbers):
        speeds = [next((RANGE.match(t) for _, _, t in inside(column(x), y) if RANGE.match(t)), None) for x in speed_heads]
        feeds = []
        for centre, sizes in zip(sizes_x, DR_SIZES):
            for x, yy, t in inside(column(centre), y):
                m = RANGE.match(t)
                if m:
                    feeds.append({"sizes": list(sizes), "label": label(x, yy), "min": float(m[1]), "max": float(m[2])})
        if speeds[0] is None or not feeds:
            continue
        extra = [{"label": name, "vc": [float(v) for v in m.groups()]}
                 for name, m in zip(["płytka zewnętrzna IC8080/9080", "płytka zewnętrzna IC5500"], speeds[1:]) if m]
        materials.append({"no": number, "iso": ISO[number], "name": NAMES[number], "vc": [float(v) for v in speeds[0].groups()],
                          "vcExtra": extra, "feeds": feeds})
    return materials


def check(tables):
    problems = []
    for t in tables:
        numbers = [m["no"] for m in t["materials"]]
        if numbers != sorted(set(numbers)):
            problems.append(("kolejność materiałów", t["page"], numbers))
        for m in t["materials"]:
            if not m["vc"][0] < m["vc"][1]:
                problems.append(("prędkość", t["page"], m["no"]))
            if t.get("kind") == "inserts":
                for name in {f["label"] for f in m["feeds"]}:
                    mine = [f for f in m["feeds"] if f["label"] == name]
                    if any(f["min"] >= f["max"] for f in mine) or [f["max"] for f in mine] != sorted(f["max"] for f in mine):
                        problems.append(("posuw DR", m["no"], name, [(f["min"], f["max"]) for f in mine]))
                continue
            lows = [f["min"] for f in m["feeds"]]
            highs = [f["max"] for f in m["feeds"]]
            starts = [f.get("start", f["min"]) for f in m["feeds"]]
            if any(not f["min"] <= f.get("start", f["min"]) <= f["max"] for f in m["feeds"]) or "vcStart" in m and not (
                    m["vc"][0] <= m["vcStart"] <= m["vc"][1]):
                problems.append(("wartość zalecana poza zakresem", t["page"], m["no"], starts))
            if any(f["min"] >= f["max"] for f in m["feeds"]) or lows != sorted(lows) or highs != sorted(highs):
                problems.append(("posuw nie rośnie ze średnicą", t["page"], m["no"], lows, highs))
    return problems


def main(pdf, out, out_tools):
    tables = []
    for page in PAGES:
        diameters, materials = table(pdf, page)
        tables.append({"title": f"Wiertła węglikowe Iscar SCD, ⌀ {diameters[0][0]:g}–{diameters[-1][1]:g}", "page": page,
                       "families": FAMILIES, "materials": materials,
                       "notes": ["Na start bierz środek zakresu.", "Wiertło dłuższe niż 6×D: posuw mniejszy o 20%."]})
        print("strona", page, "średnice", diameters, "materiały", len(materials), [m["no"] for m in materials])
    def head(title, page, pattern, materials, notes):
        tables.append({"title": f"Głowice Iscar {title}", "page": page, "kind": "head", "families": "(?!)", "codes": pattern,
                       "materials": materials, "notes": notes})
        print("strona", page, title, pattern, "materiały", len(materials), [m["no"] for m in materials])

    for page, band, title, heads, notes, reach in HEAD_TABLES:
        diameters, materials = head_table(pdf, page, band, reach)
        for pattern, groups in heads:
            head(title, page, pattern, [m for m in materials if m["iso"] in groups], notes)
    spade = spade_tables(pdf)
    for name, code in (("HFP-IQ", "HFP"), ("IFP-IQ", "IFP")):
        head(name, SPADE_PAGE, f"^{code} ", spade[name], [START_NOTE])
    diameters, materials = table(pdf, CHAM_PAGE)
    for suffix, groups in (("SG", "PMKNSH"), ("SK", "K")):
        head(f"CHAM-DRILL IDI-{suffix}", CHAM_PAGE, f"^IDI .*-{suffix}", [m for m in materials if m["iso"] in groups], CHAM_NOTES)
    materials = dr_table(pdf)
    print("strona", DR_PAGE, "DR-TWIST materiały", len(materials), [m["no"] for m in materials])
    tables.append({"title": "Wiertła na płytki Iscar DR-TWIST", "page": DR_PAGE, "kind": "inserts", "families": "(?!)",
                   "codes": r"^DR\d", "materials": materials,
                   "vcLabel": "płytki IC808/908/08 (środkowa i zewnętrzna)",
                   "notes": ["Tabela dotyczy wierteł 2×D i 3×D. Przy 4×D i 5×D zmniejsz parametry o 15–25%.",
                             "Płytka środkowa musi być z powłoką PVD (IC808/908).",
                             "Chłodzenie tylko z zewnątrz: prędkość mniejsza o 10%.",
                             "Nierdzewna austenityczna: chłodzenie przez wiertło."]})
    for p in check(tables):
        print("  ", p)
    # Osobne pliki: starsze wersje aplikacji nie znają tabel dla głowic i płytek i muszą je pominąć w całości.
    for path, kind, mine in ((out, "drilling", [t for t in tables if "kind" not in t]),
                             (out_tools, "drilling-tools", [t for t in tables if "kind" in t])):
        with open(path, "w", encoding="utf-8") as f:
            json.dump({"kind": kind, "maker": "Iscar", "source": pdf.rsplit("/", 1)[-1], "tables": mine}, f,
                      ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(*sys.argv[1:4])

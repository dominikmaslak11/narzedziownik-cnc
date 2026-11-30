#!/usr/bin/env python3
"""Wyciąga tabele płytek i oprawek z katalogu tokarskiego Sandvik (PDF z warstwą tekstu).

Użycie: python3 -I sandvik_toczenie.py KATALOG.pdf WYNIK.json
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import collections
import html
import json
import re
import subprocess
import sys

WORD = re.compile(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">([^<]*)</word>')
Word = collections.namedtuple("Word", "x0 y0 x1 y1 text")
FIRST, GOOD = "●", "○"
GROUPS = "PMKNSHO"
ISO_INSERT = re.compile(r"^([CDERSTVW])([A-Z])([A-Z])([A-Z]) (\d\d) (T\d|\d\d) (\d\d|M0)(?![\d])")
RADII = {"005": .05, "01": .1, "02": .2, "04": .4, "08": .8, "12": 1.2, "16": 1.6, "20": 2.0, "24": 2.4, "32": 3.2}


def pages(pdf):
    xml = subprocess.run(["pdftotext", "-bbox", pdf, "-"], capture_output=True, check=True).stdout.decode("utf-8", "replace")
    for chunk in xml.split("<page ")[1:]:
        yield [Word(*map(float, m.groups()[:4]), html.unescape(m[5]).replace("​", "")) for m in WORD.finditer(chunk)]


def lines(words, tolerance=2.5):
    """Grupuje słowa w wiersze według środka w pionie."""
    result = []
    for w in sorted(words, key=lambda w: ((w.y0 + w.y1) / 2, w.x0)):
        centre = (w.y0 + w.y1) / 2
        if result and abs(centre - result[-1][0]) <= tolerance:
            result[-1][1].append(w)
        else:
            result.append((centre, [w]))
    return [sorted(ws, key=lambda w: w.x0) for _, ws in result]


def split_groups(columns, labels):
    """Przypisuje kolumny gatunków do grup ISO: ciągłe odcinki o środkach najbliższych etykietom."""
    labels = sorted(labels, key=lambda w: w.x0)
    if not labels or len(columns) < len(labels):
        return [None] * len(columns)
    xs = [x for x, _ in columns]
    centres = [(w.x0 + w.x1) / 2 for w in labels]
    best = {(0, 0): (0.0, [])}
    for g, centre in enumerate(centres):
        for start in range(len(xs)):
            if (g, start) not in best:
                continue
            cost, cuts = best[(g, start)]
            for end in range(start + 1, len(xs) + 1):
                middle = (xs[start] + xs[end - 1]) / 2
                new = (cost + (middle - centre) ** 2, cuts + [end - start])
                if (g + 1, end) not in best or new[0] < best[(g + 1, end)][0]:
                    best[(g + 1, end)] = new
    final = best.get((len(centres), len(xs)))
    if not final:
        return [None] * len(columns)
    return [labels[g].text for g, size in enumerate(final[1]) for _ in range(size)]


def title(words):
    big = [w for w in words if w.y1 - w.y0 > 18 and w.y0 < 120]
    return " ".join(w.text for w in sorted(big, key=lambda w: (round(w.y0), w.x0))).strip()


def tables(words):
    """Każda tabela zaczyna się nagłówkiem „Ordering code”."""
    heads = []
    for w in words:
        if w.text == "Ordering" and any(c.text == "code" and abs(c.y0 - w.y0) < 2 and 0 < c.x0 - w.x1 < 6 for c in words):
            heads.append(w)
    heads.sort(key=lambda w: w.y0)
    for i, head in enumerate(heads):
        bottom = heads[i + 1].y0 - 12 if i + 1 < len(heads) else 780
        units = [w for w in words if w.text in ("Metric", "Imperial") and w.y0 < head.y0]
        unit = max(units, key=lambda w: w.y0).text if units else "?"
        yield head, bottom, unit


def column_of(word, columns):
    name = None
    for x, n in columns:
        if word.x0 >= x - 4:
            name = n
    return name


def parse_page(words, number, holders, inserts):
    for head, bottom, unit in tables(words):
        if unit != "Metric":
            continue
        header = sorted((w for w in words if abs(w.y0 - head.y0) < 2.5 and w.x0 > head.x1 + 8), key=lambda w: w.x0)
        names = [w.text for w in header]
        if "SSC" not in names:
            continue
        columns = [(w.x0, w.text) for w in header]
        ssc_x = columns[names.index("SSC")][0]
        # Pionowe napisy z boku tabeli (np. nazwa łamacza) nie należą do wierszy.
        body = [w for w in words if head.y0 + 6 < w.y0 < bottom and w.x0 >= head.x0 - 3
                and not (len(w.text) > 1 and w.y1 - w.y0 > 1.4 * (w.x1 - w.x0))]
        if "MIID" in names:
            for row in lines(body):
                code = " ".join(w.text for w in row if w.x0 < ssc_x - 4)
                values = collections.defaultdict(list)
                for w in row:
                    if w.x0 >= ssc_x - 4:
                        values[column_of(w, columns)].append(w.text)
                record = {k: " ".join(v) for k, v in values.items()}
                # Wiersz tabeli ma kod, rozmiar gniazda i płytkę wzorcową.
                # Rozmiar gniazda bywa liczbą albo symbolem (np. CP-A11).
                if code and record.get("SSC") and record.get("MIID") and number_of(record.get("LF")) is not None:
                    holders.append({"code": code, **record, "family": title(words), "page": number,
                                    "y": round(row[0].y0, 1)})
        else:
            rotated = [w for w in words if head.y0 - 45 < w.y0 < head.y0 + 14 and head.x1 < w.x0 < ssc_x - 3
                       and (w.y1 - w.y0) > 1.4 * (w.x1 - w.x0) and re.match(r"^[A-Z0-9]{3,8}$", w.text)]
            grades = sorted(((w.x0 + w.x1) / 2, w.text) for w in rotated)
            labels = [w for w in words if w.text in GROUPS and len(w.text) == 1 and head.y0 - 60 < w.y0 < head.y0
                      and head.x1 < w.x0 < ssc_x]
            groups = split_groups(grades, labels)
            first_x = grades[0][0] - 5 if grades else ssc_x - 4
            for row in lines(body):
                code = " ".join(w.text for w in row if w.x0 < first_x and w.text not in (FIRST, GOOD))
                if not re.match(r"^[A-Z]{2}", code):
                    continue
                values = collections.defaultdict(list)
                marks = []
                for w in row:
                    if w.x0 >= ssc_x - 4:
                        values[column_of(w, columns)].append(w.text)
                    elif w.x0 >= first_x and set(w.text) <= {FIRST, GOOD} and w.text:
                        # Kilka sąsiednich znaczników bywa sklejonych w jedno słowo.
                        step = (w.x1 - w.x0) / len(w.text)
                        for i, mark in enumerate(w.text):
                            x = w.x0 + step * (i + .5)
                            distance, index = min((abs(x - gx), j) for j, (gx, _) in enumerate(grades))
                            if distance < 6:
                                marks.append({"iso": groups[index], "grade": grades[index][1],
                                              "first": mark == FIRST})
                record = {k: " ".join(v) for k, v in values.items()}
                if re.match(r"^\d", record.get("SSC", "")) and (marks or "RE" in record or "IC" in record):
                    inserts.append({"code": code, **record, "grades": marks, "family": title(words), "page": number,
                                    "y": round(row[0].y0, 1)})


def number_of(text):
    try:
        return float(text)
    except (TypeError, ValueError):
        return None


def check(holders, inserts):
    """Porównuje dane z kolumn z tym, co wynika z samej cechy ISO."""
    problems = []
    checked = collections.Counter()
    for r in inserts:
        m = ISO_INSERT.match(r["code"])
        if not m:
            continue
        shape, size, radius = m[1], m[5], m[7]
        re_column = number_of(r.get("RE"))
        if radius in RADII and re_column is not None:
            checked["promień"] += 1
            if abs(RADII[radius] - re_column) > .05:
                problems.append(("promień", r["code"], r.get("RE"), r["page"]))
        if shape != "R":
            checked["rozmiar"] += 1
            if r["SSC"].split()[0].zfill(2) != size:
                problems.append(("rozmiar", r["code"], r["SSC"], r["page"]))
    for r in holders:
        m = re.search(r"[CDMPS]([CDRSTVW])[A-Z]([A-Z])[RLN]", r["code"])
        insert = re.match(r"^([A-Z])([A-Z])", r["MIID"])
        if m and insert:
            checked["oprawka-płytka"] += 1
            if (m[1], m[2]) != (insert[1], insert[2]):
                problems.append(("oprawka-płytka", r["code"], r["MIID"], r["page"]))
    return checked, problems


def main(pdf, out):
    holders, inserts = [], []
    for number, words in enumerate(pages(pdf), 1):
        parse_page(words, number, holders, inserts)
    checked, problems = check(holders, inserts)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"maker": "Sandvik", "source": pdf.rsplit("/", 1)[-1], "holders": holders, "inserts": inserts}, f, ensure_ascii=False, indent=1)
    print("oprawki:", len(holders), " płytki:", len(inserts),
          " z gatunkami:", sum(bool(r["grades"]) for r in inserts),
          " bez grupy ISO:", sum(g["iso"] is None for r in inserts for g in r["grades"]))
    print("sprawdzone:", dict(checked))
    print("niezgodności:", dict(collections.Counter(p[0] for p in problems)))
    for p in problems[:25]:
        print("  ", p)


if __name__ == "__main__":
    main(*sys.argv[1:3])

#!/usr/bin/env python3
"""Prędkości skrawania z katalogów tokarskich Iscar i Kennametal.

Użycie: python3 -I parametry.py ISCAR_CZESC_1.pdf KENNAMETAL.pdf WYNIK.json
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


def mid_x(w):
    return (w.x0 + w.x1) / 2


def mid_y(w):
    return (w.y0 + w.y1) / 2


def pages(pdf, first=None, last=None):
    command = ["pdftotext", "-bbox"]
    if first:
        command += ["-f", str(first), "-l", str(last)]
    xml = subprocess.run(command + [pdf, "-"], capture_output=True, check=True).stdout.decode("utf-8", "replace")
    for number, chunk in enumerate(xml.split("<page ")[1:], first or 1):
        yield number, [Word(*map(float, m.groups()[:4]), html.unescape(m[5])) for m in WORD.finditer(chunk)]


def lines(words, tolerance=3.5):
    result = []
    for w in sorted(words, key=mid_y):
        if result and abs(mid_y(w) - result[-1][0]) <= tolerance:
            result[-1][1].append(w)
        else:
            result.append((mid_y(w), [w]))
    return [(y, sorted(ws, key=lambda w: w.x0)) for y, ws in result]


# ---------------------------------------------------------------- Iscar

# Grupy materiałów 1-41 (podział zgodny z VDI 3323); opisy własne, po polsku.
ISCAR_GROUPS = {
    1: "Stal niestopowa <0,25% C, wyżarzona", 2: "Stal niestopowa ≥0,25% C, wyżarzona",
    3: "Stal niestopowa <0,55% C, ulepszona", 4: "Stal niestopowa ≥0,55% C, wyżarzona",
    5: "Stal niestopowa ≥0,55% C, ulepszona", 6: "Stal niskostopowa, wyżarzona",
    7: "Stal niskostopowa, ulepszona ~930 MPa", 8: "Stal niskostopowa, ulepszona ~1000 MPa",
    9: "Stal niskostopowa, ulepszona ~1200 MPa", 10: "Stal wysokostopowa i narzędziowa, wyżarzona",
    11: "Stal wysokostopowa i narzędziowa, ulepszona", 12: "Stal nierdzewna ferrytyczna / martenzytyczna",
    13: "Stal nierdzewna martenzytyczna", 14: "Stal nierdzewna austenityczna, duplex",
    15: "Żeliwo szare ferrytyczne / perlityczne", 16: "Żeliwo szare perlityczne / martenzytyczne",
    17: "Żeliwo sferoidalne ferrytyczne", 18: "Żeliwo sferoidalne perlityczne",
    19: "Żeliwo ciągliwe ferrytyczne", 20: "Żeliwo ciągliwe perlityczne",
    21: "Aluminium do przeróbki plastycznej, nieutwardzalne", 22: "Aluminium do przeróbki plastycznej, utwardzalne",
    23: "Aluminium odlewnicze ≤12% Si, nieutwardzalne", 24: "Aluminium odlewnicze ≤12% Si, utwardzalne",
    25: "Aluminium odlewnicze >12% Si", 26: "Stopy miedzi automatowe (>1% Pb)", 27: "Mosiądz",
    28: "Miedź elektrolityczna", 29: "Tworzywa twarde i wzmacniane włóknem", 30: "Twarda guma",
    31: "Superstopy na bazie Fe, wyżarzone", 32: "Superstopy na bazie Fe, utwardzone",
    33: "Superstopy Ni/Co, wyżarzone", 34: "Superstopy Ni/Co, utwardzone", 35: "Superstopy Ni/Co, odlewane",
    36: "Tytan czysty", 37: "Stopy tytanu alfa+beta, utwardzone", 38: "Stal hartowana ~55 HRC",
    39: "Stal hartowana ~60 HRC", 40: "Żeliwo utwardzone (kokilowe)", 41: "Żeliwo hartowane ~55 HRC",
}
ISCAR_BLOCKS = [("P", 1, 13), ("M", 14, 14), ("K", 15, 20), ("N", 21, 30), ("S", 31, 37), ("H", 38, 41)]


def iscar(pdf, problems):
    found = dict(pages(pdf, 298, 299))
    left, right = found[298], found[299]
    # Numery grup stoją w ostatniej kolumnie lewej strony; wyznaczają wysokość wierszy.
    header = max((w for w in left if w.text == "Group"), key=mid_x)
    row_y = {}
    for w in left:
        if w.text.isdigit() and 1 <= int(w.text) <= 41 and abs(mid_x(w) - mid_x(header)) < 30:
            row_y[int(w.text)] = mid_y(w)
    if sorted(row_y) != list(range(1, 42)):
        raise SystemExit(f"Iscar: nie znaleziono wszystkich grup materiałów ({len(row_y)})")

    grade_words = sorted((w for w in right if re.match(r"^IC\d", w.text)), key=mid_y)
    rows = []
    for iso, first, last in ISCAR_BLOCKS:
        top = row_y[first]
        # Nagłówek bloku: nazwy gatunków tuż nad pierwszym wierszem (czasem w dwóch liniach).
        head = [w for w in right if top - 36 < mid_y(w) < top - 5
                and any(abs(mid_y(g) - mid_y(w)) < 13 and top - 36 < mid_y(g) < top - 5 for g in grade_words)
                and re.match(r"^(IC)?[\dN/]+(/\s*)?(\d+)?$|^IC[\w/]*$", w.text)]
        columns = []
        for w in sorted(head, key=lambda w: (mid_x(w), w.y0)):
            if columns and abs(columns[-1][0] - mid_x(w)) < 14:
                columns[-1][1].append(w)
            else:
                columns.append((mid_x(w), [w]))
        columns = [(x, "".join(w.text for w in sorted(ws, key=lambda w: (w.y0, w.x0)))) for x, ws in columns]
        # „IC5010/ 4028” to jedna kolumna z dwiema nazwami.
        joined = []
        for x, name in columns:
            if joined and joined[-1][1].endswith("/") and x - joined[-1][0] < 45:
                joined[-1] = ((joined[-1][0] + x) / 2, joined[-1][1] + name)
            else:
                joined.append((x, name))
        columns = joined
        if not columns:
            problems.append(f"Iscar {iso}: brak nagłówka")
            continue
        for number in range(first, last + 1):
            cells = collections.defaultdict(list)
            for w in right:
                if abs(mid_y(w) - row_y[number]) < 6 and re.match(r"^[\d-]+$", w.text):
                    distance, index = min((abs(mid_x(w) - x), i) for i, (x, _) in enumerate(columns))
                    if distance < 24:
                        cells[index].append(w)
            for index, ws in sorted(cells.items()):
                text = "".join(w.text for w in sorted(ws, key=lambda w: w.x0))
                m = re.match(r"^(\d+)-(\d+)$", text)
                grade = columns[index][1]
                if not m:
                    problems.append(f"Iscar grupa {number}, {grade}: nieczytelne „{text}”")
                    continue
                low, high = int(m[1]), int(m[2])
                if low >= high:
                    # Błąd w samym katalogu: nie zgadujemy poprawnej wartości.
                    problems.append(f"Iscar grupa {number}, {grade}: w katalogu „{text}” – pominięto")
                    continue
                rows.append({"maker": "Iscar", "iso": iso, "group": str(number), "material": ISCAR_GROUPS[number],
                             "grade": grade, "min": low, "max": high, "page": 299})
    return rows


# ---------------------------------------------------------------- Kennametal

def kennametal(pdf, problems):
    rows = []
    seen = set()
    group_re = re.compile(r"^[PMKNSH]\d(/[PMKNSH]?\d)*$")
    for number, words in pages(pdf):
        # Każda tabela ma nagłówek „speed — m/min (SFM)”.
        heads = sorted((w for w in words if w.text == "speed" and any(
            v.text.startswith("m/min") and abs(mid_y(v) - mid_y(w)) < 3 and 0 < v.x0 - w.x1 < 25 for v in words)),
            key=mid_y)
        for head in heads:
            below = [mid_y(h) for h in heads if mid_y(h) > mid_y(head) + 5 and abs(h.x0 - head.x0) < 60]
            bottom = min(below, default=mid_y(head) + 170) - 8
            grade_head = [w for w in words if w.text == "grade" and 0 < mid_y(w) - mid_y(head) < 40
                          and -330 < w.x0 - head.x0 < 0]
            value_head = [w for w in words if w.text == "m/min" and 0 < mid_y(w) - mid_y(head) < 40 and w.x0 > head.x0]
            if not grade_head or not value_head:
                continue
            grade_x, value_x = mid_x(grade_head[0]), mid_x(max(value_head, key=mid_x))
            start_y = mid_y(grade_head[0]) + 5
            sfm_x = value_x + 36
            sfm = [w for w in words if w.text == "SFM" and abs(mid_y(w) - mid_y(grade_head[0])) < 4 and w.x0 > value_x]
            if sfm:
                sfm_x = mid_x(sfm[0])
            # Tytuł tabeli bywa w dwóch liniach.
            above = [w for w in words if -13 < mid_y(w) - mid_y(head) < 3 and grade_x - 130 < w.x0 < head.x0 - 5
                     and w.y1 - w.y0 < 11]
            title = " ".join(w.text for _, line in lines(above, 2.5) for w in line)
            # Czcionka katalogu koduje „≤” znakami sterującymi.
            title = re.sub(r"[\x00-\x1f]", "≤", title)
            side = head.x0 > 600
            top = [w for w in words if mid_y(w) < 45 and (w.x0 > 600) == side]
            section = " ".join(w.text for _, line in lines(top, 2.5) for w in line if w.text != "™")
            if "Insert Selection System" in section:
                continue  # przykład z instrukcji, powtórzony dalej we właściwej tabeli
            table = []
            inside = [w for w in words if start_y < mid_y(w) < bottom]
            # Wiersz wyznacza liczba w kolumnie m/min; nazwa gatunku i SFM leżą na zbliżonej wysokości
            # (w tabelach z jednym wierszem bywają przesunięte o kilka punktów).
            values = sorted((w for w in inside if abs(mid_x(w) - value_x) < 16 and w.text.isdigit()), key=mid_y)
            for value in values:
                y = mid_y(value)
                if table and y - table[-1][0] > 30:
                    break
                near = [w for w in inside if abs(mid_y(w) - y) < 7]
                grade = "".join(w.text for w in sorted(near, key=lambda w: w.x0)
                                if abs(mid_x(w) - grade_x) < 62 and not group_re.match(w.text)
                                and re.match(r"^[A-Z]{1,4}\d", w.text))
                imperial = [w.text for w in near if abs(mid_x(w) - sfm_x) < 16 and w.text.isdigit()]
                if grade:
                    table.append((y, grade, int(value.text), int(imperial[0]) if imperial else None))
            if not table:
                continue
            labels = [w for w in words if group_re.match(w.text) and table[0][0] - 8 < mid_y(w) < table[-1][0] + 8
                      and -140 < mid_x(w) - grade_x < -45]
            if len(labels) != 1:
                problems.append(f"Kennametal str. {number} „{title}”: grupa materiału niejednoznaczna "
                                f"({[w.text for w in labels]}) – pominięto tabelę")
                continue
            group = labels[0].text
            for _, grade, metric, imp in table:
                # Kolumny m/min i SFM muszą opisywać tę samą prędkość.
                if imp is None or abs(metric * 3.281 - imp) > max(20, imp * .08):
                    problems.append(f"Kennametal str. {number} {group} {grade}: {metric} m/min a {imp} SFM – pominięto")
                    continue
                # Rozkładówka powtarza się na sąsiednich stronach pliku: zostawiamy pierwsze wystąpienie.
                key = (group, title, grade, metric, section)
                if key not in seen:
                    seen.add(key)
                    rows.append({"maker": "Kennametal", "iso": group[0], "group": group, "material": title,
                                 "section": section, "grade": grade, "start": metric, "sfm": imp, "page": number})
    problems[:] = list(dict.fromkeys(re.sub(r"str\. \d+", lambda m: m[0], p) for p in problems))
    return rows


def main(iscar_pdf, kennametal_pdf, out):
    problems = []
    rows = iscar(iscar_pdf, problems) + kennametal(kennametal_pdf, problems)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "speeds", "sources": {"Iscar": iscar_pdf.rsplit("/", 1)[-1],
                   "Kennametal": kennametal_pdf.rsplit("/", 1)[-1]}, "rows": rows}, f, ensure_ascii=False, indent=1)
    for maker in ("Iscar", "Kennametal"):
        mine = [r for r in rows if r["maker"] == maker]
        print(maker, "rekordów:", len(mine), "ISO:", dict(collections.Counter(r["iso"] for r in mine)),
              "strony:", sorted({r["page"] for r in mine}))
    print("uwagi:", len(problems))
    for p in problems[:40]:
        print("  ", p)


if __name__ == "__main__":
    main(*sys.argv[1:4])

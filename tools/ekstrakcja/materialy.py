#!/usr/bin/env python3
"""Lista zamienników materiałów (oznaczenia z różnych norm -> grupa ISO) z katalogu Kennametal.

Użycie: python3 -I materialy.py KENNAMETAL.pdf WYNIK.json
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
# Rozkładówka powtarza się na sąsiednich stronach pliku, więc bierzemy co drugą.
PAGES = range(958, 983, 2)
COLUMNS = ["AISI", "DIN", "BTS", "JIS", "UNS", "EN", "AFNOR", "UNI", "SIS", "SAE", "ASTM", "number", "reference"]
HEADINGS = {"AISI**": "AISI", "AISI": "AISI", "DIN": "DIN", "BTS": "BTS", "BS": "BTS", "JIS": "JIS", "UNS": "UNS",
            "EN": "EN", "AFNOR": "AFNOR", "UNI": "UNI", "SIS": "SIS", "SAE": "SAE", "ASTM": "ASTM",
            "Number": "number", "Reference": "reference"}
GROUP = re.compile(r"^[PMKNSH]\d$")
CELL_GAP = 2.8


def mid_x(w):
    return (w.x0 + w.x1) / 2


def mid_y(w):
    return (w.y0 + w.y1) / 2


def words_of(pdf, page):
    xml = subprocess.run(["pdftotext", "-bbox", "-f", str(page), "-l", str(page), pdf, "-"],
                         capture_output=True, check=True).stdout.decode("utf-8", "replace")
    return [Word(*map(float, m.groups()[:4]), html.unescape(m[5])) for m in WORD.finditer(xml)]


def lines(words, tolerance=2.2):
    result = []
    for w in sorted(words, key=mid_y):
        if result and abs(mid_y(w) - result[-1][0]) <= tolerance:
            result[-1][1].append(w)
        else:
            result.append((mid_y(w), [w]))
    return [(y, sorted(ws, key=lambda w: w.x0)) for y, ws in result]


def chunks(line):
    """Łączy słowa jednej komórki: odstęp między komórkami jest wyraźnie większy niż spacja."""
    out = []
    for w in line:
        if out and w.x0 - out[-1][1] < CELL_GAP:
            out[-1] = [out[-1][0], w.x1, out[-1][2] + " " + w.text, out[-1][3] + [w]]
        else:
            out.append([w.x0, w.x1, w.text, [w]])
    return out


def split_wide(pieces, columns):
    """Sklejone komórki obejmują środki kilku kolumn: dzielimy je wtedy po słowach."""
    for y, (x0, x1, text, words) in pieces:
        covered = [c for c in columns.values() if x0 < c < x1]
        if len(covered) < 2:
            yield y, (x0, x1, text)
            continue
        parts = collections.defaultdict(list)
        for w in words:
            parts[min(covered, key=lambda c: abs(mid_x(w) - c))].append(w)
        for ws in parts.values():
            yield y, (ws[0].x0, ws[-1].x1, " ".join(w.text for w in ws))


def clean(text):
    return re.sub(r"[\x00-\x1f]", "≤", text).strip()


def parse_page(words, page, rows, groups, problems):
    # Nagłówek tabeli to wiersz zawierający DIN, JIS i UNS.
    heads = []
    for din in (w for w in words if w.text == "DIN"):
        near = [w for w in words if abs(mid_y(w) - mid_y(din)) < 3 and -60 < w.x0 - din.x0 < 520]
        if {"JIS", "UNS", "UNI"} <= {w.text for w in near}:
            heads.append((din, near))
    for din, near in heads:
        y = mid_y(din)
        # „Number” i „Reference” stoją w drugiej linii nagłówka, nieco niżej.
        band = [w for w in words if abs(mid_y(w) - y) < 9 and -60 < w.x0 - din.x0 < 560]
        columns = {}
        for w in sorted(band, key=lambda w: w.x0):
            name = HEADINGS.get(w.text)
            if name and name not in columns:
                columns[name] = mid_x(w)
        missing = [c for c in COLUMNS if c not in columns]
        if missing:
            problems.append(f"str. {page}: brak kolumn {missing}")
            continue
        left, right = columns["AISI"] - 30, columns["reference"] + 45
        same_side = [mid_y(d) for d, _ in heads if mid_y(d) > y + 10 and abs(d.x0 - din.x0) < 200]
        titles = [mid_y(w) for w in words if w.text == "Workpiece" and left - 30 < w.x0 < right and y + 10 < mid_y(w)]
        bottom = min(same_side + titles, default=10_000)
        # Tytuł z oznaczeniem grupy stoi nad nagłówkiem.
        marks = [w for w in words if GROUP.match(w.text) and left - 10 < w.x0 < right and 10 < y - mid_y(w) < 45]
        found = {w.text for w in marks}
        if len(found) != 1:
            problems.append(f"str. {page}: grupa niejednoznaczna nad tabelą ({sorted(found)})")
            continue
        group = found.pop()
        # Opis grupy (skład, wytrzymałość, twardość) to linia między tytułem a nagłówkiem.
        for _, line in lines([w for w in words if left <= w.x0 < right and 10 < y - mid_y(w) < 40]):
            text = clean(" ".join(w.text for w in line))
            if group in text and "Workpiece" not in text and len(text) > 25:
                text = text[text.index(group):].removeprefix(group).strip().removeprefix(group).strip()
                if len(text) > len(groups.get(group, "")):
                    groups[group] = text
        body = [w for w in words if y + 7 < mid_y(w) < bottom - 4 and left <= w.x0 < right]
        parsed = []
        for row_y, line in lines(body):
            if line[0].text in ("NOTE:", "(continued)") or any(re.match(r"^(Y\d{3}|\(continued\))$", w.text) for w in line):
                continue
            parsed.append((row_y, chunks(line)))
        # Pełny wiersz ma komórki w większości kolumn (puste to myślniki). Krótkie linie to
        # zawinięty tekst komórki i należą do najbliższego wiersza.
        anchors = [[row_y, [(row_y, c) for c in cells]] for row_y, cells in parsed if len(cells) >= 7]
        for row_y, cells in parsed:
            if len(cells) >= 7 or not anchors:
                continue
            nearest = min(anchors, key=lambda a: abs(a[0] - row_y))
            if abs(nearest[0] - row_y) < 9:
                nearest[1] += [(row_y, c) for c in cells]
            else:
                problems.append(f"str. {page} {group}: samotna linia „{' '.join(c[2] for c in cells)}”")
        for row_y, pieces in anchors:
            cells = collections.defaultdict(list)
            for _, (x0, x1, value) in sorted(split_wide(pieces, columns), key=lambda p: (p[0], p[1][0])):
                centre = (x0 + x1) / 2
                distance, name = min((abs(centre - cx), n) for n, cx in columns.items())
                cells[name].append(value)
            record = {n: clean(" ".join(v)) for n, v in cells.items()}
            # Brak komórki w którejś kolumnie oznacza, że sąsiednie teksty mogły się skleić.
            incomplete = len(record) < len(COLUMNS)
            record = {n: v for n, v in record.items() if v not in ("", "–", "-", "—")}
            if not record or set(record) <= {"reference"}:
                continue
            if incomplete:
                record["uncertain"] = True
            # y, top, x0, x1 służą tylko do wycinania wiersza na stronie kontrolnej.
            rows.append({"group": group, **record, "page": page, "y": round(row_y, 1), "top": round(y - 14, 1),
                         "x0": round(left, 1), "x1": round(right, 1)})


def main(pdf, out):
    rows, groups, problems = [], {}, []
    numbers_in_text = collections.Counter()
    for page in PAGES:
        words = words_of(pdf, page)
        parse_page(words, page, rows, groups, problems)
        numbers_in_text.update((page, w.text) for w in words if re.match(r"^\d\.\d{4}$", w.text))
    got = collections.Counter((r["page"], n) for r in rows for n in re.findall(r"\b\d\.\d{4}\b", r.get("number", "")))
    # Komórki, w których coś się skleiło: dwa numery materiałowe albo numer poza swoją kolumną.
    merged = [r for r in rows if any(re.search(r"\b\d\.\d{4}\b", v) for k, v in r.items()
                                     if k in COLUMNS and k not in ("number", "reference"))]
    uncertain = [r for r in rows if r.get("uncertain")]
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "materials", "maker": "Kennametal", "source": pdf.rsplit("/", 1)[-1],
                   "groups": groups, "rows": rows}, f, ensure_ascii=False, indent=1)
    print("wierszy:", len(rows), " z numerem materiałowym:", sum("number" in r for r in rows))
    print("grupy:", dict(sorted(collections.Counter(r["group"] for r in rows).items())))
    print("numery w tekście:", sum(numbers_in_text.values()), " w kolumnie numerów:", sum(got.values()),
          " brakujące:", sum((numbers_in_text - got).values()))
    print("numer w obcej kolumnie:", len(merged))
    for r in merged[:8]:
        print("  ", {k: v for k, v in r.items() if k not in ("y", "top", "x0", "x1")})
    print("wiersze niepewne (niepełny układ komórek):", len(uncertain))
    for r in uncertain[:12]:
        print("  ", {k: v for k, v in r.items() if k not in ("y", "top", "x0", "x1", "uncertain")})
    print("uwagi:", len(problems), problems[:12])


if __name__ == "__main__":
    main(*sys.argv[1:3])

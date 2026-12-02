#!/usr/bin/env python3
"""Płytki tokarskie i oprawki Iscar z katalogu Turning Lines (PDF z warstwą tekstu).

Użycie: python3 -I iscar_toczenie.py TURNING_CATALOG_part_1.pdf WYNIK.json
Wynik ma ten sam format co taegutec_toczenie.json (holders, inserts), więc apka czyta go bez zmian.
Gatunki dostają grupy ISO z tabeli „Turning Materials Grades Chart”. Płytki opisane w katalogu jako
„do aluminium” dostają tylko grupę N, bo ten sam gatunek (np. IC20) jest tam podany także dla stali.
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import collections
import html
import json
import os
import re
import subprocess
import sys

Word = collections.namedtuple("Word", "left top right bottom text")
WORD = re.compile(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">([^<]*)</word>')
BULLET = "•"
GRADE = re.compile(r"^I[A-Z]\d{1,4}[A-Z]{0,2}$")
RANGE = re.compile(r"^(\d+\.\d+)-{1,2}(\d+\.\d+)$")
ISO_TOKEN = re.compile(r"^([PMKNSH])[\dO]{2}-[PMKNSH]?[\dO]{2}$")
NUMBER = re.compile(r"^-?\d+(?:\.\d+)?$")
DECIMAL = re.compile(r"^-?\d+\.\d+$")
END_MARKS = ("•", "For", "(1)", "(2)", "(3)", "(4)", "(5)", "Spare", "*")
ALUMINIUM = re.compile(r"alumin|non-ferrous", re.I)


def pages(pdf):
    xml = subprocess.run(["pdftotext", "-bbox", pdf, "-"], capture_output=True, check=True).stdout.decode("utf-8", "replace")
    for chunk in xml.split("<page ")[1:]:
        found = []
        for a, b, c, d, t in WORD.findall(chunk):
            w = Word(float(a), float(b), float(c), float(d), html.unescape(t).replace("​", ""))
            if len(w.text) > 1 and set(w.text) == {BULLET}:
                step = (w.right - w.left) / len(w.text)
                found += [Word(w.left + i * step, w.top, w.left + (i + 1) * step, w.bottom, BULLET) for i in range(len(w.text))]
            else:
                found.append(w)
        yield found


def cx(w):
    return (w.left + w.right) / 2


def cy(w):
    return (w.top + w.bottom) / 2


def rows(found, tolerance=3.0):
    result = []
    for w in sorted(found, key=lambda w: (cy(w), w.left)):
        if result and cy(w) - result[-1][0] < tolerance:
            result[-1][1].append(w)
        else:
            result.append((cy(w), [w]))
    return [(y, sorted(r, key=lambda w: w.left)) for y, r in result]


def grade_chart(all_pages):
    """Grupy ISO gatunków. Komórki ISO leżą w kolumnie obok nazwy; blok gatunku sięga do połowy odległości od sąsiada."""
    chart = collections.defaultdict(list)
    for found in all_pages:
        text = " ".join(w.text for w in found)
        if "Materials Grades Chart" not in text:
            continue
        names = sorted((w for w in found if GRADE.match(w.text) and w.left < 150), key=cy)
        tokens = [w for w in found if ISO_TOKEN.match(w.text) and w.left < 200]
        for token in tokens:
            nearest = min(names, key=lambda n: abs(cy(n) - cy(token)))
            letter = token.text[0]
            if letter not in chart[nearest.text]:
                chart[nearest.text].append(letter)
    return dict(chart)


def clean(name):
    return re.sub(r"\(\d\)$", "", name)


def title_above(found, header, previous=0.0):
    """Nazwa rodziny (większa czcionka) i opis pod nią, nad tabelą."""
    limit = header.left + 230
    block = [w for w in found if previous < w.top < header.top - 1 and header.left - 8 <= w.left < limit]
    lines = rows(block)
    big = [i for i, (_, row) in enumerate(lines) if row[0].bottom - row[0].top > 10.3 and not row[0].text.startswith(END_MARKS)]
    if not big:
        return "", ""
    start = big[-1]
    title = " ".join(w.text for w in lines[start][1])
    left = lines[start][1][0].left
    description = [" ".join(w.text for w in row) for _, row in lines[start + 1:] if abs(row[0].left - left) < 3]
    description = [t for t in description if t != "Dimensions" and not re.fullmatch(r"[\d°º˚ ]+", t)]
    return title, " ".join(description)


def table_rows(found, header, designation):
    """Wiersze danych pod nagłówkiem, aż do przypisów albo następnego nagłówka."""
    below = [w for w in found if cy(w) > cy(header) + 5]
    result = []
    for y, row in rows(below):
        first = row[0]
        if first.text in ("Designation",) or first.text.startswith(END_MARKS):
            break
        if result and y - result[-1][0] > 17:
            break  # dalej jest już tytuł następnej tabeli
        if abs(first.left - designation.left) > 6:
            continue
        result.append((y, row))
    return result


def merge_range(low_high):
    return f"{low_high[0]}–{low_high[1]}"


def numbers(row, columns):
    values = {}
    for w in row:
        if not NUMBER.match(w.text):
            continue
        name, column = min(columns.items(), key=lambda kv: abs(cx(w) - kv[1]))
        if abs(cx(w) - column) < 22:
            values.setdefault(name, w.text)
    return values


def process(all_pages, chart):
    holders, inserts, problems = [], [], []
    for number, found in enumerate(all_pages, 1):
        heads = [w for w in found if w.text == "Designation"]
        previous = 0.0
        for header in sorted(heads, key=lambda w: w.top):
            header_row = [w for w in found if abs(cy(w) - cy(header)) < 3]
            # Nazwy gatunków bywają ułożone schodkowo w dwóch–trzech wierszach nad „Designation”.
            insert_grades = sorted((w for w in found if GRADE.match(w.text) and header.top - 45 < w.top < header.bottom + 3
                                    and w.left > header.right), key=lambda w: w.left)
            miid = next((w for w in header_row if w.text.startswith("MIID")), None)
            ap_head = next((w for w in header_row if w.text == "(mm)"), None)
            feed_head = any(w.text == "(mm/rev)" for w in header_row)
            family, description = title_above(found, header, previous)
            data_rows = table_rows(found, header, header)
            previous = max(previous, data_rows[-1][0] if data_rows else cy(header))
            if miid is not None:
                columns = {clean(w.text): cx(w) for w in header_row if w.left > header.right and w.left < miid.left - 1
                           and not re.fullmatch(r"\(\d\)", w.text)}
                if not columns:
                    continue
                first_column = min(columns.values())
                for y, row in data_rows:
                    code = " ".join(w.text for w in row if w.right < first_column - 12)
                    seat = " ".join(w.text for w in row if w.left > miid.left - 8)
                    if not code or not seat:
                        continue
                    record = {"family": family, "page": number, "MIID": seat}
                    record.update(numbers([w for w in row if w.right >= first_column - 12 and w.left < miid.left - 8], columns))
                    for name in expand(code):
                        holders.append({"code": name, **record})
            elif insert_grades and ap_head is not None:
                columns = {w.text: cx(w) for w in header_row
                           if w.left > header.right and not GRADE.match(w.text) and w.text != "(mm)" and w.text != "(mm/rev)"
                           and re.fullmatch(r"[A-Z][A-Za-z]?\d?", w.text)}
                grade_columns = {w.text: cx(w) for w in insert_grades}
                only_aluminium = bool(ALUMINIUM.search(description))
                count = 0
                for y, row in data_rows:
                    ranges = [m for w in row for m in [RANGE.match(w.text)] if m]
                    if not ranges:
                        continue
                    first_range = next(w for w in row if RANGE.match(w.text))
                    dims = [w for w in row if DECIMAL.match(w.text) and w.left < first_range.left]
                    code_words = [w for w in row if w.right <= (min(w2.left for w2 in dims) + 1 if dims else -1)]
                    code = " ".join(w.text for w in code_words)
                    code = re.sub(r"\s+", " ", code).strip()
                    if not re.match(r"^[A-Z0-9][A-Z0-9-]{2,}\S* ?\d{2}", code):
                        problems.append((number, "kod?", code, " ".join(w.text for w in row)[:100]))
                        continue
                    dots = [w for w in row if w.text == BULLET]
                    names = []
                    for dot in dots:
                        name, column = min(grade_columns.items(), key=lambda kv: abs(cx(dot) - kv[1]))
                        if abs(cx(dot) - column) < 18 and name not in names:
                            names.append(name)
                    grades = []
                    for name in names:
                        letters = ["N"] if only_aluminium else chart.get(name) or [""]
                        grades += [{"iso": letter, "grade": name} for letter in letters]
                    record = {"code": code, "family": f"{family}: {description}" if description else family, "page": number,
                              "grades": grades}
                    for key, value in numbers(row, columns).items():
                        record["LE" if key == "L" else key] = value
                    if feed_head and len(ranges) >= 2:
                        record["AP"] = merge_range(ranges[-2].groups())
                        record["FN"] = merge_range(ranges[-1].groups())
                    else:
                        record["AP"] = merge_range(ranges[-1].groups())
                    inserts.append(record)
                    count += 1
                if not count:
                    problems.append((number, "tabela bez wierszy", family))
    return holders, inserts, problems


def expand(code):
    """„SVQCR/L-16” oznacza dwie oprawki (prawą i lewą); rozdzielamy, żeby szukanie po „SVQCR-16” je znajdowało."""
    m = re.search(r"([A-Z])R/L", code)
    if not m:
        return [code]
    return [code.replace("R/L", "R", 1), code.replace("R/L", "L", 1)]


def seat_info(raw):
    """Gniazdo płytki z ostatniej kolumny, razem z dopiskami o śrubach. Zwraca (opis, płytka wzorcowa dla apki).

    „VC.. 1604” oznacza płytki V/C o rozmiarze 16 i grubości 04; apka porównuje kształt, kąt przyłożenia, rozmiar i grubość
    z oznaczeniem ISO, więc budujemy z tego pełny kod („VCMT 160404”).
    """
    m = re.search(r"\b([A-Z]{4}) (\d{5,6}[A-Z0-9X]*(?:-[A-Z0-9]+)?)", raw)
    if m:
        return m[0], m[0]
    m = re.search(r"\b([A-Z]{4}) (\d{2}[\dTX]\d)\b", raw)
    if m:
        return m[0], f"{m[1]} {m[2]}04"
    m = re.search(r"\b([A-Z]{2})\.\.\s*(\d{2}[\dTX]\d)", raw)
    if m:
        return f"{m[1]}.. {m[2]}", f"{m[1]}MT {m[2]}04"
    return raw[:40], raw[:40]


def unique(items, key):
    seen, result = set(), []
    for item in items:
        k = key(item)
        if k not in seen:
            seen.add(k)
            result.append(item)
    return result


def main(pdf, out):
    all_pages = list(pages(pdf))
    chart = grade_chart(all_pages)
    holders, inserts, problems = process(all_pages, chart)
    for h in holders:
        h["code"] = re.sub(r"\s*\(\d\)$", "", h["code"])
        h["SSC"], h["MIID"] = seat_info(h.pop("MIID"))  # SSC to np. „VC.. 1604”: apka pokazuje to jako rozmiar gniazda
    for i in inserts:
        i["code"] = re.sub(r"\s*\(\d\)$", "", i["code"])
    holders = unique(holders, lambda h: (h["code"], h["SSC"]))
    inserts = unique(inserts, lambda i: (i["code"], i.get("AP"), i.get("FN"), tuple(sorted((g["grade"], g["iso"]) for g in i["grades"]))))
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"maker": "Iscar", "source": os.path.basename(pdf), "holders": holders, "inserts": inserts},
                  f, ensure_ascii=False, indent=1)
    print("gatunki z tabeli ISO:", len(chart), sorted(chart.items())[:40])
    print("oprawki:", len(holders), "płytki:", len(inserts), "problemy:", len(problems))


if __name__ == "__main__":
    main(*sys.argv[1:3])

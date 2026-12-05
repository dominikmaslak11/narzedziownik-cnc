#!/usr/bin/env python3
"""Frezy składane (korpusy i płytki) z katalogu frezowania Sandvik Coromant (PDF z warstwą tekstu).

Użycie: python3 -I sandvik_frezowanie.py KATALOG.pdf WYNIK.json
Korzysta z pomocników ekstraktora toczenia (ten sam układ tabel: kolumny gatunków z kropkami ●/○ i grupy ISO).
Wynik: {kind:"mill-cutters", maker, source, cutters:[...], inserts:[...]}. Dane chronione prawem autorskim: tylko lokalnie.
"""
import collections
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sandvik_toczenie as base  # noqa: E402

CODE = re.compile(r"^(?:[A-Z]{1,3}\d{2,3}[A-Z]?|\d{3}[A-Z]?)-")
NUM = re.compile(r"^\d+(?:\.\d+)?$")
TITLE_SKIP = re.compile(r"^(Cylindrical|Arbor|Weldon|Metric|Imperial|Optimised|Wiper|Light|Medium|Heavy)", re.I)


def page_titles(words):
    """Nagłówki sekcji na stronie (większa czcionka): nazwa rodziny i opis, np. „CoroMill® 390, cutter for square shoulder milling”."""
    result = []
    for w in sorted(words, key=lambda w: w.y0):
        if w.y0 < 70 and w.y1 - w.y0 > 14:
            result.append(w)
    lines = base.lines(result, 4)
    return [" ".join(x.text for x in line) for line in lines]


def numbers(row, columns, names):
    """Pierwsza liczba pod każdą z nazw kolumn."""
    found = {}
    for w in row:
        if NUM.match(w.text):
            name = base.column_of(w, columns)
            if name in names and name not in found:
                found[name] = float(w.text)
    return found


def parse_cutters(words, head, bottom, columns, number, family, out):
    names = [n for _, n in columns]
    dc_x = columns[names.index("DC")][0]
    cn_x = next((x for x, n in columns if n == "CNSC"), None)
    dcon_x = next((x for x, n in columns if n.startswith("DCON")), None)
    body = [w for w in words if head.y0 + 6 < w.y0 < bottom and w.x0 >= head.x0 - 3]
    for row in base.lines(body):
        if not row or not CODE.match(row[0].text):
            continue
        code = row[0].text
        rest = [w for w in row[1:]]
        record = {"code": code, "family": family, "page": number}
        vals = {}
        for w in rest:
            if not NUM.match(w.text):
                continue
            # kolumny liczbowe wyrównane do prawej: bierzemy najbliższy nagłówek po środku słowa
            centre = (w.x0 + w.x1) / 2
            best = min(columns, key=lambda c: abs(c[0] + 8 - centre) if c[1] != "CNSC" else 1e9)
            vals.setdefault(("pos", best[1]), []).append(w)
        # prosto: kolumny według najbliższego początku nagłówka z lewej strony (jak w tabeli płytek)
        by = collections.defaultdict(list)
        for w in rest:
            if NUM.match(w.text):
                by[base.column_of(w, [(x - 12, n) for x, n in columns])].append(w.text)
        def first(name):
            return float(by[name][0]) if by.get(name) else None
        for name in ("DC", "DCX", "APMX", "DCON", "DCONMS", "LF", "LU", "RPMX"):
            value = first(name)
            if value is not None:
                record[name] = value
        if cn_x is not None:
            teeth = [w for w in rest if NUM.match(w.text) and "." not in w.text and cn_x - 14 <= w.x0 < (dcon_x or cn_x + 80) - 6]
            if teeth:
                record["teeth"] = int(teeth[-1].text)
        if "DC" in record:
            out.append(record)


def parse_inserts(words, head, bottom, columns, number, family, out):
    names = [n for _, n in columns]
    ssc_x = columns[names.index("SSC")][0]
    rotated = [w for w in words if head.y0 - 45 < w.y0 < head.y0 + 14 and head.x1 < w.x0 < ssc_x - 3
               and (w.y1 - w.y0) > 1.4 * (w.x1 - w.x0) and re.match(r"^[A-Z0-9]{3,8}$", w.text) and w.text != "530"]  # „530” to pionowy napis z boku, nie gatunek
    grades = sorted(((w.x0 + w.x1) / 2, w.text) for w in rotated)
    labels = [w for w in words if w.text in base.GROUPS and len(w.text) == 1 and head.y0 - 60 < w.y0 < head.y0
              and head.x1 < w.x0 < ssc_x]
    groups = base.split_groups(grades, labels)
    first_x = grades[0][0] - 5 if grades else ssc_x - 4
    body = [w for w in words if head.y0 + 6 < w.y0 < bottom and w.x0 >= head.x0 - 3
            and not (len(w.text) > 1 and w.y1 - w.y0 > 1.4 * (w.x1 - w.x0))]
    for row in base.lines(body):
        code = " ".join(w.text for w in row if w.x0 < first_x and w.text not in (base.FIRST, base.GOOD))
        if not CODE.match(code):
            continue
        values = collections.defaultdict(list)
        marks = []
        for w in row:
            if w.x0 >= ssc_x - 4:
                values[base.column_of(w, columns)].append(w.text)
            elif w.x0 >= first_x and w.text and set(w.text) <= {base.FIRST, base.GOOD}:
                step = (w.x1 - w.x0) / len(w.text)
                for i, mark in enumerate(w.text):
                    x = w.x0 + step * (i + .5)
                    distance, index = min((abs(x - gx), j) for j, (gx, _) in enumerate(grades))
                    if distance < 6:
                        marks.append({"iso": groups[index], "grade": grades[index][1], "first": mark == base.FIRST})
        record = {k: " ".join(v) for k, v in values.items()}
        if re.match(r"^[\dA-Z]", record.get("SSC", "")) and (marks or "RE" in record or "IC" in record):
            out.append({"code": code, **record, "grades": marks, "family": family, "page": number})


def main(pdf, out):
    cutters, inserts = [], []
    for number, words in enumerate(base.pages(pdf), 1):
        for head, bottom, unit in base.tables(words):
            if unit != "Metric":
                continue
            header = sorted((w for w in words if abs(w.y0 - head.y0) < 2.5 and w.x0 > head.x1 + 8), key=lambda w: w.x0)
            columns = [(w.x0, w.text) for w in header]
            names = [n for _, n in columns]
            family = base.title(words)
            if "SSC" in names:
                parse_inserts(words, head, bottom, columns, number, family, inserts)
            elif "DC" in names:
                parse_cutters(words, head, bottom, columns, number, family, cutters)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "mill-cutters", "maker": "Sandvik", "source": os.path.basename(pdf), "cutters": cutters,
                   "inserts": inserts}, f, ensure_ascii=False, indent=1)
    print("korpusy:", len(cutters), "z zębami:", sum("teeth" in c for c in cutters), "płytki:", len(inserts),
          "z gatunkami:", sum(bool(i["grades"]) for i in inserts))
    print(collections.Counter(c["family"] for c in cutters).most_common(8))


if __name__ == "__main__":
    main(*sys.argv[1:3])

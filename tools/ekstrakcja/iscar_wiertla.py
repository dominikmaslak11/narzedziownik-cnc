#!/usr/bin/env python3
"""Wiertła z katalogu Iscar (obróbka otworów): pełnowęglikowe, korpusy, głowice i płytki.

Użycie: python3 -I iscar_wiertla.py HOLE_MAKING_CATALOG.pdf WYNIK.json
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
GRADE = re.compile(r"^IC\d{2,5}[A-Z]?$")
# Strony pliku PDF: wiertła składane i pełnowęglikowe (bez poradników).
SECTIONS = {"indexable": range(7, 178), "solid": range(187, 243)}


def mid_x(w):
    return (w.x0 + w.x1) / 2


def mid_y(w):
    return (w.y0 + w.y1) / 2


def pages(pdf):
    xml = subprocess.run(["pdftotext", "-bbox", "-f", "1", "-l", "245", pdf, "-"], capture_output=True,
                         check=True).stdout.decode("utf-8", "replace")
    for number, chunk in enumerate(xml.split("<page ")[1:], 1):
        yield number, [Word(*map(float, m.groups()[:4]), html.unescape(m[5])) for m in WORD.finditer(chunk)]


def lines(words, tolerance=2.6):
    result = []
    for w in sorted(words, key=mid_y):
        if result and abs(mid_y(w) - result[-1][0]) <= tolerance:
            result[-1][1].append(w)
        else:
            result.append((mid_y(w), [w]))
    return [(y, sorted(ws, key=lambda w: w.x0)) for y, ws in result]


def number(text):
    try:
        return float(text)
    except (TypeError, ValueError):
        return None


def page_number(words):
    bottom = [w for w in words if w.y0 > 780 and w.text.isdigit() and len(w.text) <= 3]
    return int(bottom[0].text) if bottom else None


def parse_page(words, page, section, items, problems):
    heads = sorted((w for w in words if w.text == "Designation"), key=mid_y)
    printed = page_number(words)
    notes_y = sorted(mid_y(w) for w in words if w.text in ("For", "•"))
    for index, head in enumerate(heads):
        y = mid_y(head)
        bottom = mid_y(heads[index + 1]) - 8 if index + 1 < len(heads) else 800
        top = mid_y(heads[index - 1]) + 20 if index else 30
        header = sorted((w for w in words if abs(mid_y(w) - y) < 4 and w.x0 > head.x1 + 4), key=lambda w: w.x0)
        columns = []
        for w in header:
            name = re.sub(r"\(\d+\)$", "", w.text)
            if re.match(r"^[A-Z][A-Za-z0-9]*$", name) and not GRADE.match(name):
                columns.append((mid_x(w), name))
        grades = sorted((mid_x(w), w.text) for w in words if GRADE.match(w.text) and -45 < mid_y(w) - y < 10
                        and w.x0 > head.x1)
        names = [n for _, n in columns]
        kind = None
        if "DC" in names or "DCN" in names:
            if "MIID" in names or ("OAL" in names and "DCN" in names):
                kind = "body"
            elif "OAL" in names:
                kind = "solid" if section == "solid" else None
            elif "SSC" in names or "LF" in names:
                kind = "head"
        elif {"IC", "S"} <= set(names):
            kind = "insert"
        if section == "solid" and kind in ("head", "body"):
            kind = None
        if kind is None:
            continue
        # Opis rodziny: tekst w lewym górnym rogu nad tabelą.
        block = [w for w in words if head.x0 - 8 < w.x0 < head.x0 + 120 and top < mid_y(w) < y - 12
                 and w.text not in ("Dimensions",)]
        text_lines = [" ".join(w.text for w in line) for _, line in lines(block)]
        text_lines = [t for t in text_lines if len(t) > 2 and not re.match(r"^[A-Z]{1,4}\d?$", t)]
        description = " ".join(text_lines)
        first_x = columns[0][0]
        limit = columns[0][0] - 18
        rows = []
        last_y = y
        for row_y, line in lines([w for w in words if y + 6 < mid_y(w) < bottom and w.x0 >= head.x0 - 4]):
            designation = " ".join(w.text for w in line if mid_x(w) < limit)
            if row_y - last_y > 26 and rows:
                break
            if not re.match(r"^[A-Z][A-Z0-9/-]+( |-)", designation + " ") or designation.startswith(("For", "Dimensions")):
                continue
            cells = collections.defaultdict(list)
            marks = []
            for w in line:
                if mid_x(w) < limit:
                    continue
                if w.text in ("•", "●"):
                    near = min(grades, key=lambda g: abs(g[0] - mid_x(w)), default=None)
                    if near and abs(near[0] - mid_x(w)) < 8:
                        marks.append(near[1])
                    continue
                distance, name = min((abs(mid_x(w) - x), n) for x, n in columns)
                if distance < 40:
                    cells[name].append(w.text)
            record = {n: " ".join(v) for n, v in cells.items()}
            if "MIID" in record:
                # Dalej stoi kolumna z kluczem montażowym bez tekstowego nagłówka („K DCN 6…”).
                record["MIID"] = re.split(r"\s+K\s+(?=[A-Z0-9])", record["MIID"])[0]
            diameter = number(record.get("DC") or record.get("DCN") or record.get("IC"))
            if diameter is None:
                continue
            last_y = row_y
            rows.append((designation, record, marks, row_y))
        if not rows:
            continue
        # Przypis pod tabelą wymienia strony pasujących korpusów.
        end = rows[-1][3]
        footer = [w for w in words if end + 4 < mid_y(w) < bottom and w.x0 >= head.x0 - 8]
        footer_text = " ".join(w.text for _, line in lines(footer) for w in line)
        tools = []
        if "For tools" in footer_text:
            tools = sorted({int(n) for n in re.findall(r"\((\d{1,3})\)", footer_text.split("For tools", 1)[1])})
        for designation, record, marks, row_y in rows:
            item = {"type": kind, "code": designation, "page": page, "printed": printed, "family": description,
                    "y": round(row_y, 1)}
            item.update({k: v for k, v in record.items() if v not in ("", "-")})
            if marks:
                item["grades"] = marks
            if tools:
                item["tool_pages"] = tools
            items.append(item)


def describe(item):
    """Chłodzenie i krotność głębokości wynikające z opisu rodziny i oznaczenia."""
    text = item["family"]
    if re.search(r"without\s+Coolant|External\s+Coolant", text, re.I):
        item["coolant"] = False
    elif re.search(r"Coolant", text, re.I):
        item["coolant"] = True
    m = re.search(r"(\d+(?:\.\d+)?)\s*x\s*D\b", text)
    if m:
        item["ratio"] = float(m[1])


def check(items):
    """Średnica zakodowana w oznaczeniu musi zgadzać się z kolumną tabeli."""
    problems = []
    checked = 0
    for item in items:
        value = number(item.get("DC") or item.get("DCN"))
        m = re.match(r"^(?:SCD|SCCD|DCN|ICK|ICM|ICN|ICP|HCP|FCP|ICG|ICH)\S* (\d{3,4})(?![\d.])", item["code"])
        if value is None or not m:
            continue
        digits = m[1]
        coded = int(digits) / (10 if len(digits) == 3 else 100)
        checked += 1
        if abs(coded - value) > .06:
            problems.append((item["code"], value, item["page"]))
    return checked, problems


def main(pdf, out):
    items, problems = [], []
    for page, words in pages(pdf):
        for section, span in SECTIONS.items():
            if page in span:
                parse_page(words, page, section, items, problems)
    for item in items:
        describe(item)
    checked, wrong = check(items)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "drills", "maker": "Iscar", "source": pdf.rsplit("/", 1)[-1], "items": items}, f,
                  ensure_ascii=False, indent=1)
    kinds = collections.Counter(i["type"] for i in items)
    print("pozycje:", len(items), dict(kinds))
    for k in kinds:
        mine = [i for i in items if i["type"] == k]
        print(f"  {k:7} z chłodzeniem {sum(i.get('coolant') is True for i in mine):5} bez {sum(i.get('coolant') is False for i in mine):4}"
              f"  z xD {sum('ratio' in i for i in mine):5}  z gatunkiem {sum('grades' in i for i in mine):5}"
              f"  z MIID {sum('MIID' in i for i in mine):5}  z przypisem {sum('tool_pages' in i for i in mine):5}"
              f"  strony {min(i['page'] for i in mine)}-{max(i['page'] for i in mine)}")
    print("średnica z oznaczenia: sprawdzone", checked, "niezgodne", len(wrong))
    for w in wrong[:15]:
        print("  ", w)


if __name__ == "__main__":
    main(*sys.argv[1:3])

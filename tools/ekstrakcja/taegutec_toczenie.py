#!/usr/bin/env python3
"""Płytki tokarskie, noże, wytaczaki i prędkości TaeguTec z katalogu Turning 2026.

Użycie: python3 -I taegutec_toczenie.py TURNING.pdf KATALOG.json PREDKOSCI.json
PREDKOSCI.json to plik z parametry.py; wiersze TaeguTec są w nim dopisywane albo zastępowane.
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import collections
import json
import os
import re
import sys

# Tryb -I nie dodaje katalogu skryptu, a stamtąd bierzemy czytanie stron i nazwy materiałów.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from taegutec_rowki import DOT, cx, cy, rows, words  # noqa: E402
from wiercenie import ISO, NAMES  # noqa: E402

INSERT_PAGES = [*range(228, 291), *range(293, 318)]
HOLDER_PAGES = [*range(47, 128), *range(131, 142), *range(146, 156), *range(165, 202)]
SPEED_PAIRS = [(318, 319), (320, 321), (322, 323), (324, 325), (326, 327)]
GRADE = re.compile(r"^(?:PV|CT|TT|AB|AS|AW|TC|SC|TB|KB|TD|KP)\d{2,4}[A-Z]?$|^K10$|^[PK]\d0$")
NUMBERS = re.compile(r"^(\d+(?:\.\d+)?)-(\d+(?:\.\d+)?)$")
# Oznaczenie płytki po rodzinie: rozmiar ISO, np. 080408, 09T308, 160404R.
SIZE = re.compile(r"^(\d{2})(\d{2}|T\d|X\d)(\d{2}|M0|00)?[A-Z-]*$")


def unglued(found):
    """„RCMX100300” bez odstępu to nazwa rodziny i rozmiar; rozdzielamy, inaczej wiersze trafią do sąsiedniej rodziny."""
    result = []
    for w in found:
        m = re.fullmatch(r"([A-Z]{4})(\d{2}(?:\d{2}|T\d|X\d)(?:\d{2}|M[0O])?[A-Z-]*)", w.text)
        if m:
            middle = w.left + (w.right - w.left) * 4 / len(w.text)
            result += [w._replace(right=middle, text=m[1]), w._replace(left=middle + 0.1, text=m[2])]
        else:
            result.append(w)
    return result


def inserts(pdf):
    items, problems = [], []
    for page in INSERT_PAGES:
        found_page = words(pdf, page)
        for found in [unglued(found_page)]:
            heads = [w for w in found if GRADE.match(w.text)]
            designation = [w for w in found if w.text == "Designation"]
            if not designation or not heads:
                problems.append(("strona bez tabeli płytek", page))
                continue
            subtitle = " ".join(w.text for w in sorted((w for w in found if 30 < w.top < 46 and w.left < 260),
                                                        key=lambda w: w.left))
            feed_heads = [w for w in found if w.text in ("Feed", "(mm/rev)")]
            sizes = size_tables(found)
            prefix = ""
            tables_top = []
            for w in sorted(designation, key=lambda w: w.top):
                if not tables_top or w.top - tables_top[-1] > 6:
                    tables_top.append(w.top)
            for index, top in enumerate(tables_top):
                bottom = tables_top[index + 1] - 25 if index + 1 < len(tables_top) else 800
                left = min(w.left for w in designation if abs(w.top - top) <= 6)
                columns = {w.text: cx(w) for w in heads if top - 25 < w.top < top + 40}
                if not columns:
                    problems.append(("tabela bez gatunków", page, top))
                    continue
                first_grade = min(columns.values())
                body = [w for w in found if top + 18 < w.top < bottom and w.left > left - 30]
                for y, row in rows(body, 2.5):
                    text = [w for w in row if cx(w) < first_grade - 6]
                    start = next((i for i, w in enumerate(text) if SIZE.match(w.text)), None)
                    # Nazwa rodziny bywa w osobnym wierszu, wyśrodkowana nad grupą płytek.
                    lead = [w.text for w in text[:start] if re.fullmatch(r"[A-Z]{4}", w.text)]
                    if lead:
                        prefix = lead[-1]
                    if start is None:
                        continue
                    if not prefix:
                        problems.append(("płytka bez rodziny", page, text[start].text))
                        continue
                    size = text[start].text
                    breaker, ranges = [], []
                    for w in text[start + 1:]:
                        m = NUMBERS.match(w.text)
                        if m:
                            ranges.append((cx(w), [float(m[1]), float(m[2])]))
                        elif not ranges and re.fullmatch(r"[A-Z0-9][A-Z0-9/.-]{0,9}", w.text):
                            breaker.append(w.text)
                    grades = [min(columns, key=lambda g: abs(columns[g] - cx(w))) for w in row
                              if w.text == DOT and cx(w) > first_grade - 8]
                    if not grades:
                        problems.append(("płytka bez gatunku", page, prefix, size))
                        continue
                    item = {"code": " ".join([prefix, size, *breaker]), "family": f"TaeguTec – {subtitle}",
                            "page": page, "grades": grades}
                    m = SIZE.match(size)
                    table = sizes.get(m[1])
                    if table:
                        item.update({k: table[k] for k in ("IC", "S") if k in table})
                    if m[3] and m[3].isdigit() and m[3] != "00":
                        item["RE"] = f"{int(m[3]) / 10:g}"
                    values = [v for _, v in sorted(ranges)]
                    if len(values) == 2 and feed_heads:
                        item["AP"], item["FN"] = (f"{a:g}–{b:g}" for a, b in values)
                        if not (values[1][0] <= values[1][1] < 3):
                            problems.append(("podejrzany posuw", page, item["code"], values))
                            del item["AP"], item["FN"]
                    items.append(item)
    return items, problems


def size_tables(found):
    """Tabelki „Size | IC | S | RE” nad listą płytek."""
    result = {}
    for ic in (w for w in found if w.text == "IC" and 40 < w.top):
        heads = {w.text: cx(w) for w in found if w.text in ("IC", "S", "RE", "L") and abs(w.top - ic.top) < 4
                 and 0 <= cx(w) - cx(ic) < 130}
        for _, row in rows([w for w in found if ic.bottom - 2 < w.top < ic.bottom + 70 and cx(ic) - 70 < cx(w) < cx(ic) + 140], 2.5):
            if not re.fullmatch(r"\d\d", row[0].text) or cx(row[0]) > cx(ic) - 15:
                continue
            for w in row[1:]:
                name = min(heads, key=lambda h: abs(heads[h] - cx(w)))
                if abs(heads[name] - cx(w)) < 18 and re.fullmatch(r"[\d.]+", w.text):
                    result.setdefault(row[0].text, {})[name] = w.text
    return result


def representative(text):
    """Z zapisu „CN... 1204...” robi przykładową płytkę o tym samym kształcie i rozmiarze, do dopasowania."""
    m = re.search(r"\b([A-Z]{2,4})[.…]*([A-Z])?[.…]*\s*(?:\d\d°\s*)?(\d{2}(?:\d\d|T\d|X\d))", text)
    if not m or m[1][:2] in ("TT", "LS"):
        return ""
    letters, last, size = m[1], m[2], m[3]
    if len(letters) < 4:
        # Brakujące litery to dokładność i mocowanie; „CN...N” to płytka bez otworu.
        accuracy = letters[2] if len(letters) == 3 else "M"
        letters = letters[:2] + accuracy + (last or ("G" if letters[1] == "N" else "T"))
    # Płytki rombowe KNUX, szynowe, okrągłe i specjalne dopasowujemy po początku oznaczenia, bez promienia.
    if letters[0] == "R":
        return f"{letters} {size}00"
    if letters[0] in "KLB" or letters == "SNMD":
        return f"{letters} {size}"
    return f"{letters} {size}08"


def holders(pdf):
    items, problems = [], []
    for page in HOLDER_PAGES:
        found = words(pdf, page)
        tables = sorted((w for w in found if w.text == "Designation"), key=lambda w: w.top)
        tables = [t for t in tables if any(w.text == "Insert" and abs(w.top - t.top) < 14 and w.left > t.right for w in found)]
        if not tables:
            problems.append(("strona bez tabeli oprawek", page))
            continue
        subtitle = " ".join(w.text for w in sorted((w for w in found if 30 < w.top < 46 and w.left < 300), key=lambda w: w.left))
        for head in tables:
            insert_head = max((w for w in found if w.text == "Insert" and abs(w.top - head.top) < 14), key=lambda w: w.left)
            dims = [w for w in found if head.top - 8 < w.top < head.top + 14 and head.right + 8 < w.left < insert_head.left - 6
                    and re.match(r"[A-Z]", w.text) and w.text not in ("Dimension", "Designation", "Insert")]
            if not dims:
                problems.append(("brak nazw wymiarów", page))
                continue
            first_dim, last_dim = min(cx(w) for w in dims), max(cx(w) for w in dims)
            end = min((w.top for w in found if w.text in ("Spare", "▸", "•") and w.top > head.bottom + 10), default=520)
            body = [w for w in found if head.bottom + 8 < w.top < end - 2 and w.left > head.left - 60]
            prefix = ""
            # Opis płytki stoi tylko przy pierwszym wierszu grupy; bywa przesunięty o pół wiersza.
            noted = [w for w in found if head.bottom - 1 < w.top < end - 2 and cx(w) >= last_dim + 13]
            note_rows = [(y, " ".join(w.text for w in row)) for y, row in rows(noted, 2.5)]
            notes = []
            for i, (y, text) in enumerate(note_rows):
                if representative(text):
                    notes.append((y, text))
                elif re.match(r"[A-Z]{2}", text) and i + 1 < len(note_rows):
                    # Nazwa płytki i jej rozmiar bywają w dwóch wierszach.
                    joined = f"{text} {note_rows[i + 1][1]}"
                    if representative(joined) and not representative(note_rows[i + 1][1]):
                        notes.append((y, joined))
            for y, row in rows(body, 2.5):
                name = [w for w in row if cx(w) < first_dim - 11 and not re.fullmatch(r"[\d.]+°", w.text)]
                values = []
                for w in row:
                    if first_dim - 11 <= cx(w) < last_dim + 13:
                        column = min(dims, key=lambda h: abs(cx(h) - cx(w)))
                        if abs(cx(column) - cx(w)) < 15 and re.fullmatch(r"[\d.]+\*?|-", w.text):
                            values.append((column.text, w.text.rstrip("*")))
                wanted = next((text for at, text in reversed(notes) if at <= y + 3), notes[0][1] if notes else "")
                tokens = [re.sub(r"\(\d\)|[*＊]", "", w.text) for w in name]
                tokens = [t for t in tokens if t and t not in ("#", "\uf050")]
                if any("exchangeable" in t or "max." in t for t in tokens):
                    continue
                if len(tokens) > 1 and tokens[0].endswith("-"):
                    tokens[:2] = [tokens[0] + tokens[1]]
                lead = [i for i, t in enumerate(tokens) if re.fullmatch(r"(?:C\d[.…]*)?[A-Z0-9-]*[A-Z]{3,}[A-Z]*(?:R/L|R|L|N)?(?:-[A-Z]+)*", t)
                        and not t.isdigit()]
                if not values or not tokens:
                    # Nazwa rodziny bywa w osobnym wierszu nad rozmiarami.
                    if lead and not values:
                        prefix = " ".join(tokens[:lead[0] + 1])
                    continue
                if lead and len(tokens) > lead[0] + 1:
                    prefix, tokens = " ".join(tokens[:lead[0] + 1]), tokens[lead[0] + 1:]
                elif re.match(r"[ASCE]\d\d[A-Z]", tokens[0]):
                    prefix = ""  # wytaczaki: oznaczenie zaczyna się od chwytu, np. „S25T PCLNR/L12”
                elif not prefix:
                    prefix = subtitle_code(found)
                code = " ".join(([prefix] if prefix else []) + tokens)
                if not re.search(r"\d|[A-Z]{4}", code):
                    continue
                # Dopisek rodziny (TMY-, TMS-…) bywa wydrukowany tylko w pierwszym wierszu grupy.
                family = re.match(r"(TM[A-Z]-)", subtitle_code(found))
                if family and not code.startswith("TM"):
                    code = family[1] + code
                if not wanted:
                    problems.append(("oprawka bez płytki", page, code))
                    continue
                data = {k: v for k, v in values if v != "-"}
                if tokens and tokens[0] == "FWT" or code.startswith("FWT"):
                    continue
                # „-TB” bywa i w nazwie rodziny, i przy rozmiarze; wystarczy raz.
                if code.endswith("-TB"):
                    code = re.sub(r"-TB(?= )", "", code)
                for hand_code in hands(code):
                    items.append({"code": hand_code, "family": f"TaeguTec – {subtitle}; płytki wg katalogu: {wanted}",
                                  "page": page, "SSC": "", "MIID": representative(wanted),
                                  **{("DMIN" if k.upper() == "MIN" else k.upper()): v for k, v in data.items()}})
    return items, problems


def subtitle_code(found):
    # Tytuł strony to duże litery u góry; drobne napisy z rysunku pomijamy.
    top = sorted((w for w in found if w.top < 28 and w.left < 200 and w.bottom - w.top > 16), key=lambda w: w.left)
    return top[0].text if top else ""


def hands(code):
    """„PCLNR/L 2525 M12” to dwa noże: prawy i lewy."""
    return [code.replace("R/L", "R", 1), code.replace("R/L", "L", 1)] if "R/L" in code else [code]


def speeds(pdf):
    rows_out, problems = [], []
    for label_page, value_page in SPEED_PAIRS:
        labels = words(pdf, label_page)
        columns = collections.defaultdict(list)
        for w in labels:
            if w.top > 90 and w.text.isdigit() and 1 <= int(w.text) <= 41:
                columns[round(cx(w) / 6)].append((cy(w), int(w.text)))
        numbered = [c for c in columns.values() if [n for _, n in sorted(c)] == list(range(1, 42))]
        if not numbered:
            raise SystemExit(f"strona {label_page}: nie widzę numerów materiałów")
        anchors = numbered[0]
        for page, found in ((label_page, labels), (value_page, words(pdf, value_page))):
            heads = {w.text: cx(w) for w in found if GRADE.match(w.text) and w.top < 140}
            for w in found:
                m = NUMBERS.match(w.text)
                if not m or not heads or cy(w) < min(a[0] for a in anchors) - 4 or w.left < max(0, min(heads.values()) - 30):
                    continue
                grade = min(heads, key=lambda g: abs(heads[g] - cx(w)))
                y, number = min(anchors, key=lambda a: abs(a[0] - cy(w)))
                if abs(heads[grade] - cx(w)) > 18 or abs(y - cy(w)) > 5:
                    problems.append(("prędkość poza siatką", page, w.text))
                    continue
                low, high = int(float(m[1])), int(float(m[2]))
                if not 0 < low < high:
                    problems.append(("zła prędkość", page, number, grade, w.text))
                    continue
                rows_out.append({"maker": "TaeguTec", "iso": ISO[number], "group": str(number),
                                 "material": NAMES[number], "grade": grade, "min": low, "max": high, "page": page})
    return rows_out, problems


def main(pdf, out, speed_file):
    insert_items, a = inserts(pdf)
    holder_items, b = holders(pdf)
    speed_rows, c = speeds(pdf)
    merged_inserts = {}
    for item in insert_items:
        known = merged_inserts.setdefault(item["code"], item)
        if known is not item:
            known["grades"] += [g for g in item["grades"] if g not in known["grades"]]
    insert_items = list(merged_inserts.values())
    # Grupy ISO gatunku bierzemy z tabel prędkości: tylko tam katalog mówi to jednoznacznie.
    groups = collections.defaultdict(set)
    for r in speed_rows:
        groups[r["grade"]].add(r["iso"])
    for item in insert_items:
        item["grades"] = [{"iso": iso, "grade": g} for g in item["grades"] for iso in sorted(groups.get(g, {"inne"}))]
    for name, collection in (("płytki", insert_items), ("oprawki", holder_items)):
        seen = collections.Counter(i["code"] for i in collection)
        print(name, len(collection), "powtórzone", sum(1 for n in seen.values() if n > 1),
              [k for k, n in seen.items() if n > 1][:10])
    print("rodziny płytek", dict(collections.Counter(i["code"].split()[0] for i in insert_items)))
    print("prędkości", len(speed_rows), sorted(groups))
    problems = a + b + c
    print("uwagi", len(problems), dict(collections.Counter(p[0] for p in problems)))
    for p in problems[:60]:
        print("  ", p)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"maker": "TaeguTec", "source": os.path.basename(pdf), "holders": holder_items, "inserts": insert_items},
                  f, ensure_ascii=False, indent=1)
    with open(speed_file, encoding="utf-8") as f:
        merged = json.load(f)
    merged["sources"]["TaeguTec"] = os.path.basename(pdf)
    merged["rows"] = [r for r in merged["rows"] if r["maker"] != "TaeguTec"] + speed_rows
    with open(speed_file, "w", encoding="utf-8") as f:
        json.dump(merged, f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(*sys.argv[1:4])

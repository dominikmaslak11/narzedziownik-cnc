#!/usr/bin/env python3
"""Części mocujące (śruby, klucze, podkładki, dociski) przypisane do oprawek i wierteł.

Użycie: python3 -I czesci.py PRODUCENT WYNIK.json KATALOG.pdf [KATALOG.pdf ...]
PRODUCENT: iscar, horn, akko, kennametal. Dla Akko i Kennametala potrzebny jest też mutool (tylko Akko).
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import collections
import html
import json
import re
import subprocess
import sys

Word = collections.namedtuple("Word", "x0 y0 x1 y1 text")
WORD = re.compile(r'<word xMin="([-\d.]+)" yMin="([-\d.]+)" xMax="([-\d.]+)" yMax="([-\d.]+)">([^<]*)</word>')


def pages(pdf):
    """Kolejne strony jako listy słów z położeniem."""
    process = subprocess.Popen(["pdftotext", "-bbox", pdf, "-"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    words, number = [], 0
    for raw in process.stdout:
        line = raw.decode("utf-8", "replace")
        if "<page " in line:
            number += 1
            words = []
        elif "</page>" in line:
            yield number, words
        else:
            m = WORD.search(line)
            if m:
                text = html.unescape(m[5]).replace("​", "").strip()
                if text:
                    words.append(Word(*map(float, m.groups()[:4]), text))
    process.wait()


def lines(words, tolerance=2.8):
    result = []
    for w in sorted(words, key=lambda w: ((w.y0 + w.y1) / 2, w.x0)):
        centre = (w.y0 + w.y1) / 2
        if result and abs(centre - result[-1][0]) <= tolerance:
            result[-1][1].append(w)
        else:
            result.append((centre, [w]))
    return [(c, sorted(ws, key=lambda w: w.x0)) for c, ws in result]


def cells(row, gap=6.0):
    """Łączy sąsiednie słowa w komórki; większy odstęp to granica kolumn."""
    out = []
    for w in row:
        if out and w.x0 - out[-1].x1 <= gap:
            last = out[-1]
            out[-1] = Word(last.x0, last.y0, w.x1, last.y1, f"{last.text} {w.text}")
        else:
            out.append(w)
    return out


def sides(code):
    """„PCBNR/L 3232” albo „ADKT-K-R/L-2525” to dwa narzędzia: prawe i lewe."""
    if "R/L" in code:
        return [code.replace("R/L", "R", 1), code.replace("R/L", "L", 1)]
    return [code]


# ---------------------------------------------------------------- Iscar

FOOTNOTE = re.compile(r"\s*\((?:\d{1,2}|[a-z])\)|\*+$")


def iscar_role(code):
    """Tabele Iscara mają zamiast nazw kolumn rysunki; nazywamy tylko to, co wynika z oznaczenia."""
    if code.startswith("SR "):
        return "Śruba"
    if re.match(r"^(T-\d|HW |BLD )", code):
        return "Klucz / grot"
    return "Część"


def iscar_page(words, number):
    found = []
    heads = [w for w in words if w.text == "Spare"
             and any(p.text == "Parts" and abs(p.y0 - w.y0) < 2 and 0 < p.x0 - w.x1 < 8 for p in words)]
    for head in heads:
        labels = [w for w in words if w.text == "Designation" and 0 < w.y0 - head.y0 < 40 and abs(w.x0 - head.x0) < 30]
        if not labels:
            continue
        label = min(labels, key=lambda w: w.y0)
        below = [w for w in words if w.y0 > label.y1 - 1 and w.x0 >= label.x0 - 6]
        previous = label.y1
        for centre, row in lines(below):
            if centre - previous > 16:
                break
            parts = cells(row)
            tool = parts[0].text
            if parts[0].x0 > label.x0 + 12 or not re.search(r"\d", tool) or tool.startswith(("•", "(", "*")):
                break
            previous = centre
            codes = []
            for cell in parts[1:]:
                code = FOOTNOTE.sub("", cell.text).strip(" •")
                if code and code != "-" and re.search(r"\d", code) and len(code) <= 40:
                    codes.append([iscar_role(code), code])
            if codes:
                for name in sides(FOOTNOTE.sub("", tool).strip()):
                    found.append({"tool": name, "page": number, "parts": codes, "y": round(centre, 1)})
    return found, []


# ---------------------------------------------------------------- Horn

HORN_ROLES = [
    (r"verschlussschraube|screw plug", "Korek gwintowany"), (r"torx.*(wrench|schl)", "Klucz TORX PLUS"),
    (r"spannelement|clamping element", "Element mocujący"), (r"klemmkeil|spannkeil|clamping wedge", "Klin mocujący"),
    (r"spannschraube|clamping screw|clamp screw", "Śruba mocująca"), (r"d(ü|ue)se|nozzle", "Dysza chłodziwa"),
    (r"k(ü|ue)hlmittel|coolant", "Doprowadzenie chłodziwa"), (r"clamping nut|spannmutter", "Nakrętka mocująca"),
    (r"paketschraube", "Śruba pakietowa"), (r"o-ring|seal|dichtung", "Uszczelnienie"),
    (r"wrench|key|schl(ü|ue)ssel", "Klucz"), (r"screw|schraube", "Śruba"),
]
HORN_CODE = re.compile(r"^(?:R/L|[A-Z]{0,6})[A-Z0-9]*\d[A-Z0-9]*\.[A-Z0-9./]+$")


def translate(title, table):
    for pattern, polish in table:
        if re.search(pattern, title, re.I):
            return polish
    return title.strip() or "Część"


def horn_pattern(text):
    """„B105...” albo „H117...20/26” jako wyrażenie; dwie lub więcej kropek to dowolny fragment,
    a „20/26” po kropkach to jedna z dwóch końcówek."""
    text = text.replace(" ", "")
    ending = re.search(r"(\.{2,}|…)(\d+(?:/\d+)*)$", text)
    body = text[:ending.start()] if ending else text
    pieces = re.split(r"(\.{2,}|…|R/L)", body)
    out = "".join(".*" if re.fullmatch(r"\.{2,}|…", p) else "[RL]" if p == "R/L" else re.escape(p) for p in pieces)
    if ending:
        # Końcówka jest ostatnią liczbą cechy; po niej mogą stać już tylko litery, np. „.IK”.
        out += r".*\.(?:" + ending[2].replace("/", "|") + r")(?:\.[A-Z]+)*$"
    else:
        out += r"(?:\..*)?$"
    return re.compile(out), len(re.sub(r"\.{2,}|…|R/L|/\d+", "", text))


def horn_page(words, number):
    rows = lines(words)
    starts = [i for i, (_, r) in enumerate(rows) if re.search(r"\bSpare Parts\b", " ".join(w.text for w in r))]
    if not starts:
        return [], []
    top = rows[starts[0]][0]
    holders = []
    for centre, row in rows:
        if centre >= top:
            break
        first = cells(row, 4.0)[0].text.replace(" ", "")
        if HORN_CODE.match(first) and ".." not in first:
            holders.append((first, centre))
    patterns, problems = [], []
    for start in starts:
        header = None
        for centre, row in rows[start + 1:start + 14]:
            parts = cells(row, 5.0)
            text = " ".join(c.text for c in parts)
            if header is None:
                if re.search(r"Wrench|Screw|Clamping|Nozzle|element", text):
                    header = parts
                continue
            if re.search(r"Klemmhalter|schraube|Schlüssel|Spann|düse", text):
                continue
            first = parts[0].text
            if not re.search(r"\d", first) or "." not in first or abs(parts[0].x0 - header[0].x0) > 25:
                if re.search(r"Toolholder|Boring|Holder", text):
                    continue
                break
            codes = []
            for cell in parts[1:]:
                column = min(header[1:], key=lambda h: abs(h.x0 - cell.x0), default=None)
                if column is not None and re.search(r"\d", cell.text):
                    codes.append([translate(column.text, HORN_ROLES), cell.text])
            if codes:
                patterns.append((first, codes))
    found = []
    for code, centre in holders:
        matching = [(horn_pattern(p)[1], codes) for p, codes in patterns if horn_pattern(p)[0].match(code)]
        if matching:
            best = max(matching, key=lambda m: m[0])[1]
            for name in sides(code):
                found.append({"tool": name, "page": number, "parts": best, "y": round(centre, 1)})
        elif patterns:
            problems.append(("oprawka bez pasującego wiersza części", code, number))
    if patterns and not holders:
        problems.append(("tabela części bez oprawek na stronie", [p for p, _ in patterns], number))
    return found, problems


# ---------------------------------------------------------------- Akko

AKKO_ROLES = [
    (r"torx\s*key", "Klucz Torx"), (r"allen\s*key", "Klucz imbusowy"), (r"stamp", "Podkładka"),
    (r"adjust|einstellschraube", "Śruba regulacyjna"), (r"clamp\w*\s*screw", "Śruba mocująca"), (r"\bshim\b", "Podkładka pod płytkę"), (r"\bclamp\b", "Docisk"),
    (r"screw", "Śruba"), (r"\bkey\b|wrench", "Klucz"), (r"\bpin\b", "Kołek"), (r"spring", "Sprężyna"),
]
AKKO_INSERT = re.compile(r"\binsert\b", re.I)


def drawing(pdf, page):
    """Linie tabeli z warstwy wektorowej: poziome separatory scalonych komórek i pionowe granice kolumn."""
    xml = subprocess.run(["mutool", "draw", "-F", "trace", pdf, str(page)], capture_output=True).stdout.decode("utf-8", "replace")
    horizontal, vertical = [], []
    for m in re.finditer(r"<stroke_path([^>]*)>(.*?)</stroke_path>", xml, re.S):
        t = list(map(float, re.search(r'transform="([^"]+)"', m[1])[1].split()))
        points = [(t[0] * float(a) + t[2] * float(b) + t[4], t[1] * float(a) + t[3] * float(b) + t[5])
                  for a, b in re.findall(r'<(?:moveto|lineto) x="([-\d.]+)" y="([-\d.]+)"', m[2])]
        if len(points) != 2:
            continue
        (x0, y0), (x1, y1) = points
        if abs(y1 - y0) < .4 and abs(x1 - x0) > 15:
            horizontal.append(((y0 + y1) / 2, min(x0, x1), max(x0, x1)))
        elif abs(x1 - x0) < .4 and abs(y1 - y0) > 40:
            vertical.append(((x0 + x1) / 2, min(y0, y1), max(y0, y1)))
    return horizontal, vertical


def akko_page(pdf, words, number):
    heads = sorted((w for w in words if w.text == "Spare"), key=lambda w: w.y0)
    if not heads:
        return akko_outlined(pdf, words, number), []
    horizontal, vertical = drawing(pdf, number)
    found, problems = [], []
    for index, head in enumerate(heads):
        columns = [v for v in vertical if v[1] < head.y0 + 80 and v[2] > head.y0 + 60]
        if not columns:
            problems.append(("brak linii tabeli", number))
            continue
        bottom = max(v[2] for v in columns if v[1] < head.y0 + 80)
        xs = sorted({round(v[0], 1) for v in columns if v[2] <= bottom + 1})
        if len(xs) < 2:
            problems.append(("za mało kolumn", number))
            continue
        # Koniec nagłówka: najniższa linia biegnąca przez ostatnie kolumny w górnej części tabeli.
        header_lines = [y for y, a, b in horizontal if head.y0 + 55 < y < head.y0 + 95 and b > xs[-1] - 5]
        if not header_lines:
            problems.append(("brak końca nagłówka", number))
            continue
        start = min(header_lines)
        right = max(b for y, a, b in horizontal if abs(y - start) < 1)
        edges = xs + [right] if right > xs[-1] + 10 else xs
        # Niektóre granice kolumn nie mają długiej linii; zdradzają je końce odcinków linii pod nagłówkiem.
        for y, a, b in horizontal:
            if abs(y - start) < 1:
                edges += [x for x in (a, b) if edges[0] < x < edges[-1] and all(abs(x - e) > 3 for e in edges)]
        edges = sorted(edges)
        titled = []
        for a, b in zip(edges, edges[1:]):
            title = " ".join(w.text for w in sorted(words, key=lambda w: (round(w.y0), w.x0))
                             if a - 2 <= (w.x0 + w.x1) / 2 <= b and head.y0 - 22 < w.y0 < start)
            titled.append((a, b, title))
        part_columns = [(a, b, translate(t, AKKO_ROLES)) for a, b, t in titled
                        if any(re.search(p, t, re.I) for p, _ in AKKO_ROLES) and not AKKO_INSERT.search(t)
                        and a >= xs[0]]
        insert_columns = [(a, b, "Płytka") for a, b, t in titled if AKKO_INSERT.search(t) and not re.search("screw", t, re.I)]
        code_right = xs[0]
        # Wiersze: kody w pierwszej kolumnie, czyli po lewej od pierwszej pionowej linii.
        rows = []
        for centre, row in lines([w for w in words if start - 1 < (w.y0 + w.y1) / 2 < bottom + 2
                                  and code_right - 150 < w.x0 and w.x1 <= code_right + 2]):
            code = " ".join(w.text for w in row)
            if re.search(r"\d", code) and re.match(r"^[A-ZİÖÜŞÇĞ]{2,}", code):
                rows.append((centre, code))
        if not rows or not part_columns:
            problems.append(("tabela bez wierszy albo kolumn części", number, [t for *_, t in titled]))
            continue

        def cell(a, b, centre):
            middle = (a + b) / 2
            cuts = sorted(y for y, x0, x1 in horizontal if x0 - 1 <= middle <= x1 + 1 and start < y < bottom - 1)
            low = max([start] + [y for y in cuts if y <= centre])
            high = min([bottom] + [y for y in cuts if y > centre])
            inside = [w for w in words if a - 1 <= (w.x0 + w.x1) / 2 <= b and low < (w.y0 + w.y1) / 2 < high]
            return " / ".join(" ".join(w.text for w in r) for _, r in lines(inside))

        for centre, code in rows:
            parts = []
            for a, b, role in part_columns:
                value = cell(a, b, centre)
                if value and value != "-" and re.search(r"\d", value):
                    # Klucz Torx bywa wpisany w kolumnie imbusów; rozstrzyga oznaczenie.
                    parts.append(["Klucz Torx" if role.startswith("Klucz") and re.search(r"-T\d", value) else role, value])
            if not parts:
                continue
            # Wiertło bez śruby w tabeli: lepiej to powiedzieć, niż pokazać sam klucz.
            if code.startswith("ATUM") and not any(r == "Śruba" for r, _ in parts):
                parts.insert(0, ["Śruba", f"nie podana przy tym wierszu – sprawdź katalog, str. {number}"])
            insert = cell(insert_columns[0][0], insert_columns[0][1], centre) if insert_columns else ""
            for name in sides(code):
                item = {"tool": name, "page": number, "parts": parts, "y": round(centre, 1)}
                if insert:
                    item["insert"] = insert
                found.append(item)
    return found, problems


def akko_outlined(pdf, words, number):
    """Strona wierteł ATUM, na której nagłówki są rysunkiem, nie tekstem. Układ kolumn jak na
    pozostałych stronach: płytka, śruba, klucz jako trzy ostatnie kolumny."""
    rows = [(c, " ".join(w.text for w in r)) for c, r in lines([w for w in words if w.x0 < 150])]
    rows = [(c, t[t.index("ATUM"):]) for c, t in rows if re.match(r"ATUM \d", t)]
    if not rows:
        return []
    horizontal, vertical = drawing(pdf, number)
    columns = [v for v in vertical if v[1] < rows[0][0] < v[2]]
    xs = sorted({round(v[0], 1) for v in columns})
    bottom = max(v[2] for v in columns)
    start = max(y for y, a, b in horizontal if y < rows[0][0] - 3 and b > xs[-1] - 5)
    right = max(b for y, a, b in horizontal if abs(y - start) < 1)
    insert, screw, key = list(zip(xs, xs[1:] + [right]))[-3:] if right > xs[-1] + 10 else list(zip(xs, xs[1:]))[-3:]

    def cell(column, centre):
        middle = sum(column) / 2
        cuts = [y for y, a, b in horizontal if a - 1 <= middle <= b + 1 and start + 1 < y < bottom - 1]
        low = max([start] + [y for y in cuts if y <= centre])
        high = min([bottom] + [y for y in cuts if y > centre])
        return " ".join(w.text for w in words
                        if column[0] - 1 <= (w.x0 + w.x1) / 2 <= column[1] and low < (w.y0 + w.y1) / 2 < high)

    found = []
    for centre, text in rows:
        code = re.match(r"ATUM [\d.]+XD\d (?:WCM|SP)\.* \d\d(?:T3|\d\d)\d\d(?:-\d+)?", text)
        parts = [[role, value] for role, value in (("Śruba", cell(screw, centre)), ("Klucz Torx", cell(key, centre))) if value]
        if code and parts:
            found.append({"tool": code[0], "page": number, "parts": parts, "insert": cell(insert, centre), "y": round(centre, 1)})
    return found


# ---------------------------------------------------------------- Kennametal

KENNAMETAL_ROLES = [
    (r"^shim\s*screw", "Śruba podkładki"), (r"^shim\s*pin", "Kołek podkładki"), (r"^shim", "Podkładka"),
    (r"^lock\s*pin", "Kołek blokujący"), (r"^punch", "Wybijak"), (r"^lever\s*screw", "Śruba dźwigni"),
    (r"lever", "Dźwignia"), (r"^clamp\s*screw", "Śruba docisku"), (r"^clamp\s*assembly", "Zespół docisku"),
    (r"^clamp", "Docisk"), (r"^insert\s*screw", "Śruba płytki"), (r"torx", "Klucz Torx"), (r"^hex", "Klucz imbusowy"),
    (r"wrench|^key", "Klucz"), (r"screw", "Śruba"), (r"nozzle", "Dysza chłodziwa"), (r"chip\s*breaker", "Łamacz wióra"),
    (r"\bpin\b", "Kołek"), (r"spring", "Sprężyna"), (r"seat", "Gniazdo"),
    (r"thrust\s*plate", "Płytka dociskowa"), (r"^nest", "Podkładka (gniazdo)"), (r"washer", "Podkładka okrągła"),
]
ORDER = re.compile(r"^\d{7}$")


def kennametal_page(words, number):
    found, problems = [], []
    heads = [w for w in words if w.text == "order"
             and any(n.text == "number" and 0 < n.y0 - w.y0 < 14 and abs(n.x0 - w.x0) < 12 for n in words)]
    middle = 600
    for head in sorted(heads, key=lambda w: (w.x0 > middle, w.y0)):
        same_side = [h for h in heads if (h.x0 > head.x0 - 60) and (h.x0 < head.x0 + 60) and h.y0 > head.y0 + 5]
        bottom = min([h.y0 - 20 for h in same_side], default=800)
        other = [h.x0 for h in heads if h.x0 > head.x0 + 150 and abs(h.y0 - head.y0) < 250]
        right = min(other, default=head.x0 + 600) - 8
        area = [w for w in words if head.x0 - 12 <= w.x0 < right and head.y0 - 12 <= w.y0 < bottom]
        order_rows = [(c, r) for c, r in lines(area, 2.0) if r and ORDER.match(r[0].text)]
        if not order_rows:
            continue
        first = order_rows[0][0]
        # Najpierw słowa w jednej linii („lock pin”), potem linie stojące jedna nad drugą.
        header_words = sorted((c for _, r in lines([w for w in area if w.y1 < first - 3 and w.text not in ("hand", "right", "left")], 2.0)
                               for c in cells(r, 2.6)), key=lambda w: (w.x0 + w.x1))
        # Słowa nagłówka stojące jedno nad drugim tworzą nazwę kolumny.
        groups = []
        for w in header_words:
            for g in groups:
                if w.x0 < g[1] - 0.5 and w.x1 > g[0] + 0.5:
                    g[0], g[1] = min(g[0], w.x0), max(g[1], w.x1)
                    g[2].append(w)
                    break
            else:
                groups.append([w.x0, w.x1, [w]])
        columns = [((a + b) / 2, " ".join(w.text for w in sorted(ws, key=lambda w: (round(w.y0), w.x0)))) for a, b, ws in groups]
        gage = [c for c, name in columns if "insert" in name and "screw" not in name and "gage" in name]
        if not gage:
            continue
        for centre, row in order_rows:
            values = collections.defaultdict(list)
            for cell in cells(row[1:], 2.6):
                x = (cell.x0 + cell.x1) / 2
                values[min(range(len(columns)), key=lambda i: abs(columns[i][0] - x))].append(cell.text)
            code = next((" ".join(v) for i, v in sorted(values.items()) if "catalogue" in columns[i][1]), "")
            if not re.match(r"^[A-Z0-9][A-Z0-9.\-/ ]{4,}$", code):
                continue
            parts, previous, insert = [], "", ""
            for i, (x, name) in enumerate(columns):
                value = " ".join(values.get(i, []))
                if abs(x - gage[0]) < 1:
                    insert = value
                if x <= gage[0] + 5 or not value or value in ("-", "—") or name.strip() in ("kg", "lbs"):
                    continue
                role = translate(name, KENNAMETAL_ROLES)
                if role.startswith("Klucz") and previous:
                    role = f"{role} ({previous.lower()})"
                elif not role.startswith("Klucz"):
                    previous = role
                if role == name:
                    problems.append(("nieznana kolumna", name, number))
                parts.append([role if role.isprintable() else "Część", value])
            if parts:
                item = {"tool": code, "order": row[0].text, "page": number, "parts": parts, "y": round(centre, 1)}
                if insert:
                    item["insert"] = insert
                found.append(item)
    return found, problems


def kennametal_fix(items):
    """Katalog bywa błędnie podpisany (np. docisk w kolumnie „clamp screw”). Rolę części ustalamy
    według tego, jak ta sama cecha jest podpisana w większości tabel; rozmiar klucza po jednostce."""
    votes = collections.defaultdict(collections.Counter)
    for item in items:
        for role, code in item["parts"]:
            if not role.startswith("Klucz"):
                votes[code][role] += 1
    changes = collections.Counter()
    for item in items:
        for part in item["parts"]:
            role, code = part
            if role.startswith("Klucz"):
                target = role.partition(" (")[2]
                kind = "Klucz imbusowy" if "mm" in code else "Klucz Torx" if re.search(r"IP|^T\d", code) else role.partition(" (")[0]
                part[0] = kind + (" (" + target if target else "")
                continue
            best, count = votes[code].most_common(1)[0]
            # Cechy „CM…” to dociski; remis w katalogu rozstrzyga ta zasada.
            if code.startswith("CM") and votes[code]["Docisk"]:
                best, count = "Docisk", sum(votes[code].values())
            if best != role and count >= .7 * sum(votes[code].values()):
                changes[(code, role, best)] += 1
                part[0] = best
    unique, seen = [], set()
    for item in items:
        key = (item["tool"], json.dumps(item["parts"], ensure_ascii=False))
        if key not in seen:
            seen.add(key)
            unique.append(item)
    return unique, changes


MAKERS = {"iscar": "Iscar", "horn": "Horn", "akko": "Akko", "kennametal": "Kennametal"}


def main(maker, out, *pdfs):
    items, problems, seen = [], [], set()
    for pdf in pdfs:
        name = pdf.rsplit("/", 1)[-1]
        for number, words in pages(pdf):
            if maker == "iscar":
                found, wrong = iscar_page(words, number)
            elif maker == "horn":
                found, wrong = horn_page(words, number)
            elif maker == "akko":
                found, wrong = akko_page(pdf, words, number)
            else:
                found, wrong = kennametal_page(words, number)
            for item in found:
                key = (item["tool"], json.dumps(item["parts"], ensure_ascii=False))
                if key not in seen:
                    seen.add(key)
                    items.append({**item, "catalog": name})
            problems += [(name, *p) for p in wrong]
    if maker == "kennametal":
        items, changes = kennametal_fix(items)
        print("role poprawione według większości tabel:", dict(changes))
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "parts", "maker": MAKERS[maker], "source": f"{MAKERS[maker]} – części mocujące", "items": items},
                  f, ensure_ascii=False, indent=1)
    tools = collections.Counter(i["tool"] for i in items)
    roles = collections.Counter(r for i in items for r, _ in i["parts"])
    print("wpisy:", len(items), " narzędzia:", len(tools), " z kilkoma różnymi zestawami:", sum(n > 1 for n in tools.values()))
    print("rodzaje:", dict(roles.most_common(25)))
    print("uwagi:", len(problems), dict(collections.Counter(p[1] for p in problems)))
    for p in problems[:12]:
        print("  ", str(p)[:220])


if __name__ == "__main__":
    main(*sys.argv[1:])

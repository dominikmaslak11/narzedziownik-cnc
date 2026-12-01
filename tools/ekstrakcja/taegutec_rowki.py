#!/usr/bin/env python3
"""Płytki, listwy i oprawki TaeguTec do rowków i odcinania (katalog Parting & Grooving).

Użycie: python3 -I taegutec_rowki.py KATALOG.pdf WYNIK.json
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import collections
import json
import os
import re
import subprocess
import sys

# Tryb -I nie dodaje katalogu skryptu, a stamtąd bierzemy nazwy materiałów.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

# Numery stron zależą od wydania katalogu; rozpoznajemy je po liczbie stron pliku.
EDITIONS = {
    166: (range(108, 124), [*range(30, 35), *range(36, 44), *range(47, 50), 58, 59, 60, *range(62, 84)],
          ((161,), (162, 163), (164, 165))),
    208: (range(134, 156), [*range(34, 38), *range(40, 51), *range(54, 57), 66, 67, 76, 78, 79, 80, *range(82, 103)],
          ((203,), (204, 205), (206, 207))),
}
OPERATIONS = (("parting", "Odcinanie"), ("grooving", "Rowki i toczenie"), ("face", "Rowki czołowe i wewnętrzne"))
GRADE = re.compile(r"^(?:CT|TT|KP|TB|TD|KB)\d{3,4}$|^K10$")
RANGE = re.compile(r"^(\d+(?:\.\d+)?)-{1,2}(\d+(?:\.\d+)?)$")
DOT = ""
SEAT = r"\d{1,2}(?:\.\d)?"

Word = collections.namedtuple("Word", "left top right bottom text")


def words(pdf, page):
    xml = subprocess.run(["pdftotext", "-bbox", "-f", str(page), "-l", str(page), pdf, "-"],
                         capture_output=True, check=True).stdout.decode("utf-8", "replace")
    result = []
    for a, b, c, d, t in re.findall(
            r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">([^<]*)</word>', xml):
        word = Word(float(a), float(b), float(c), float(d), t.replace("&amp;", "&"))
        # Sąsiednie kropki dostępności gatunków bywają sklejone w jedno „słowo”; rozdzielamy je.
        if len(word.text) > 1 and set(word.text) == {DOT}:
            step = (word.right - word.left) / len(word.text)
            result += [Word(word.left + i * step, word.top, word.left + (i + 1) * step, word.bottom, DOT)
                       for i in range(len(word.text))]
        else:
            result.append(word)
    return result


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


def width_of(code):
    m = re.match(r"(\d+(?:\.\d+)?)", code)
    return float(m[1]) if m else None


def size_table(found, end):
    """Tabelka wymiarów w prawym górnym rogu sekcji: etykieta rozmiaru i wartości pod nazwami kolumn."""
    cw = next((w for w in found if w.text == "CW" and w.top < end), None)
    if cw is None:
        return []
    names = {"CW", "RE", "BW", "INSL", "PSIR", "PSIRR/L", "CDX"}
    heads = [w for w in found if w.text in names and abs(w.top - cw.top) < 5 and w.left >= cw.left]
    table = []
    for y, row in rows([w for w in found if cw.top + 5 < w.top < end - 4 and w.left > cw.left - 90]):
        label = " ".join(w.text for w in row if cx(w) < cw.left - 3)
        values = {}
        for w in row:
            if cx(w) >= cw.left - 3:
                head = min(heads, key=lambda h: abs(cx(h) - cx(w)))
                if abs(cx(head) - cx(w)) < 18:
                    values["PSIR" if head.text.startswith("PSIR") else head.text] = w.text
        if label and values:
            table.append((label, values))
    return table


def dimensions_for(code, table):
    """Tylko gdy dokładnie jeden wiersz tabelki odpowiada płytce; inaczej nic nie przypisujemy."""
    width = width_of(code)
    sided = "RS" in code or "LS" in code
    found = [values for label, values in table
             if "/ " not in label and width_of(label) == width and ("RS" in label) == sided
             and ("E-" not in code or label.split()[0] == code.split()[0])]
    return found[0] if len(found) == 1 else {}


def sections(found):
    """Na jednej stronie bywają dwie rodziny płytek; każda zaczyna się dużym tytułem przy lewej krawędzi."""
    heads = sorted((w for w in found if w.bottom - w.top > 17 and w.left < 60 and re.match(r"T[A-Z]|SF", w.text)),
                   key=lambda w: w.top)
    for index, head in enumerate(heads):
        end = heads[index + 1].top if index + 1 < len(heads) else 520
        yield head.text, [w for w in found if head.top - 1 <= w.top < end - 1], end


def operations(use):
    """Tabele prędkości: odcinanie, rowki i toczenie zewnętrzne, rowki czołowe i wewnętrzne."""
    text = use.lower()
    if "internal" in text:
        return ["face"]
    found = [name for name, wanted in (("parting", "parting"), ("face", "face groov")) if wanted in text]
    # Samo „face grooving” nie oznacza rowków zewnętrznych.
    if re.search(r"(?<!face )(?<!deep )grooving|deep grooving|turning|machining", text):
        found.insert(1 if "parting" in found else 0, "grooving")
    return found


def inserts(pdf, insert_pages):
    items, problems = [], []
    for page in insert_pages:
        for heading, found, end in sections(words(pdf, page)):
            seats = [w for w in found if w.text == "seat"]
            if not seats:
                problems.append(("sekcja bez tabeli", page, heading))
                continue
            seat_head = seats[0]
            heads = {w.text: cx(w) for w in found
                     if GRADE.match(w.text) and seat_head.top - 25 < w.top < seat_head.bottom + 30}
            sizes = size_table(found, seat_head.top - 4)
            seat_x = cx(seat_head)
            prefix = heading.split("/")[0]
            title_word = next(w for w in found if w.text == heading and w.left < 60)
            # Podtytuł mówi, do czego służy płytka; z niego bierzemy rodzaje operacji.
            use = " ".join(w.text for w in sorted((w for w in found if title_word.bottom - 3 < w.top < title_word.bottom + 14
                                                   and w.left < seat_x + 150), key=lambda w: w.left))
            for y, row in rows([w for w in found if w.top > seat_head.bottom + 6]):
                seat = [w for w in row if abs(cx(w) - seat_x) < 12 and re.fullmatch(SEAT, w.text)]
                if len(seat) != 1:
                    continue
                name = [w.text for w in row if w.right < seat[0].left - 2 and w.left > 40]
                ranges = [(cx(w), RANGE.match(w.text)) for w in row if cx(w) > seat_x + 10 and RANGE.match(w.text)]
                if name and re.fullmatch(r"[A-Z]{2,5}", name[0]):
                    prefix, name = name[0], name[1:]
                if not name or not ranges:
                    problems.append(("wiersz płytki", page, " ".join(w.text for w in row)))
                    continue
                code = " ".join(name)
                grades = [min(heads, key=lambda g: abs(heads[g] - cx(w))) for w in row
                          if w.text == DOT and cx(w) > seat_x + 10]
                values = [[float(m[1]), float(m[2])] for _, m in sorted(ranges, key=lambda r: r[0])]
                item = {"code": f"{prefix} {code}", "family": prefix, "page": page, "use": use, "operations": operations(use), "seat": seat[0].text,
                        "width": width_of(code), "grades": grades, "dims": dimensions_for(code, sizes)}
                if len(values) == 1:
                    item["feed"] = values[0]
                elif len(values) == 3:
                    item["ap"], item["turnFeed"], item["feed"] = values
                elif len(values) == 2:
                    item["ap"], item["turnFeed"] = values
                else:
                    problems.append(("liczba zakresów", page, code, values))
                    continue
                items.append(item)
    return items, problems


def families(text):
    """„TDC / J / UF” → TDC, TDJ, TDUF: skrót dopisuje się do dwóch pierwszych liter ostatniej pełnej nazwy."""
    result = []
    for line in text:
        # Płytki z PCD i CBN są wypisane osobno: „TSA(PCD): strona”. Innych dopisków w nawiasach nie obcinamy,
        # bo „TDT(Full R)” oznacza tylko część płytek tej rodziny.
        line = re.sub(r"\((?:PCD|CBN)\).*", "", line)
        # Przed nazwą bywa liczba z ostatniej kolumny wymiarów.
        parts = [p.split()[-1] for p in line.split("/") if p.strip()]
        base = ""
        for part in parts:
            if not re.fullmatch(r"[A-Z]{1,5}", part):
                continue
            if part.startswith(("TD", "TS", "SF")) and len(part) >= 3:
                base = part
                result.append(part)
            elif base:
                result.append(base[:2] + part)
    return sorted(set(result))


def holders(pdf, insert_items, holder_pages):
    items, problems = [], []
    for page in holder_pages:
        # Dwie tabele na stronie (np. TGTB i TGTB-TB) mają różne kolumny, więc czytamy je osobno.
        for heading, found, limit in sections(words(pdf, page)):
            seats = [w for w in found if w.text == "seat"]
            if not seats:
                continue
            seat_head = seats[0]
            heads_y = seat_head.top - 5
            insert_heads = [w for w in found if w.text == "Insert" and abs(w.top - heads_y) < 14 and w.left > seat_head.right]
            if not insert_heads:
                problems.append(("brak kolumny płytek", page))
                continue
            insert_x = max(w.left for w in insert_heads)
            size = min((w for w in found if w.text == "size" and abs(cx(w) - cx(seat_head)) < 15 and w.top > seat_head.top),
                       key=lambda w: w.top, default=seat_head)
            # Nazwy kolumn stoją w wierszu „seat” albo „size”; liczby to już dane.
            dims = [w for w in found if seat_head.top - 4 < w.top < size.top + 4 and re.match(r"[A-Z]", w.text)
                    and seat_head.right + 12 < w.left < insert_x - 4]
            dims = sorted({round(w.left): w for w in dims}.values(), key=lambda w: w.left)
            first = size.bottom - 3  # pierwszy wiersz tabeli lekko zachodzi na nagłówek
            end = min((w.top for w in found if w.text == "Spare" and w.top > seat_head.bottom), default=limit)
            body = [w for w in found if first < w.top < end - 4]
            listed = [" ".join(w.text for w in r) for _, r in rows([w for w in body if w.left > insert_x - 25])]
            allowed = families(listed)
            if not allowed and not any(re.search(r"TD|TS|SF", line) for line in listed):
                # Zamiast nazw bywa sam odnośnik do stron z płytkami.
                pages = {int(n) for line in listed for n in re.findall(r"B(1[0-5]\d)", line)}
                allowed = sorted({i["family"] for i in insert_items if i["page"] in pages})
            # Przedrostek z tytułu strony; wiersze tabeli mogą go zmieniać (np. TGBR i TGBL).
            prefix = heading
            seat_x = cx(seat_head)
            before = len(items)
            for y, row in rows(body):
                # Jedna oprawka może przyjmować kilka gniazd, np. „2, 3, 4”.
                seat = [w for w in row if abs(cx(w) - seat_x) < 20 and re.fullmatch(SEAT + r"[,＊*]?", w.text)]
                name = [re.sub(r"\(\d\)", "", w.text) for w in row if seat and w.right < seat[0].left - 1 and w.left > 15]
                name = [n for n in name if n and not re.fullmatch(r"[•＊*]+", n)]
                if not seat or not name:
                    continue
                # Początek oznaczenia bywa z dwóch słów, np. „QE1 TTER”; kolejne wiersze go dziedziczą.
                lead = []
                while len(name) > 1 and re.fullmatch(r"QE\d[A-Z]?|[A-Z][A-Z/-]*", name[0]):
                    lead.append(name.pop(0))
                if lead:
                    prefix = " ".join(lead)
                values = []
                for w in row:
                    if w.left > seat[-1].right + 3 and cx(w) < insert_x - 8:
                        head = min(dims, key=lambda h: abs(cx(h) - cx(w)), default=None)
                        if head is not None and abs(cx(head) - cx(w)) < 16 and head.text != "Fig." and re.match(r"[\d.]+", w.text):
                            values.append([head.text, re.sub(r"\(\d\)", "", w.text)])
                if not prefix or not values:
                    problems.append(("wiersz oprawki", page, " ".join(w.text for w in row)))
                    continue
                items.append({"code": f"{prefix} {' '.join(name)}", "family": prefix, "page": page,
                              "seat": ",".join(re.match(SEAT, w.text)[0] for w in seat), "dims": values, "inserts": allowed})
            if len(items) == before:
                problems.append(("strona bez oprawek", page))
            elif not allowed:
                problems.append(("brak listy płytek", page, listed))
    return items, problems


def speeds(pdf, speed_pages):
    from wiercenie import ISO, NAMES
    result, problems = [], []
    for (operation, label), pages in zip(OPERATIONS, speed_pages):
        materials = {number: {} for number in NAMES}
        anchors = []
        for page in pages:
            found = words(pdf, page)
            heads = {w.text: cx(w) for w in found if GRADE.match(w.text) and w.top < 140}
            columns = collections.defaultdict(list)
            for w in found:
                if w.top > 90 and w.text.isdigit() and 1 <= int(w.text) <= 41:
                    columns[round(cx(w) / 6)].append((cy(w), int(w.text)))
            numbered = [c for c in columns.values() if [n for _, n in sorted(c)] == list(range(1, 42))]
            if numbered:
                anchors = numbered[0]
            elif page == pages[0]:
                raise SystemExit(f"strona {page}: nie widzę numerów materiałów 1–41")
            # Druga strona rozkładówki nie ma numerów: wiersze leżą na tej samej wysokości.
            for w in found:
                m = RANGE.match(w.text)
                if not m or not heads or cy(w) < min(a[0] for a in anchors) - 4:
                    continue
                grade = min(heads, key=lambda g: abs(heads[g] - cx(w)))
                if abs(heads[grade] - cx(w)) > 20:
                    continue
                y, number = min(anchors, key=lambda a: abs(a[0] - cy(w)))
                if abs(y - cy(w)) > 5:
                    problems.append(("prędkość poza wierszem", page, w.text))
                    continue
                low, high = float(m[1]), float(m[2])
                # W TT7220/8020 nagłówek ma dwa gatunki w jednej kolumnie.
                names = ["TT7220", "TT8020"] if grade in ("TT7220", "TT8020") else [grade]
                if low >= high:
                    problems.append(("zła prędkość", page, number, w.text))
                    continue
                for name in names:
                    materials[number][name] = [low, high]
        result.append({"operation": operation, "label": label, "pages": list(pages),
                       "materials": [{"no": n, "iso": ISO[n], "name": NAMES[n], "vc": v}
                                     for n, v in materials.items() if v]})
    return result, problems


def main(pdf, out):
    info = subprocess.run(["pdfinfo", pdf], capture_output=True, check=True).stdout.decode("utf-8", "replace")
    count = int(re.search(r"^Pages:\s+(\d+)", info, re.M)[1])
    # Plik bywa o stronę dłuższy (pusta okładka).
    edition = next((EDITIONS[n] for n in (count, count - 1) if n in EDITIONS), None)
    if edition is None:
        raise SystemExit(f"nieznane wydanie katalogu: {count} stron")
    insert_pages, holder_pages, speed_pages = edition
    insert_items, a = inserts(pdf, insert_pages)
    holder_items, b = holders(pdf, insert_items, holder_pages)
    speed_tables, c = speeds(pdf, speed_pages)
    print("płytki:", len(insert_items), dict(collections.Counter(i["family"] for i in insert_items)))
    print("oprawki i listwy:", len(holder_items), dict(collections.Counter(h["family"] for h in holder_items)))
    for t in speed_tables:
        print(t["label"], "materiały:", len(t["materials"]), sorted({g for m in t["materials"] for g in m["vc"]}))
    for p in a + b + c:
        print("  ", p)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "grooving", "maker": "TaeguTec", "source": pdf.rsplit("/", 1)[-1], "inserts": insert_items,
                   "holders": holder_items, "speeds": speed_tables}, f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(*sys.argv[1:3])

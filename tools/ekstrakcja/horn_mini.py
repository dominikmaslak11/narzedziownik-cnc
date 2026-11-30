#!/usr/bin/env python3
"""Płytki i oprawki z katalogu Horn Supermini i Mini.

Użycie: python3 -I horn_mini.py KATALOG.pdf WYNIK.json
Rodzaj obróbki jest w katalogu tylko ikoną: porównujemy ikony stron z legendą (strona 6).
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import collections
import html
import json
import pathlib
import re
import subprocess
import sys
import tempfile

from PIL import Image, ImageChops, ImageStat

WORD = re.compile(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">([^<]*)</word>')
Word = collections.namedtuple("Word", "x0 y0 x1 y1 text")
DPI = 100
S = DPI / 72
LEGEND_PAGE = 6
# Napisy angielskie z legendy -> nazwa polska.
OPERATIONS = {
    "Internal grooving": "rowek wewnętrzny", "Internal grooving full radius": "rowek wewnętrzny z pełnym promieniem",
    "Internal boring and grooving chamfer": "wytaczanie i fazowanie rowka", "Internal boring": "wytaczanie",
    "Internal back turning": "toczenie wsteczne w otworze", "Internal pre-grooving and chamfering": "wstępny rowek i faza",
    "Internal grooving with chamfer": "rowek wewnętrzny z fazą", "Boring and profiling": "wytaczanie profilowe",
    "Internal chamfering": "fazowanie w otworze", "Face grooving": "rowek czołowy",
    "Internal axial grooving in front of center": "rowek czołowy przed osią",
    "Axial grooving with collar": "rowek czołowy z kołnierzem", "Boring into solid": "wytaczanie w pełnym materiale",
    "External grooving": "rowek zewnętrzny", "External side turning": "toczenie wzdłużne zewnętrzne",
    "External copy turning": "toczenie kopiowe zewnętrzne", "Parting off": "przecinanie", "Face turning": "planowanie",
    "Fine turning": "toczenie dokładne", "Partial profile thread": "gwint, profil niepełny",
    "Full profile thread": "gwint, pełny profil", "Internal thread": "gwint wewnętrzny",
    "Whitworth pipe thread BSW/BSF": "gwint Whitwortha", "National pipe thread": "gwint NPT",
    "Metric ISO thread": "gwint metryczny", "Unified thread": "gwint UN",
}
NUMBER = re.compile(r"^-?\d+(?:,\d+)?$")


def mid_x(w):
    return (w.x0 + w.x1) / 2


def mid_y(w):
    return (w.y0 + w.y1) / 2


def pages(pdf):
    xml = subprocess.run(["pdftotext", "-bbox", pdf, "-"], capture_output=True, check=True).stdout.decode("utf-8", "replace")
    for number, chunk in enumerate(xml.split("<page ")[1:], 1):
        yield number, [Word(*map(float, m.groups()[:4]), html.unescape(m[5])) for m in WORD.finditer(chunk)]


def lines(words, tolerance=2.4):
    result = []
    for w in sorted(words, key=mid_y):
        if result and abs(mid_y(w) - result[-1][0]) <= tolerance:
            result[-1][1].append(w)
        else:
            result.append((mid_y(w), [w]))
    return [(y, sorted(ws, key=lambda w: w.x0)) for y, ws in result]


# ------------------------------------------------------------ ikony

def render(pdf, page, folder):
    target = folder / f"p{page}"
    subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-gray", "-f", str(page), "-l", str(page), "-singlefile",
                    pdf, str(target)], check=True, stderr=subprocess.DEVNULL)
    return Image.open(target.with_suffix(".png")).convert("L")


def boxes(image, left, top, right, bottom, size_range=(41, 47)):
    """Kwadratowe ramki ikon: ciemny górny i lewy bok tej samej długości (w punktach)."""
    px = image.load()
    found = []
    low, high = (int(v * S) for v in size_range)

    def run(x, y, dx, dy):
        n = 0
        while 0 <= x < image.width and 0 <= y < image.height and px[x, y] < 110 and n <= high + 4:
            x, y, n = x + dx, y + dy, n + 1
        return n

    for y in range(int(top * S), min(int(bottom * S), image.height)):
        x = int(left * S)
        while x < min(int(right * S), image.width):
            width = run(x, y, 1, 0)
            if low <= width <= high and run(x, y, 0, 1) >= low:
                if not any(abs(x - a) < 6 and abs(y - b) < 6 for a, b, _ in found):
                    found.append((x, y, width))
                x += width
            x += 1
    return sorted(found, key=lambda b: (b[1] // 20, b[0]))


def icon(image, box):
    x, y, width = box
    # Bez ramki, w stałej wielkości.
    inner = image.crop((x + 3, y + 3, x + width - 3, y + width - 3))
    return inner.resize((40, 40), Image.LANCZOS)


def distance(a, b):
    return ImageStat.Stat(ImageChops.difference(a, b)).mean[0]


def legend(pdf, words, folder):
    image = render(pdf, LEGEND_PAGE, folder)
    templates = []
    for box in boxes(image, 20, 50, 560, 800):
        right = (box[0] + box[2]) / S
        top, bottom = box[1] / S, (box[1] + box[2]) / S
        near = [w for w in words if right < w.x0 < right + 190 and top - 2 < mid_y(w) < bottom + 2]
        text_lines = [" ".join(w.text for w in line) for _, line in lines(near)]
        for text in text_lines:
            if text in OPERATIONS:
                templates.append((OPERATIONS[text], icon(image, box)))
                break
    return templates


# ------------------------------------------------------------ tabele

def header_columns(words, head):
    """Nazwy kolumn; indeksy dolne („t” + „max”) są osobnymi słowami przyklejonymi do litery."""
    band = sorted((w for w in words if abs(mid_y(w) - mid_y(head)) < 5.5 and w.x0 > head.x1 + 2), key=lambda w: w.x0)
    columns = []
    for w in band:
        if columns and w.x0 - columns[-1][1] < 1.6:
            columns[-1][1] = w.x1
            columns[-1][2] += w.text
        else:
            columns.append([w.x0, w.x1, w.text])
    return [((x0 + x1) / 2, name) for x0, x1, name in columns if not name.startswith("Part")]


def parse_page(words, page, items, problems):
    heads = sorted((w for w in words if w.text == "Bestellnummer"), key=mid_y)
    if not heads:
        return
    title = [w for w in words if w.y1 - w.y0 > 14 and mid_y(w) < 75 and 150 < w.x0 < 330]
    system = "".join(w.text for w in sorted(title, key=lambda w: w.x0))
    top = " ".join(w.text for _, line in lines([w for w in words if mid_y(w) < 75]) for w in line)
    smallest = re.search(r"≥\s*(\d+(?:,\d+)?)\s*mm", top)
    printed = next((w.text for w in words if w.y0 > 780 and w.text.isdigit()), None)
    for index, head in enumerate(heads):
        y = mid_y(head)
        bottom = mid_y(heads[index + 1]) - 8 if index + 1 < len(heads) else 800
        columns = header_columns(words, head)
        names = [n for _, n in columns]
        kind = "holder" if "HWS" in names else "insert" if "HIS" in names else None
        if kind is None:
            continue
        last_x = max(x for x, n in columns)
        grades = sorted((mid_x(w), w.text) for w in words if re.match(r"^[A-Z]{1,3}\d{1,3}[A-Z]?$", w.text)
                        and w.y1 - w.y0 > 1.3 * (w.x1 - w.x0) and w.x0 > last_x and -40 < mid_y(w) - y < 18)
        limit = columns[0][0] - 14
        rows = []
        last_y = y
        for row_y, line in lines([w for w in words if y + 8 < mid_y(w) < bottom and w.x0 >= head.x0 - 4]):
            if row_y - last_y > 30 and rows:
                break
            code = "".join(w.text for w in line if mid_x(w) < limit)
            if not re.match(r"^[A-Z0-9]{1,8}\.[A-Z0-9.\-/]+$", code):
                continue
            cells = collections.defaultdict(list)
            stock = []
            for w in line:
                if mid_x(w) < limit:
                    continue
                if w.text in ("▲", "Δ", "∆"):
                    near = min(grades, key=lambda g: abs(g[0] - mid_x(w)), default=None)
                    if near and abs(near[0] - mid_x(w)) < 8:
                        stock.append(near[1])
                    continue
                if w.text == "•":
                    cells["HWS"].append(w.text)
                    continue
                if kind == "holder" and re.match(r"^\d{6}[RL]?$", w.text):
                    cells["HWS"].append(w.text)
                    continue
                gap, name = min((abs(mid_x(w) - x), n) for x, n in columns)
                if gap < 30:
                    cells[name].append(w.text)
            record = {n: " ".join(v) for n, v in cells.items() if " ".join(v) not in ("-", "–")}
            # Przy rowkach czołowych głębokość ma w nagłówku dopisek „a” (t max a).
            if "tmaxa" in record:
                record["tmax"] = record.pop("tmaxa")
            seat = record.pop("HIS", None) if kind == "insert" else record.pop("HWS", None)
            if not seat:
                problems.append(f"str. {page}: {code} bez gniazda")
                continue
            last_y = row_y
            item = {"type": kind, "code": code, "system": system, "page": page, "printed": printed,
                    "seats": re.findall(r"\d{6}[RL]?", seat) or [seat.replace(" ", "")], **record}
            if stock:
                item["grades"] = stock
            if smallest:
                item["page_min_bore"] = smallest[1]
            item["y"] = round(row_y, 1)
            rows.append((row_y, item))
        if not rows:
            continue
        # Pod tabelą: przydatność każdego gatunku dla grup P M K N S H.
        suitability = {}
        for row_y, line in lines([w for w in words if rows[-1][0] + 4 < mid_y(w) < rows[-1][0] + 90 and w.x0 > last_x - 5]):
            letters = [w for w in line if w.text in ("P", "M", "K", "N", "S", "H")]
            if len(letters) != 1:
                continue
            for w in line:
                if w.text in ("●", "•", "ο", "o", "○"):
                    near = min(grades, key=lambda g: abs(g[0] - mid_x(w)), default=None)
                    if near and abs(near[0] - mid_x(w)) < 8:
                        suitability.setdefault(near[1], {})[letters[0].text] = w.text in ("●", "•")
        for _, item in rows:
            used = {g: suitability[g] for g in item.get("grades", []) if g in suitability}
            if used:
                item["suitability"] = used
            items.append(item)


def check(items):
    """Najmniejsza średnica z tabeli nie może być mniejsza niż podana w nagłówku strony."""
    wrong, checked = [], 0
    for item in items:
        dmin = item.get("Dmin") or item.get("Damin")
        if dmin and NUMBER.match(dmin) and item.get("page_min_bore"):
            checked += 1
            if float(dmin.replace(",", ".")) < float(item["page_min_bore"].replace(",", ".")) - .05:
                wrong.append((item["code"], dmin, item["page_min_bore"], item["page"]))
    return checked, wrong


def main(pdf, out):
    items, problems = [], []
    with tempfile.TemporaryDirectory() as tmp:
        folder = pathlib.Path(tmp)
        all_pages = list(pages(pdf))
        templates = legend(pdf, dict(all_pages)[LEGEND_PAGE], folder)
        print("wzorce ikon:", len(templates))
        unknown = collections.Counter()
        for number, words in all_pages:
            before = len(items)
            parse_page(words, number, items, problems)
            if len(items) == before:
                continue
            image = render(pdf, number, folder)
            operations = []
            for box in boxes(image, 20, 70, 420, 110):
                scores = sorted((distance(icon(image, box), template), name) for name, template in templates)
                # Ta sama ikona różni się o kilkanaście jednostek (inne położenie na siatce pikseli);
                # wymagamy też wyraźnej przewagi nad drugim wzorcem.
                if scores and scores[0][0] < 22 and scores[1][0] - scores[0][0] > 6:
                    operations.append(scores[0][1])
            if not operations:
                unknown[number] += 1
            for item in items[before:]:
                item["operations"] = list(dict.fromkeys(operations))
    checked, wrong = check(items)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "horn", "maker": "Horn", "source": pdf.rsplit("/", 1)[-1], "items": items}, f,
                  ensure_ascii=False, indent=1)
    kinds = collections.Counter(i["type"] for i in items)
    print("pozycje:", len(items), dict(kinds))
    inserts = [i for i in items if i["type"] == "insert"]
    holders = [i for i in items if i["type"] == "holder"]
    seats = {s for h in holders for s in h["seats"]}
    print("płytki z oprawką:", sum(any(s in seats for s in i["seats"]) for i in inserts), "z", len(inserts))
    print("z szerokością:", sum("w" in i for i in inserts), " z tmax:", sum("tmax" in i for i in inserts),
          " z Dmin:", sum("Dmin" in i for i in inserts), " z gatunkiem:", sum("grades" in i for i in inserts))
    print("obróbki:", collections.Counter(o for i in inserts for o in i["operations"]).most_common())
    print("strony bez rozpoznanej ikony:", len(unknown), sorted(unknown)[:40])
    print("średnica min. wobec nagłówka: sprawdzone", checked, "niezgodne", len(wrong), wrong[:8])
    print("uwagi:", len(problems), problems[:8])


if __name__ == "__main__":
    main(*sys.argv[1:3])

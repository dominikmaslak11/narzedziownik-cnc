#!/usr/bin/env python3
"""Zakresy posuwu i głębokości skrawania dla łamaczy wióra z katalogu tokarskiego Kennametal.

Użycie: python3 -I lamacze.py KENNAMETAL.pdf WYNIK.json
Liczby pochodzą z tekstu PDF; wykres obok służy jako niezależna kontrola odczytu.
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import collections
import html
import json
import math
import pathlib
import re
import subprocess
import sys
import tempfile

from PIL import Image

WORD = re.compile(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">([^<]*)</word>')
Word = collections.namedtuple("Word", "x0 y0 x1 y1 text")
PAGES = (52, 54, 56)
DPI = 200
S = DPI / 72
RANGE = re.compile(r"^(\d+(?:,\d+)?)[–-](\d+(?:,\d+)?)$")
EXTRA = {"single", "sided", "precision", "ground", "O.D.", "turning", "outward", "facing"}
MATERIALS = "PMKNSH"


def mid_x(w):
    return (w.x0 + w.x1) / 2


def mid_y(w):
    return (w.y0 + w.y1) / 2


def number(text):
    return float(text.replace(",", "."))


def load(pdf, page, folder):
    xml = subprocess.run(["pdftotext", "-bbox", "-f", str(page), "-l", str(page), pdf, "-"],
                         capture_output=True, check=True).stdout.decode("utf-8", "replace")
    words = [Word(*map(float, m.groups()[:4]), html.unescape(m[5])) for m in WORD.finditer(xml)]
    target = folder / f"s{page}"
    subprocess.run(["pdftoppm", "-r", str(DPI), "-png", "-f", str(page), "-l", str(page), "-singlefile",
                    pdf, str(target)], check=True, stderr=subprocess.DEVNULL)
    return words, Image.open(target.with_suffix(".png")).convert("RGB")


def row_lines(image, x, top, bottom):
    """Wysokości (w punktach) poziomych linii tabeli: ciemny, ciągły odcinek od x na 7 pt w prawo."""
    columns = range(int(x * S), int((x + 7) * S))
    found = []
    for py in range(int(top * S), min(int(bottom * S), image.height)):
        if all(sum(image.getpixel((px, py))) < 300 for px in columns):
            y = py / S
            if not found or y - found[-1] > 2:
                found.append(y)
    return found


def column_edge(image, centre, y):
    """Pionowa linia tabeli na lewo od środka kolumny: szukamy ciemnego pionowego odcinka."""
    for px in range(int((centre - 18) * S), int((centre - 45) * S), -1):
        if all(sum(image.getpixel((px, py))) < 300 for py in range(int(y * S), int((y + 12) * S))):
            return px / S
    return None


def span(lines, y):
    above = [v for v in lines if v < y]
    below = [v for v in lines if v > y]
    return (max(above), min(below)) if above and below else None


def axis(words):
    """Dopasowanie x = a + b·log10(wartości) do opisów osi logarytmicznej."""
    pts = [(math.log10(number(w.text)), mid_x(w)) for w in words]
    n = len(pts)
    mx = sum(p[0] for p in pts) / n
    my = sum(p[1] for p in pts) / n
    b = sum((x - mx) * (y - my) for x, y in pts) / sum((x - mx) ** 2 for x, _ in pts)
    return my - b * mx, b


def box_edges(image, text_word):
    """Lewy i prawy brzeg prostokąta wykresu wokół podanego opisu (w punktach)."""
    y = int((text_word.y0 - 1.2) * S)
    centre = int(mid_x(text_word) * S)
    colour = image.getpixel((centre, y))

    def same(px):
        return all(abs(a - b) <= 7 for a, b in zip(image.getpixel((px, y)), colour))

    def walk(step):
        px, misses, last = centre, 0, centre
        while 0 < px < image.width - 1 and misses < 7:
            px += step
            if same(px):
                last, misses = px, 0
            else:
                misses += 1  # przez przerywane linie siatki przechodzimy
        return last / S

    return walk(-1), walk(1)


def filled(image, x, y):
    r, g, b = image.getpixel((int(x * S), int(y * S)))
    return max(r, g, b) - min(r, g, b) > 120 or (max(r, g, b) < 190 and max(r, g, b) - min(r, g, b) < 20)


def parse_half(words, image, page, left, problems):
    side = [w for w in words if (w.x0 < 600) == left]
    style_head = next((w for w in side if w.text == "application"), None)
    operation_head = next((w for w in side if w.text == "operation"), None)
    if not style_head or not operation_head:
        problems.append(f"str. {page}: brak nagłówka tabeli")
        return []
    top = style_head.y1
    family = " ".join(w.text for w in sorted(side, key=lambda w: (round(w.y0), w.x0)) if 25 < w.y0 < 45)
    family = family.replace("™", "").replace("Chip Control Geometries", "").strip()
    if "Overview" in family:
        return []  # strona z objaśnieniem, nie z danymi
    scales = {}
    for name, only_here in (("f", "0,04"), ("ap", "10,0")):
        start = next(w for w in side if w.text == only_here and w.y0 < top + 5)
        ticks = [w for w in side if abs(w.y0 - start.y0) < 2 and re.match(r"^\d+,\d+$", w.text)]
        scales[name] = axis(ticks)
    ranges = sorted((w for w in side if RANGE.match(w.text) and w.y0 > top), key=lambda w: w.y0)
    if len(ranges) % 2:
        problems.append(f"str. {page} {family}: nieparzysta liczba zakresów")
    centre = mid_x(style_head)
    edge = column_edge(image, centre, top + 20)
    if edge is None:
        problems.append(f"str. {page} {family}: nie znaleziono krawędzi kolumny")
        return []
    style_lines = row_lines(image, edge + 1, top - 3, 800)
    operation_lines = row_lines(image, mid_x(operation_head) - 18, top - 3, 800)
    rows = []
    expected = len(ranges) // 2
    for feed, depth in zip(ranges[::2], ranges[1::2]):
        record = {"family": family, "page": page}
        row = span(style_lines, (mid_y(feed) + mid_y(depth)) / 2)
        if not row or not (row[0] < mid_y(feed) and mid_y(depth) < row[1]):
            problems.append(f"str. {page} {family}: nie można wyznaczyć wiersza dla {feed.text} / {depth.text}")
            continue
        cell = [w for w in side if row[0] < mid_y(w) < row[1] and abs(mid_x(w) - centre) < 25]
        cell.sort(key=lambda w: (round(w.y0), w.x0))
        record["style"] = "".join(w.text for w in cell if w.text not in EXTRA)
        record["note"] = " ".join(w.text for w in cell if w.text in EXTRA)
        for key, word in (("f", feed), ("ap", depth)):
            low, high = map(number, RANGE.match(word.text).groups())
            record[f"{key}_min"], record[f"{key}_max"] = low, high
            a, b = scales[key]
            edges = [10 ** ((x - a) / b) for x in box_edges(image, word)]
            # Brzegi prostokąta powinny odpowiadać liczbom; rysunek w katalogu bywa przybliżony.
            if low >= high or any(abs(math.log10(e / v)) > .09 for e, v in zip(edges, (low, high))):
                record.setdefault("chart_mismatch", []).append(
                    f"{key}: tekst {word.text}, wykres {edges[0]:.3g}–{edges[1]:.3g}")
        height = (row[1] - row[0]) / 6
        # Pasek kolorowych kwadratów leży przy prawym brzegu kolumny z nazwą.
        for offset in range(24, 42):
            marks = [m for i, m in enumerate(MATERIALS) if filled(image, centre + offset, row[0] + height * (i + .5))]
            if marks:
                break
        record["materials"] = marks
        record["box"] = [round(centre - 100, 1), round(row[0], 1), round(centre + 440, 1), round(row[1], 1)]
        operation = span(operation_lines, (row[0] + row[1]) / 2)
        if operation:
            text = [w for w in side if operation[0] < mid_y(w) < operation[1]
                    and abs(mid_x(w) - mid_x(operation_head)) < 28]
            joined = " ".join(w.text for w in sorted(text, key=lambda w: (round(w.y0), w.x0)))
            # Ligatura „fi” bywa rozdzielona spacją.
            record["operation"] = re.sub(r"\ufb01\s*|\bfi\s+(?=n)", "fi", joined)
        rows.append(record)
    # Komórka z rodzajem obróbki obejmuje kilka wierszy; gdy opis nie trafił do pierwszego, bierzemy sąsiedni.
    for i, record in enumerate(rows):
        if not record.get("operation") and i + 1 < len(rows):
            record["operation"] = rows[i + 1].get("operation", "")
    if len(rows) != expected:
        problems.append(f"str. {page} {family}: odczytano {len(rows)} z {expected} wierszy")
    return rows


def main(pdf, out):
    rows, problems = [], []
    with tempfile.TemporaryDirectory() as tmp:
        for page in PAGES:
            words, image = load(pdf, page, pathlib.Path(tmp))
            for left in (True, False):
                rows += parse_half(words, image, page, left, problems)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "chipbreakers", "maker": "Kennametal", "source": pdf.rsplit("/", 1)[-1], "rows": rows},
                  f, ensure_ascii=False, indent=1)
    print("łamaczy:", len(rows))
    for r in rows:
        print(f"{r['page']} {r['family'][:16]:16} {r['style']:12} f {r['f_min']}-{r['f_max']}  ap {r['ap_min']}-{r['ap_max']}"
              f"  {''.join(r['materials']):6} [{r.get('operation', '')}] {r['note']}")
        for m in r.get("chart_mismatch", []):
            print("      ! ", m)
    print("uwagi:", problems)


if __name__ == "__main__":
    main(*sys.argv[1:3])

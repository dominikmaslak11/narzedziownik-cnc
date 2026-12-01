#!/usr/bin/env python3
"""Gwintowanie nożem: dosuwy na przejście i prędkości z katalogu tokarskiego Kennametal.

Użycie: python3 -I gwinty.py KATALOG.pdf WYNIK.json
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import json
import re
import subprocess
import sys

SPEED_PAGE = 680
# (strona, lewy brzeg, górny brzeg) tabeli -> (norma, strona gwintu)
TABLES = {
    (686, "L", 1): ("M", "ext"), (686, "L", 2): ("M", "int"),
    (688, "L", 1): ("UN", "ext"), (688, "L", 2): ("UN", "int"),
    (688, "M", 1): ("NPT", "both"), (688, "R", 1): ("BSPT", "both"),
    (688, "M", 2): ("TR", "both"), (688, "R", 2): ("RD", "both"),
}
GROUPS = [  # w kolejności wierszy tabeli prędkości
    ("P", "Stal węglowa automatowa"), ("P", "Stal węglowa zwykła"), ("P", "Stal stopowa i narzędziowa 150–325 HB"),
    ("P", "Stal stopowa i narzędziowa 330–450 HB"), ("P", "Nierdzewna martenzytyczna, ferrytyczna, PH"),
    ("M", "Nierdzewna austenityczna"), ("K", "Żeliwo szare 135–270 HB"), ("K", "Żeliwo szare 275–450 HB"),
    ("K", "Żeliwo stopowe i sferoidalne"), ("N", "Aluminium dobrze skrawalne"), ("N", "Aluminium wysokokrzemowe"),
    ("N", "Miedź, mosiądz, cynk"), ("N", "Niemetale (grafit, tworzywa)"),
    ("S", "Stopy żaroodporne 125–269 HB (np. Inconel, Monel)"), ("S", "Stopy żaroodporne 260–450 HB"),
    ("S", "Stopy tytanu"),
]
GRADES = ["K68", "KC5010", "KC5025", "KC5410", "KU25T"]


def words(pdf, page):
    xml = subprocess.run(["pdftotext", "-bbox", "-f", str(page), "-l", str(page), pdf, "-"],
                         capture_output=True, check=True).stdout.decode("utf-8", "replace")
    return [(float(a), float(b), float(c), t) for a, b, c, t in
            re.findall(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="[\d.]+">([^<]*)</word>', xml)]


def row_at(all_words, y, left, right):
    return sorted(w for w in all_words if abs(w[1] - y) < 2.5 and left <= w[0] < right)


def infeed(pdf):
    tables, problems = [], []
    for page in (686, 688):
        all_words = words(pdf, page)
        orders = [w for w in all_words if w[3] == "order"]
        for x, y, _, _ in orders:
            column = "L" if page == 688 and x < 300 or page == 686 else "M" if x < 800 else "R"
            half = 1 if y < 350 else 2
            standard, side = TABLES[(page, column, half)]
            following = [o[0] for o in orders if abs(o[1] - y) < 8 and o[0] > x + 50]
            left, right = x - 8, min(following, default=x + (560 if column == "L" else 245)) - 8
            totals_rows = [w for w in all_words if w[3] == "Ap" and left - 5 <= w[0] < left + 60 and -80 < w[1] - y < 0]
            counts = min(totals_rows, key=lambda w: abs(w[1] - (y - 20)))   # wiersz „N Ap”
            total_row = max((w for w in totals_rows if w[1] < counts[1] - 3), key=lambda w: w[1])
            totals = [(a + c) / 2 for a, b, c, t in row_at(all_words, total_row[1], left, right) if re.fullmatch(r"\d,\d{3}", t)]
            total_values = [t for a, b, c, t in row_at(all_words, total_row[1], left, right) if re.fullmatch(r"\d,\d{3}", t)]
            headers = [w for w in all_words if left <= w[0] < right and total_row[1] - 22 < w[1] < total_row[1] - 4
                       and re.fullmatch(r"\d+(?:[.,]\d+)?", w[3])]

            def nearest(items, centre):
                best = min(items, key=lambda w: abs((w[0] + w[2]) / 2 - centre), default=None)
                return best[3] if best and abs((best[0] + best[2]) / 2 - centre) < 12 else None

            count_words = [w for w in all_words if abs(w[1] - counts[1]) < 3 and left + 30 <= w[0] < right and w[3].isdigit()]
            passes = [[] for _ in totals]
            number = 1
            for row_y in sorted({round(w[1], 1) for w in all_words if y + 5 < w[1] < y + 245 and abs(w[0] - x - 8) < 20}):
                row = row_at(all_words, row_y, left, right)
                if not row or row[0][3] != str(number):
                    continue
                for a, b, c, t in row[1:]:
                    if re.fullmatch(r"\d,\d{3}", t):
                        i = min(range(len(totals)), key=lambda i: abs((a + c) / 2 - totals[i]))
                        passes[i].append((number, float(t.replace(",", "."))))
                number += 1
            for i, centre in enumerate(totals):
                label = nearest(headers, centre)
                total = float(total_values[i].replace(",", "."))
                count = nearest(count_words, centre)
                values = [v for _, v in passes[i]]
                issues = []
                if label is None:
                    issues.append("brak skoku")
                if count is None or int(count) != len(values):
                    issues.append(f"liczba przejść {len(values)} zamiast {count}")
                if [n for n, _ in passes[i]] != list(range(1, len(values) + 1)):
                    issues.append("luka w numeracji")
                if abs(sum(values) - total) > .006:
                    issues.append(f"suma {sum(values):.3f} zamiast {total:.3f}")
                if any(v <= 0 for v in values):
                    issues.append("zerowy dosuw")
                entry = {"standard": standard, "side": side, "pitch": (label or "?").replace(",", "."), "total": total,
                         "passes": values, "page": page}
                if issues:
                    # Błąd w katalogu albo w odczycie: pokazujemy tylko z ostrzeżeniem.
                    entry["caution"] = "Tabela w katalogu jest niespójna: " + "; ".join(issues) + "."
                    problems.append((standard, side, label, issues, page))
                tables.append(entry)
    return tables, problems


def speeds(pdf):
    all_words = words(pdf, SPEED_PAGE)
    cell = re.compile(r"^(?:\d+–\d+|—)$")
    left = [w for w in all_words if cell.match(w[3]) and 250 < w[0] < 600]
    rows = []
    for w in sorted(left, key=lambda w: (w[1], w[0])):
        if rows and abs(w[1] - rows[-1][0]) < 10:
            rows[-1][1].append(w)
        else:
            rows.append((w[1], [w]))
    rows = [sorted(r) for _, r in rows if len(r) == len(GRADES)]
    if len(rows) != len(GROUPS):
        raise SystemExit(f"wierszy prędkości {len(rows)}, oczekiwano {len(GROUPS)}")
    result = []
    for (iso, name), row in zip(GROUPS, rows):
        grades = {g: [int(v) for v in w[3].split("–")] for g, w in zip(GRADES, row) if w[3] != "—"}
        if grades:
            result.append({"iso": iso, "material": name, "grades": grades, "page": SPEED_PAGE})
    return result


def main(pdf, out):
    tables, problems = infeed(pdf)
    speed = speeds(pdf)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "threading", "maker": "Kennametal", "source": pdf.rsplit("/", 1)[-1], "infeed": tables,
                   "speeds": speed}, f, ensure_ascii=False, indent=1)
    for key in dict.fromkeys((t["standard"], t["side"]) for t in tables):
        mine = [t for t in tables if (t["standard"], t["side"]) == key]
        print(key, len(mine), [t["pitch"] for t in mine])
    print("tabel:", len(tables), " z niespójnością:", len(problems))
    for p in problems:
        print("  ", p)
    print("prędkości:", len(speed))
    for s in speed:
        print("  ", s["iso"], s["material"], s["grades"])


if __name__ == "__main__":
    main(*sys.argv[1:3])

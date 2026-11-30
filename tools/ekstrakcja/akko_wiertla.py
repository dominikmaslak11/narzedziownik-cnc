#!/usr/bin/env python3
"""Wiertła składane Akko ATUM i płytki SPMX/WCMX z katalogu płytek (PDF z warstwą tekstu).

Użycie: python3 -I akko_wiertla.py AKKO_INSERT_CATALOG.pdf WYNIK.json
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import collections
import json
import re
import subprocess
import sys

SPEED_PAGE = 118
INSERT_PAGES = (120, 121)
BODY_PAGES = range(122, 135)

BODY = re.compile(r"^\s*ATUM\s+([\d.]+)\s*XD([2-5])\s+(WCM|SP)[.,]*\s*(\d\d(?:T3|\d\d)\d\d)(-\d+)?\s+(.*)$")
NUMBER = re.compile(r"\d+(?:\.\d+)?")
INSERT = re.compile(r"\b((SPMX|WCMX)(\d\d(?:T3|\d\d)\d\d))-(VG\d+)\b")
FEED = re.compile(r"mm/rev\.?\s+(\d\.\d+)\s*~\s*(\d\.\d+)")
SPEEDS = (("Non Alloy Steel", "P stal niestopowa"), ("Low Alloy Steel", "P stal niskostopowa"),
          ("High Alloy Steel", "P stal wysokostopowa"), ("Ferritic & Martensitic", "M ferrytyczna i martenzytyczna"),
          ("Austenitic Stainless Steel", "M austenityczna"), ("Grey Cast Iron", "K żeliwo szare"),
          ("Nodular Cast Iron", "K żeliwo sferoidalne"), ("Super Alloy", "S tytan i superstopy"))


def layout(pdf, page):
    return subprocess.run(["pdftotext", "-layout", "-f", str(page), "-l", str(page), pdf, "-"],
                          capture_output=True, check=True).stdout.decode("utf-8", "replace")


def rows_of(pdf, page):
    """Wiersze strony złożone ze słów według położenia (odporne na rozjechany układ)."""
    xml = subprocess.run(["pdftotext", "-bbox", "-f", str(page), "-l", str(page), pdf, "-"],
                         capture_output=True, check=True).stdout.decode("utf-8", "replace")
    words = [(float(x), float(y), float(b), t) for x, y, b, t in re.findall(
        r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="[\d.]+" yMax="([\d.]+)">([^<]*)</word>', xml)]
    rows = []
    for x, y, b, t in sorted(words, key=lambda w: ((w[1] + w[2]) / 2, w[0])):
        centre = (y + b) / 2
        if rows and abs(centre - rows[-1][0]) <= 2.2:
            rows[-1][1].append((x, t))
        else:
            rows.append((centre, [(x, t)]))
    return [(c, " ".join(t for _, t in sorted(ws)).replace("&amp;", "&")) for c, ws in rows]


def speeds(pdf):
    """Tabela metryczna Vc [m/min]; zwraca opis i listę (grupa, min, max)."""
    text = layout(pdf, SPEED_PAGE)
    found = []
    for english, polish in SPEEDS:
        pattern = english.replace(" ", r"[\s-]+") + r"\s+(\d+)\s+(\d+)"
        m = re.search(pattern, text)
        if not m:
            raise SystemExit(f"brak prędkości: {english}")
        found.append((polish, int(m[1]), int(m[2])))
    return found


def inserts(pdf, speed_text, tool_pages):
    items, problems = [], []
    for page in INSERT_PAGES:
        rows = rows_of(pdf, page)
        codes = [(y, m) for y, text in rows for m in [INSERT.search(text)] if m]
        feeds = [(y, m) for y, text in rows for m in [FEED.search(text)] if m]
        for y, m in codes:
            near = [f for f in feeds if abs(f[0] - y) < 9]
            if len(near) != 1:
                problems.append(("posuw płytki", m[1], len(near), page))
                continue
            size = m[3]
            items.append({"type": "insert", "code": f"{m[1]}-{m[4]}", "family": f"Płytka do wiertła ATUM, {m[2]}",
                          "page": page, "printed": page, "grades": [m[4]], "tool_pages": sorted(tool_pages[m[2]]),
                          "FEED": f"{near[0][1][1]}–{near[0][1][2]}", "VC": speed_text, "_size": size,
                          "y": round(y, 1)})
    return items, problems


def bodies(pdf, speed_text):
    items, problems = [], []
    for page in BODY_PAGES:
        header = re.search(r"=\s*([2-5])x Diameter", layout(pdf, page))
        for y, text in rows_of(pdf, page):
            if not text.startswith("ATUM"):
                continue
            m = BODY.match(text)
            if not m:
                problems.append(("nieczytelny wiersz", text, page))
                continue
            code_dc, ratio, shape, size, suffix, rest = m.groups()
            numbers = []
            for token in rest.split():
                if not NUMBER.fullmatch(token):
                    break
                numbers.append(token)
            # Tabele 5×D nie mają kolumn przestawienia.
            if len(numbers) not in (7, 9):
                problems.append(("liczba kolumn", text, page))
                continue
            dc, dcon, dcsfms, oal, lu, lpr, ls = numbers[:7]
            kind = "SPMX" if shape == "SP" else "WCMX"
            code = f"ATUM {code_dc}XD{ratio} {shape}. {size}{suffix or ''}"
            item = {"type": "body", "code": code, "family": f"U-Drill ATUM {ratio}×D, płytki {kind}", "page": page,
                    "printed": page, "DC": dc, "DCONMS": dcon, "LU": lu, "OAL": oal, "LS": ls, "ratio": float(ratio),
                    "MIID": f"{kind} {size}", "VC": speed_text, "y": round(y, 1),
                    "_lpr": lpr, "_code_dc": code_dc, "_header": header[1] if header else None, "_ratio": ratio}
            if len(numbers) == 9:
                item["XMAX"], item["DCMAX"] = numbers[7:]
            items.append(item)
    return items, problems


def check(items):
    """Niezależne zależności między kolumnami. Zwraca liczbę sprawdzeń i niezgodności."""
    checked, problems = collections.Counter(), []

    def test(name, ok, item, detail):
        checked[name] += 1
        if not ok:
            problems.append((name, item["code"], detail, item["page"]))
            note = f"Wartości w katalogu są niespójne ({name}). Sprawdź w katalogu Akko, str. {item['page']}."
            item["caution"] = (item.get("caution", "") + " " + note).strip()

    for i in items:
        dc = float(i["DC"])
        test("średnica z oznaczenia", abs(dc - float(i["_code_dc"])) < .01, i, i["DC"])
        test("nagłówek ×D", i["_header"] == i["_ratio"], i, i["_header"])
        test("głębokość = ×D", abs(float(i["LU"]) - dc * i["ratio"]) <= 2.0, i, i["LU"])
        test("długość = wysięg + chwyt", abs(float(i["OAL"]) - float(i["_lpr"]) - float(i["LS"])) < .01, i,
             (i["OAL"], i["_lpr"], i["LS"]))
        if "XMAX" in i:
            test("średnica z przestawieniem", abs(float(i["DCMAX"]) - dc - 2 * float(i["XMAX"])) <= .25, i,
                 (i["DC"], i["XMAX"], i["DCMAX"]))
    return checked, problems


def main(pdf, out):
    speed = speeds(pdf)
    speed_text = "; ".join(f"{name} {low}–{high}" for name, low, high in speed)
    body_items, body_problems = bodies(pdf, speed_text)
    tool_pages = collections.defaultdict(set)
    for item in body_items:
        tool_pages[item["MIID"].split()[0]].add(item["page"])
    insert_items, insert_problems = inserts(pdf, speed_text, tool_pages)
    checked, wrong = check(body_items)
    sizes = {(i["code"][:4], i["_size"]) for i in insert_items}
    missing = sorted({tuple(i["MIID"].split()) for i in body_items} - sizes)
    items = [{k: v for k, v in i.items() if not k.startswith("_")} for i in body_items + insert_items]
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "drills", "maker": "Akko", "source": pdf.rsplit("/", 1)[-1], "items": items}, f,
                  ensure_ascii=False, indent=1)
    print("korpusy:", len(body_items), " płytki:", len(insert_items))
    print("prędkości:", speed_text)
    print("sprawdzone:", dict(checked))
    print("niezgodności:", dict(collections.Counter(p[0] for p in wrong)))
    for p in (body_problems + insert_problems + wrong)[:40]:
        print("  ", p)
    print("rozmiary płytek z wierteł, których nie ma w tabeli płytek:", missing)
    print("powtórzone kody:", [c for c, n in collections.Counter(i["code"] for i in items).items() if n > 1])


if __name__ == "__main__":
    main(*sys.argv[1:3])

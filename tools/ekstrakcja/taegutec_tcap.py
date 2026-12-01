#!/usr/bin/env python3
"""Wiertła wielofunkcyjne TaeguTec TOP-CAP: korpusy, płytki i parametry wiercenia z katalogu Holemaking 2026.

Użycie: python3 -I taegutec_tcap.py HOLEMAKING.pdf WIERTLA.json PARAMETRY.json
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import json
import os
import re
import subprocess
import sys

# Tryb -I nie dodaje katalogu skryptu, a stamtąd bierzemy czytanie stron i nazwy materiałów.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from taegutec_rowki import DOT, RANGE, cx, rows, words  # noqa: E402
from wiercenie import ISO, NAMES  # noqa: E402

BODY_PAGES = ((51, "2,25xD", 2.25), (52, "3xD", 3.0))
INSERT_PAGES = (225, 226)
SPEED_PAGE = 255
# Rozmiar płytki -> średnica korpusu (kolumna „Insert” w tabelach korpusów).
SIZES = {"04": 8, "05": 10, "06": 12, "07": 14, "08": 16, "10": 20, "13": 25, "17": 32}


def bodies(pdf):
    items = []
    for page, depth, ratio in BODY_PAGES:
        found = words(pdf, page)
        for _, row in rows([w for w in found if 150 < w.top < 330]):
            text = [w.text for w in row if w.text != "TCAP"]
            m = re.fullmatch(r"(\d\d)R/L-([\w.]+(?:-GV)?(?:DN12)?[\w-]*)", text[0]) if text else None
            if not m:
                continue
            size, tail = m[1], m[2]
            values = []
            for t in text[1:]:
                if t.startswith(("G", "XCM")):
                    break
                values.append(t)
            # 2,25xD: DC DCONMS WF LU LPR LS Dmin; 3xD: DC DCONMS WF LU OAL Dmin.
            names = (["DC", "DCONMS", "WF", "LU", "LPR", "LS", "DMIN"] if ratio == 2.25
                     else ["DC", "DCONMS", "WF", "LU", "OAL", "DMIN"])
            if len(values) != len(names):
                raise SystemExit(f"strona {page}: zła liczba kolumn w wierszu {text}")
            data = dict(zip(names, values))
            dc = float(data["DC"])
            insert = next(s for s, d in SIZES.items() if d == dc)
            if int(size) != int(dc):
                raise SystemExit(f"średnica {dc} nie zgadza się z oznaczeniem {size}")
            if "OAL" not in data:
                data["OAL"] = f"{float(data['LPR']) + float(data['LS']):g}"  # przypis katalogu: OAL = LPR + LS
            for hand, side in (("R", "prawe"), ("L", "lewe")):
                item = {"type": "body", "code": f"TCAP {size}{hand}-{tail}", "page": page, "printed": int(dc),
                        "family": f"T-Cap {side}: wiercenie, wytaczanie, toczenie i rowki jednym narzędziem, {depth}",
                        "MIID": f"XCMT {insert}", "coolant": True, "ratio": ratio}
                item.update({k: f"{float(data[k]):g}" for k in ("DC", "DCONMS", "LU", "OAL")})
                items.append(item)
    return items


def inserts(pdf):
    items = []
    for page in INSERT_PAGES:
        found = words(pdf, page)
        heads = [w for w in found if re.fullmatch(r"TT\d{4}|K10", w.text)]
        seen_prefix = ""
        for y, row in rows([w for w in found if w.top > 150]):
            text = [w for w in row if w.left > 60]
            if text and text[0].text in ("XCMT", "XCGT"):
                seen_prefix, text = text[0].text, text[1:]
            # Przed oznaczeniem bywa w tym samym wierszu podpis rysunku.
            start = next((i for i, w in enumerate(text)
                          if re.match(r"(?:\d\d(?:\d\d|T3)\d\d[RL]?$)|\d\dR-\d{6}GV$", w.text)), None)
            if start is None:
                continue
            if any(w.text in ("XCMT", "XCGT") for w in text[:start]):
                seen_prefix = next(w.text for w in text[:start] if w.text in ("XCMT", "XCGT"))
            text = text[start:]
            code = text[0].text
            suffix = next((w.text for w in text[1:3] if w.text in ("TC", "TA")), "")
            full = f"{seen_prefix} {code} {suffix}".strip()
            # Nagłówki gatunków powtarzają się przy każdej tabeli na stronie: bierzemy najbliższe nad wierszem.
            above = [h for h in heads if h.top < y]
            top = max(h.top for h in above)
            columns = {h.text: cx(h) for h in above if top - h.top < 40}
            grades = [min(columns, key=lambda g: abs(columns[g] - cx(w))) for w in row if w.text == DOT]
            size = code[:2]
            groove = code.endswith("GV")
            feeds = [m for w in text for m in [RANGE.match(w.text)] if m]
            if not grades or (not groove and len(feeds) != 3):
                raise SystemExit(f"strona {page}: niepełny wiersz płytki {full}: {grades} {len(feeds)}")
            item = {"type": "insert", "code": full, "page": page, "grades": grades, "tool_pages": [SIZES[size]],
                    "family": "Płytki T-Cap do rowków" if groove else
                    ("Płytki T-Cap do aluminium" if suffix == "TA" else "Płytki T-Cap")}
            if not groove:
                # Kolejność kolumn: głębokość przy toczeniu, posuw przy toczeniu, posuw przy wierceniu.
                turning, drilling = feeds[1], feeds[2]
                item["FEED"] = (f"wiercenie {drilling[1]}–{drilling[2]}; toczenie {turning[1]}–{turning[2]} "
                                f"przy ap {feeds[0][1]}–{feeds[0][2]} mm")
            items.append(item)
    return items


def table(pdf):
    found = words(pdf, SPEED_PAGE)
    heads = sorted(w for w in found if w.text == "Vc")
    if len(heads) != 3:
        raise SystemExit("nie widzę trzech kolumn prędkości")
    start = max(w.bottom for w in heads)
    lines = [row for _, row in rows([w for w in found if w.top > start]) if sum(bool(RANGE.match(w.text)) for w in row) == 6]
    if len(lines) != 41:
        raise SystemExit(f"oczekiwałem 41 wierszy materiałów, jest {len(lines)}")
    materials = []
    for number, row in enumerate(lines, 1):
        values = [[float(m[1]), float(m[2])] for w in row for m in [RANGE.match(w.text)] if m]
        speed, feed = values[0], values[1]
        if not (0 < speed[0] < speed[1] and 0 < feed[0] < feed[1] < 1):
            raise SystemExit(f"błędne wartości dla materiału {number}: {values}")
        materials.append({"no": number, "iso": ISO[number], "name": NAMES[number], "vc": speed,
                          "feeds": [{"sizes": sorted({f"{d:02d}" for d in SIZES.values()}), "label": "",
                                     "min": feed[0], "max": feed[1]}]})
    return materials


def main(pdf, out_drills, out_tables):
    body_items, insert_items = bodies(pdf), inserts(pdf)
    unknown = {"type": "body", "code": "TCAP 22", "page": 0, "printed": 22, "DC": "22",
               "family": "Wiertło składane wielofunkcyjne T-Cap ⌀22 (wpis na podstawie Twojej informacji)",
               "caution": "Katalog TaeguTec 2026 nie ma T-Cap ⌀22 (są 8, 10, 12, 14, 16, 20, 25 i 32). "
                          "Nie zgaduj płytki: odczytaj cechę z korpusu i z płytki albo pudełka."}
    source = os.path.basename(pdf)
    with open(out_drills, "w", encoding="utf-8") as f:
        json.dump({"kind": "drills", "maker": "TaeguTec", "source": source, "items": body_items + [unknown] + insert_items},
                  f, ensure_ascii=False, indent=1)
    materials = table(pdf)
    with open(out_tables, "w", encoding="utf-8") as f:
        json.dump({"kind": "drilling-tools", "maker": "TaeguTec", "source": source, "tables": [{
            "title": "TaeguTec TOP-CAP, wiercenie", "page": SPEED_PAGE, "kind": "inserts", "families": "(?!)",
            "codes": "^TCAP \\d\\d", "materials": materials,
            "notes": ["Wartości dotyczą wiercenia. Toczenie, wytaczanie i rowki mają w katalogu osobne kolumny."],
        }]}, f, ensure_ascii=False, indent=1)
    print("korpusy:", len(body_items), "płytki:", len(insert_items), "materiały:", len(materials))
    for i in insert_items:
        print(" ", i["code"], i["tool_pages"], i["grades"])
    sizes = {(i["code"][:4], i["code"].split()[1][:2], "GV" in i["code"]) for i in insert_items}
    missing = [(maker, size) for maker in ("XCMT", "XCGT") for size in SIZES if (maker, size, False) not in sizes]
    if missing:
        raise SystemExit(f"brak płytek: {missing}")


if __name__ == "__main__":
    main(*sys.argv[1:4])

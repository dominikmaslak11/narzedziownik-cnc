#!/usr/bin/env python3
"""Narzędzia T-Cap i ich płytki z broszury Ingersoll (BRO-022), w formacie danych o wiertłach.

Użycie: python3 -I ingersoll_tcap.py BROSZURA.pdf WYNIK.json
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import json
import re
import subprocess
import sys


def text(pdf, page):
    return subprocess.run(["pdftotext", "-layout", "-f", str(page), "-l", str(page), pdf, "-"],
                          capture_output=True, check=True).stdout.decode("utf-8", "replace")


def mm(inches):
    return f"{float(inches) * 25.4:.2f}"


def main(pdf, out):
    tools = text(pdf, 4)
    metric = tools.split("Inch Shanks")[0]
    # Oznaczenia i płytki stoją w tej samej kolejności, ale w różnych liniach tekstu.
    names = re.findall(r"TCAP (\d\d)R/L-2\.25D(?!-IN)", metric)
    inserts = re.findall(r"XCMT (0\d0\d|10T3)", metric)
    shanks = re.findall(r"\(\d+mm\)\s+\((\d+)mm\)", metric)
    if not (len(names) == len(inserts) == 6) or len(shanks) != 6:
        raise SystemExit(f"Nieoczekiwany układ tabeli: {names} {inserts} {shanks}")
    items = []
    for number, (size, insert, shank) in enumerate(zip(names, inserts, shanks), 1):
        # Rozmiar narzędzia i płytki rosną razem: kontrola, że pary się nie przesunęły.
        if int(insert[:2]) != number + 3 and not (insert == "10T3" and number == 6):
            raise SystemExit(f"Płytka {insert} nie pasuje do pozycji {number}")
        for hand, hand_name in (("R", "prawe"), ("L", "lewe")):
            items.append({
                "type": "body", "code": f"TCAP {size}{hand}-2.25D", "page": 4, "printed": number,
                "family": f"T-Cap {hand_name}: wiercenie, toczenie, planowanie i wytaczanie jednym narzędziem, 2,25xD",
                "DC": f"{int(size)}.00", "DCONMS": f"{int(shank)}.00", "MIID": f"XCMT {insert}",
                "coolant": True, "ratio": 2.25,
            })
    for m in re.finditer(r"XCMT (\w{6})([RL]?) TC\s+\.(\d+)\s+\.(\d+)\s+\.(\d+)\s+\.(\d+)", text(pdf, 5)):
        code, hand, _, _, thickness, radius = m.groups()
        pages = [n for n, insert in enumerate(inserts, 1) if code.startswith(insert)]
        if not pages:
            raise SystemExit(f"Płytka {code} bez narzędzia")
        items.append({"type": "insert", "code": f"XCMT {code}{hand} TC", "page": 5, "family": "Płytki T-Cap",
                      "S": mm("0." + thickness), "RE": mm("0." + radius), "grades": ["TT9030", "TT8020"],
                      "tool_pages": pages})
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "drills", "maker": "Ingersoll", "source": pdf.rsplit("/", 1)[-1], "items": items}, f,
                  ensure_ascii=False, indent=1)
    for item in items:
        print(item["type"], item["code"], item.get("DC", ""), item.get("DCONMS", ""), item.get("MIID", ""),
              item.get("S", ""), item.get("RE", ""))


if __name__ == "__main__":
    main(*sys.argv[1:3])

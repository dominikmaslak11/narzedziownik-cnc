#!/usr/bin/env python3
"""Frezy monolityczne THM z katalogu TOOLS (Wrocław) 2024: tabele wymiarów serii i parametry skrawania (PDF z warstwą tekstu).

Użycie: python3 -I tools_frezy.py TOOLS_KATALOG_2024.pdf WYNIK.json
Wynik w formacie „endmills” (jak morse_frezy.py): tools z „table_group” i tables z wierszami materiał → Vc, fz wg średnicy.
Posuw w katalogu jest podany dla pojedynczych średnic (D1,0 … D20,0), więc pasmo to „10-10”.
Dane chronione prawem autorskim: tylko lokalnie.
"""
import json
import os
import re
import subprocess
import sys

NUM = re.compile(r"^-?\d+(?:,\d+)?$")
ISO = [("nierdzew", "M"), ("stainless", "M"), ("żeliwo", "K"), ("cast iron", "K"), ("ductil", "K"), ("nieżelaz", "N"),
       ("alu", "N"), ("hartow", "H"), ("stal", "P"), ("steel", "P"), ("titan", "S"), ("tytan", "S"), ("inconel", "S")]


def to_float(text):
    return float(text.replace(",", "."))


def iso_of(name):
    low = name.lower()
    return next((letter for key, letter in ISO if key in low), "")


def pages(pdf):
    out = subprocess.run(["pdftotext", "-layout", pdf, "-"], capture_output=True, check=True).stdout.decode("utf-8", "replace")
    return out.split("\f")


def words(line):
    return [(m.start(), m.end(), m.group()) for m in re.finditer(r"\S+", line)]


def series_of(title):
    after = title.split(":", 1)[1] if ":" in title else title
    return sorted({"THM" + m for m in re.findall(r"(\d{3}(?:\.\d)?(?:LH)?)", after)})


def operation(lines, i):
    for back in lines[max(0, i - 6):i][::-1]:
        low = back.lower()
        if "pełne" in low or "rowk" in low or "slot" in low:
            return "Slotting"
        if "boczne" in low or "side" in low:
            return "Side milling"
        if "zgrubn" in low or "rough" in low:
            return "Roughing"
        if "wykończ" in low or "finish" in low:
            return "Finishing"
    return "General"


def parse_cutting(lines, number):
    groups = []
    title = None
    for i, line in enumerate(lines):
        if re.search(r"(end mills|ball|toroid|frezy).*THM\s*\d", line, re.I) and ":" in line:
            title = line.strip()
        head = re.findall(r"D(\d+),0", line)
        if not head or "Vc" not in line or title is None:
            continue
        diameters = [int(d) for d in head]
        rows = []
        for row in lines[i + 1:]:
            m = re.match(r"^\s*(.+?)\s{2,}(\d+)-(\d+)\s+((?:\d+,\d+\s*)+)", row)
            if not m:
                break
            fz = [to_float(x) for x in m[4].split()]
            if len(fz) != len(diameters):
                continue
            name = re.sub(r"\s+", " ", m[1]).strip()
            rows.append({"op": operation(lines, i), "material": name, "iso": iso_of(name), "vc": [float(m[2]), float(m[3])],
                         "page": number, "fz": {f"{d}-{d}": [v, v] for d, v in zip(diameters, fz)}})
        if rows:
            groups.append({"series": series_of(title), "tables": rows})
    return groups


def parse_tools(lines, number):
    tools = []
    for i, line in enumerate(lines):
        names = [w[2] for w in words(line)]
        if not ("Kod" in names and "Z" in names and "D" in " ".join(names)):
            continue
        head = words(line)
        columns = {}
        for k, w in enumerate(head):
            if w[2] in ("D", "d", "l", "l1", "L", "Z", "R", "r") or w[2].startswith("R"):
                if w[2] in ("D", "d", "l", "l1", "L", "Z", "R", "r"):
                    columns[w[2]] = (w[0] + w[1]) / 2
        for row in lines[i + 1:]:
            toks = words(row)
            if not toks or not toks[0][2].startswith("THM"):
                if toks and toks[0][2] == "KIT":
                    continue
                if toks and not re.match(r"^\s*(KIT|THM)", row):
                    break
                continue
            code = toks[0][2]
            record = {}
            for t in toks[1:]:
                if not NUM.match(t[2]):
                    continue
                centre = (t[0] + t[1]) / 2
                name, distance = min(((n, abs(c - centre)) for n, c in columns.items()), key=lambda x: x[1])
                if distance < 12 and name not in record:
                    record[name] = to_float(t[2])
            if "D" not in record or "Z" not in record:
                continue
            series = re.match(r"^(THM\d{3}(?:\.\d)?(?:LH)?)", code)
            tool = {"code": code, "family": series[1] if series else code, "description": "", "page": number,
                    "DC": record["D"], "NOF": record["Z"]}
            for key, name in (("DCONMS", "d"), ("APMX", "l"), ("OAL", "L")):
                if name in record:
                    tool[key] = record[name]
            if "l1" in record:
                tool["LU"] = record["l1"]
            rad = re.search(r"-(?:R|CR)(\d{2})(?=-|$)", code)
            if rad:
                tool["RE"] = int(rad[1]) / 10
            tools.append(tool)
        break
    return tools


def main(pdf, out):
    tools, groups = [], []
    for number, text in enumerate(pages(pdf), 1):
        lines = [l for l in text.splitlines() if l.strip()]
        tools += parse_tools(lines, number)
        groups += parse_cutting(lines, number)
    # grupy o tych samych seriach łączymy w jedną tabelę (boczne + pełne)
    merged = {}
    for g in groups:
        merged.setdefault(tuple(g["series"]), []).extend(g["tables"])
    final = [{"series": list(s), "tables": t} for s, t in merged.items()]
    for tool in tools:
        for k, g in enumerate(final):
            if tool["family"] in g["series"]:
                tool["table_group"] = k
                break
    print("narzędzia:", len(tools), "dwupiórowe:", sum(t["NOF"] == 2 for t in tools), "grupy:", len(final),
          "bez tabeli:", sum("table_group" not in t for t in tools))
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "endmills", "maker": "THM (TOOLS)", "source": os.path.basename(pdf), "page_base": "PDF", "tools": tools,
                   "materials": [], "guide": [], "priorities": [], "tables": final}, f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(*sys.argv[1:3])

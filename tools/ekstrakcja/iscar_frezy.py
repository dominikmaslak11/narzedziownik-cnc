#!/usr/bin/env python3
"""Frezy palcowe z węglika Iscar z katalogu Milling (PDF z warstwą tekstu).

Użycie: python3 -I iscar_frezy.py MILLING_CATALOG.pdf WYNIK.json
Wynik (kind "endmills"):
  tools      – frezy: kod, rodzina, opis, strona, wymiary (DC, DCONMS, APMX, LU, OAL, RE), liczba piór NOF, gatunki, fz z katalogu
  materials  – „Recommended Cutting Parameters to Start” (strona 218): Vc oraz fz jako ułamek średnicy dla numeru materiału
  guide      – tabele z przewodnika wyboru (strony 117–126): Vc i fz dla zgrubnej, półwykańczającej i wykańczającej, wg grupy materiałów
  priorities – kolejność zalecanych frezów dla grupy ISO i rodzaju obróbki
Wynik zawiera dane chronione prawem autorskim: trzymać lokalnie, nie publikować.
"""
import json
import os
import re
import subprocess
import sys

TOOL_PAGES = range(130, 216)
GUIDE_PAGES = range(117, 129)
START_PAGE = 218
RANGE = re.compile(r"(?<![\d.])(\d+(?:\.\d+)?)-(\d+(?:\.\d+)?)(?![\d.])")
GRADE = re.compile(r"^(IC\d{2,4}|SP\d{2}[A-Z]*|IC\w+)$")
NUMERIC_COLUMNS = {"DC", "DCONMS", "APMX", "LU", "OAL", "RE", "NOF", "DN", "FHA", "CHW", "RMPX°", "PRFRAD", "RE_2"}
DRAWING_WORDS = {"DC", "DCONMS", "APMX", "LU", "OAL", "FHA", "DN", "RE", "CHW", "x", "45°", "Dimensions", "Recommended",
                 "Machining", "Data", "fz", "Tough", "Hard", "(mm/t)", "Continued"}
ISO_NAMES = {"P": "stal", "M": "stal nierdzewna", "K": "żeliwo", "N": "metale nieżelazne", "S": "stopy żaroodporne i tytan", "H": "materiały twarde"}
# Numery materiałów z tabeli startowej -> nazwa po polsku (kolejność jak w katalogu, strona 218).
MATERIAL_NAMES = {
    1: ("P", "stal niestopowa <0,25 %C, wyżarzona"), 2: ("P", "stal niestopowa ≥0,25 %C, wyżarzona"),
    3: ("P", "stal niestopowa <0,55 %C, ulepszona"), 4: ("P", "stal niestopowa ≥0,55 %C, wyżarzona"),
    5: ("P", "stal niestopowa ≥0,55 %C, ulepszona"), 6: ("P", "stal niskostopowa, wyżarzona"),
    7: ("P", "stal niskostopowa, ulepszona 930 N/mm²"), 8: ("P", "stal niskostopowa, ulepszona 1000 N/mm²"),
    9: ("P", "stal niskostopowa, ulepszona 1200 N/mm²"), 10: ("P", "stal wysokostopowa i narzędziowa, wyżarzona"),
    11: ("P", "stal wysokostopowa i narzędziowa, ulepszona"), 12: ("M", "stal nierdzewna ferrytyczna/martenzytyczna, wyżarzona"),
    13: ("M", "stal nierdzewna martenzytyczna"), 14: ("M", "stal nierdzewna austenityczna"),
    15: ("K", "żeliwo szare, ferrytyczno-perlityczne"), 16: ("K", "żeliwo szare, perlityczne"),
    17: ("K", "żeliwo sferoidalne, ferrytyczne"), 18: ("K", "żeliwo sferoidalne, perlityczne"),
    19: ("K", "żeliwo ciągliwe, ferrytyczne"), 20: ("K", "żeliwo ciągliwe, perlityczne"),
    31: ("S", "stopy żaroodporne na bazie żelaza, wyżarzone"), 32: ("S", "stopy żaroodporne na bazie żelaza, utwardzone"),
    33: ("S", "stopy żaroodporne Ni/Co, wyżarzone"), 34: ("S", "stopy żaroodporne Ni/Co, utwardzone"),
    35: ("S", "stopy żaroodporne Ni/Co, odlewane"), 36: ("S", "tytan czysty"), 37: ("S", "stopy tytanu alfa+beta"),
    38: ("H", "stal hartowana 55 HRC"), 40: ("H", "żeliwo utwardzone (chilled)"), 41: ("H", "żeliwo hartowane 55 HRC"),
}


def page_text(pdf, number):
    return subprocess.run(["pdftotext", "-layout", "-f", str(number), "-l", str(number), pdf, "-"],
                          capture_output=True, check=True).stdout.decode("utf-8", "replace")


def tokens(line):
    return [(m.start(), m.end(), m[0]) for m in re.finditer(r"\S+", line)]


def center(t):
    return (t[0] + t[1]) / 2


def family_title(block):
    """Nazwa rodziny i opis: wiersze tuż nad tabelą, w lewej kolumnie, bez podpisów rysunku."""
    parts = []
    for line in block:
        if "Designation" in line:
            break
        left = line[:75].strip()
        if not left or line.strip() in ("SOLID CARBIDE ENDMILLS", "Continued"):
            continue
        words = left.split()
        if all(w in DRAWING_WORDS or re.fullmatch(r"[a-z]\d?°?|\d+°|º", w) for w in words):
            continue
        # tylko wiersze zaczynające się w lewej kolumnie opisu
        if len(line) - len(line.lstrip()) > 30:
            continue
        parts.append(left)
    return parts


def parse_tools(pdf):
    tools = []
    for number in TOOL_PAGES:
        lines = page_text(pdf, number).splitlines()
        i = 0
        while i < len(lines):
            if "Designation" not in lines[i] or "DC" not in lines[i]:
                i += 1
                continue
            start = max(0, i - 24)
            # blok nad nagłówkiem sięga do końca poprzedniej tabeli (przypisów)
            for k in range(i - 1, start - 1, -1):
                if re.match(r"\s*\(\d\)|\s*•", lines[k]):
                    start = k + 1
                    break
            title = family_title(lines[start:i + 1])
            header = tokens(lines[i])
            names = [(center(t), re.sub(r"\(\d\)$", "", t[2])) for t in header if t[2] != "Designation"]
            grade_columns = [c for c in names if GRADE.match(c[1])]
            # nagłówek gatunków bywa wiersz wyżej
            for t in (tokens(lines[i - 1]) if i else []):
                if GRADE.match(t[2]) and t[2] not in [c[1] for c in grade_columns]:
                    grade_columns.append((center(t), t[2]))
            data_names = [c[1] for c in names if not GRADE.match(c[1])]
            data_names = [n for n in data_names if n not in ("fz", "(mm/t)", "Recommended", "Machining", "Data", "Tough", "Hard", "1")]
            i += 1
            while i < len(lines):
                line = lines[i]
                if not line.strip():
                    i += 1
                    if i < len(lines) and not lines[i].strip():
                        break
                    continue
                if re.match(r"\s*(•|\(\d\)|For )", line):
                    break
                toks = tokens(line)
                m = re.match(r"\s*([A-Z][A-Z0-9-]*[A-Z0-9]*)\s+(\S+)", line)
                if not m or not re.match(r"^\d", m[2]) or len(toks) < 6:
                    i += 1
                    continue
                # oznaczenie to wszystko przed pierwszą liczbą z dwoma miejscami po przecinku (pierwszy wymiar)
                first = next((t for t in toks if re.fullmatch(r"-?\d+\.\d\d", t[2]) and t[0] > m.end(1)), None)
                if first is None:
                    i += 1
                    continue
                end = first[0]
                code = line[m.start(1):end].strip()
                after = [t for t in toks if t[0] >= end]
                chunks = [re.split(r"\s{2,}", line_)[0].strip() for line_ in title]
                index = next((n for n, c in enumerate(chunks) if re.fullmatch(r"E[A-Z0-9]*[/-][A-Z0-9/-]+(?: \([^)]*\))?", c)), None)
                named = index is not None
                if named:
                    chunks = chunks[index:]
                # oznaczenie bez spacji (np. EC020B07-2C03): rodzinę podaje tytuł tabeli (np. EC/ECC-A-2)
                family = chunks[0] if " " not in code and named else m[1]
                record = {"code": code, "family": family,
                          "description": " ".join(chunks[1:] if named else chunks),
                          "page": number, "grades": []}
                for t in after:
                    if t[2] == "•" and grade_columns:
                        record["grades"].append(min(grade_columns, key=lambda c: abs(c[0] - center(t)))[1])
                values = [t[2] for t in after if t[2] != "•" and not RANGE.fullmatch(t[2])]
                if len(values) >= len(data_names):
                    # wiersz kompletny: wartości idą w kolejności kolumn (położenie w tekście przesuwa się przy długich oznaczeniach)
                    for name, value in zip(data_names, values):
                        if name in NUMERIC_COLUMNS and re.fullmatch(r"-?\d+(?:\.\d+)?", value):
                            record[name] = float(value)
                else:
                    numeric = [c for c in names if c[1] in NUMERIC_COLUMNS]
                    taken = set()
                    for t in after:
                        if t[2] == "•" or not re.fullmatch(r"-?\d+(?:\.\d+)?", t[2]):
                            continue
                        column = min(numeric, key=lambda c: abs(c[0] - center(t)), default=None)
                        if column and abs(column[0] - center(t)) <= 5 and column[1] not in taken:
                            taken.add(column[1])
                            record[column[1]] = float(t[2])
                if "NOF" not in record and m[1] == "ECD-S2":
                    record["NOF"] = 2.0  # frez fazujący z dwoma ostrzami: liczba z przewodnika wyboru (ZEFF 2), tabela nie ma kolumny
                fz = re.search(r"(\d\.\d+)-(\d\.\d+)\s*$", line)
                if fz:
                    record["fz"] = f"{fz[1]}–{fz[2]}"
                if "NOF" in record and "DC" in record and record["NOF"] == int(record["NOF"]) and 0 < record["DC"] <= 100:
                    tools.append(record)
                else:
                    print(f"strona {number}: {code}: brak DC/NOF {sorted(record)}", file=sys.stderr)
                i += 1
    return tools


def clean_label(text):
    return re.sub(r"\([^)]*\)", " ", text)


def parse_guide(pdf):
    guide, priorities = [], []
    iso = None
    for number in GUIDE_PAGES:
        lines = page_text(pdf, number).splitlines()
        stage = None
        block = None

        def flush():
            nonlocal block
            if not block or not iso:
                block = None
                return
            rows = block["rows"]
            if len(rows) < 4:
                block = None
                return
            groups = [g for g in rows[0][1]]
            lines_ = rows[1:]
            vc = [r for r in lines_ if r[0] == "vc"]
            vc_hard = [r for r in lines_ if r[0] == "vc2"]
            fz = {r[0]: r for r in lines_ if r[0].startswith("fz")}
            if len(vc) != 1 or len(fz) < 3 or any(len(r[1]) != len(groups) for r in vc + list(fz.values())):
                print(f"strona {number}: pominięty blok {iso} {block['stage']}: {[(r[0], len(r[1])) for r in rows]}", file=sys.stderr)
                block = None
                return
            for index, group in enumerate(groups):
                entry = {"iso": iso, "stage": block["stage"], "group": group, "page": number,
                         "vc": vc[0][1][index], "fz": {k: v[1][index] for k, v in fz.items()}}
                if vc_hard:
                    entry["vc_coated"] = vc_hard[0][1][index]
                guide.append(entry)
            block = None

        for k, line in enumerate(lines):
            head = re.match(r"\s*([PMKNSH]) \(([^)]+)\)\s*$", line)
            if head:
                flush()
                iso = head[1]
                continue
            if re.search(r"Tool Selection Priorities", line):
                flush()
                continue
            st = re.search(r"(ROUGH|SEMI-FINISH|FINISH(?: / H\.S\.M)?)\s*:", line)
            if st:
                flush()
                name = {"ROUGH": "rough", "SEMI-FINISH": "semi"}.get(st[1], "finish")
                block = {"stage": name, "rows": [], "pending": ""}
                continue
            if block is None:
                continue
            label = re.sub(r"\b(ap|AE)\b", " ", clean_label(line))
            found = re.findall(r"\d+(?:\.\d+)?(?:-\d+(?:\.\d+)?)?", label)
            if "Material Group" in line or not found:
                if re.search(r"Vc|Fz", line):
                    block["pending"] = line
                continue
            text = block["pending"] + " " + line
            ranges = [[float(a), float(b)] if "." in a + b else [int(a), int(b)] for a, b in (m.groups() for m in RANGE.finditer(label))]
            tail = [t for t in re.split(r"\s{2,}", label.strip())]
            if not block["rows"]:
                # wiersz z numerami grup materiałów (np. „1-4 5 6-7”): liczby całkowite, bez ułamków
                groups = re.findall(r"\d+(?:-\d+)?", label)
                if "." not in label and re.fullmatch(r"[\d\s-]+", label.strip()) and all(int(x.split("-")[0]) <= 41 for x in groups):
                    block["rows"].append(("groups", groups))
                continue
            kind = None
            if re.search(r"IC902", text):
                kind = "vc2"
            elif re.search(r"Vc", text):
                kind = "vc"
            else:
                fzm = re.search(r"Fz\s*\(\s*Ø\s*(\d+)\s*[–-]", text)
                if fzm:
                    kind = f"fz{fzm[1]}"
            # wartości całe w wierszu: wszystkie zakresy, także pojedyncze liczby bez myślnika nie występują
            values = [[float(m[1]), float(m[2])] for m in RANGE.finditer(label)]
            if kind:
                block["rows"].append((kind, values))
            block["pending"] = ""
        flush()
        # priorytety narzędzi
        iso_here = None
        for k, line in enumerate(lines):
            head = re.match(r"\s*([PMKNSH]) \(([^)]+)\)\s*$", line)
            if head:
                iso_here = head[1]
            if "Tool Selection Priorities" in line:
                for row in lines[k + 1:k + 14]:
                    m = re.match(r"\s*([A-Z][A-Z0-9/.-]+)\s+(-|\d)\s+(-|\d)\s+(-|\d)\s*$", row)
                    if m:
                        priorities.append({"iso": iso_here, "tool": m[1], "page": number,
                                           **{s: (None if v == "-" else int(v)) for s, v in zip(("rough", "semi", "finish"), m.groups()[1:])}})
    return guide, priorities


def parse_start(pdf):
    text = page_text(pdf, START_PAGE)
    materials = []
    for line in text.splitlines():
        m = re.search(r"\s(\d{1,2})\s+(\d+)-(\d+)\s+(0\.\d+)-(0\.\d+)xD\s+(0\.\d+)xD\s*$", line)
        if not m or int(m[1]) not in MATERIAL_NAMES:
            continue
        iso, name = MATERIAL_NAMES[int(m[1])]
        materials.append({"no": int(m[1]), "iso": iso, "name": name, "vc": [int(m[2]), int(m[3])],
                          "fz": [float(m[4]), float(m[5])], "fz_start": float(m[6])})
    return materials


def main(pdf, out):
    tools = parse_tools(pdf)
    guide, priorities = parse_guide(pdf)
    materials = parse_start(pdf)
    seen, unique = set(), []
    for t in tools:
        key = (t["code"], t["page"])
        if key not in seen:
            seen.add(key)
            unique.append(t)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "endmills", "maker": "Iscar", "source": os.path.basename(pdf), "page_base": "PDF",
                   "tools": unique, "materials": materials, "guide": guide, "priorities": priorities,
                   "iso_names": ISO_NAMES}, f, ensure_ascii=False, indent=1)
    flutes = {}
    for t in unique:
        flutes[int(t["NOF"])] = flutes.get(int(t["NOF"]), 0) + 1
    print("frezy:", len(unique), "piór:", sorted(flutes.items()), "materiały:", len(materials),
          "przewodnik:", len(guide), "priorytety:", len(priorities))


if __name__ == "__main__":
    main(*sys.argv[1:3])

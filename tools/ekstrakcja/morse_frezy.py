#!/usr/bin/env python3
"""Frezy monolityczne z węglika Morse Cutting Tools (katalog „Solid Carbide Endmills 2022, Metric”, PDF z warstwą tekstu).

Użycie: python3 -I morse_frezy.py MORSE_METRIC_2022.pdf WYNIK.json
Wynik ma ten sam format co iscar_frezy.json (kind "endmills"), a zamiast przewodnika wyboru ma „tables”: tabele
parametrów skrawania przy seriach (Vc, ap, ae i posuw na ząb wg pasma średnic). Tabela należy do narzędzi opisanych
na stronach od poprzedniej tabeli. Dane chronione prawem autorskim: tylko lokalnie.
"""
import json
import os
import re
import subprocess
import sys

FIRST_PAGE, LAST_PAGE = 10, 85  # frezy palcowe; dalej wiertła i frezy do gwintów
RANGE = re.compile(r"(?<![\d.])(\d*\.?\d+)\s*-\s*(\d*\.?\d+)(?![\d.])")
ISO = [("stainless", "M"), ("cast iron", "K"), ("alumin", "N"), ("brass", "N"), ("copper", "N"), ("titanium", "S"),
       ("inconel", "S"), ("hard", "H"), ("steel", "P")]


def iso_of(name):
    low = name.lower()
    return next((letter for key, letter in ISO if key in low), "")


def pages(pdf):
    out = subprocess.run(["pdftotext", "-layout", pdf, "-"], capture_output=True, check=True).stdout.decode("utf-8", "replace")
    return out.split("\f")


def words(line):
    return [(m.start(), m.end(), m.group()) for m in re.finditer(r"\S+", line)]


def series_name(lines):
    for i, line in enumerate(lines[:6]):
        if line.strip() == "Series" and i + 1 < len(lines):
            return re.sub(r"\s*\(cont\.?\)\s*|\s*\[cont\.\]\s*", "", lines[i + 1].split("   ")[0].strip(), flags=re.I)
    return None


def num(text):
    try:
        return float(text)
    except ValueError:
        return None


def parse_rows(lines, series, number, description):
    """Wiersze tabeli narzędzi: kolumny liczbowe przypisane do nagłówka po środku słowa."""
    tools = []
    for i, line in enumerate(lines):
        names = [w[2] for w in words(line)]
        if not ("DC" in names and "Shank" in names and ("NOF" in names or "Flutes" in names)):
            continue
        head = words(line)
        shank_index = next(k for k, w in enumerate(head) if w[2] == "Shank")
        # nagłówki liczbowe (przed „Shank”); kolumny po „Shank” to kody (z promieniem w nazwie albo z powłoką)
        numeric = [(k, (w[0] + w[1]) / 2) for k, w in enumerate(head[:shank_index]) if w[2] in
                   ("DC", "APMX", "LU", "DCONMS", "NOF", "OAL", "RE", "CHW", "Corner")]
        columns = {head[k][2]: c for k, c in numeric}
        shank_x = (head[shank_index][0] + head[shank_index][1]) / 2
        after = head[shank_index + 1:]
        radii, flutes = {}, {}
        for k, w in enumerate(after):
            if w[2] == "Flutes" and k and after[k - 1][2].isdigit():
                flutes[(after[k - 1][0] + w[1]) / 2] = float(after[k - 1][2])
        for w in after:
            r = re.match(r"^R(\d*\.?\d+)", w[2])
            if r:
                radii[(w[0] + w[1]) / 2] = float(r[1])
            elif w[2] == "Square":
                radii[(w[0] + w[1]) / 2] = 0.0
        for row in lines[i + 1:]:
            toks = words(row)
            if not toks:
                continue
            letter = next((t for t in toks if t[2] in ("C", "W") and abs((t[0] + t[1]) / 2 - shank_x) < 8), None)
            if letter is None:
                if re.match(r"^\s*(\d|-)", row) is None:
                    break
                continue
            record = {}
            for t in toks:
                if t[1] > letter[0]:
                    break
                value = num(t[2].lstrip("R"))
                if value is None:
                    continue
                centre = (t[0] + t[1]) / 2
                name, distance = min(((n, abs(c - centre)) for n, c in columns.items()), key=lambda x: x[1])
                if distance < 14 and name not in record:
                    record[name] = value
            codes = [t for t in toks if t[0] > letter[1] and re.fullmatch(r"\d{7}", t[2])]
            if "DC" not in record or ("NOF" not in record and not flutes) or not codes:
                continue
            for code in codes:
                if flutes:
                    record["NOF"] = min(flutes.items(), key=lambda kv: abs(kv[0] - (code[0] + code[1]) / 2))[1]
                radius = record.get("RE", record.get("Corner"))
                if radii:
                    centre = (code[0] + code[1]) / 2
                    radius = min(radii.items(), key=lambda kv: abs(kv[0] - centre))[1]
                tool = {"code": code[2], "family": series, "description": "; ".join(x for x in (description, "trzpień walcowy" if letter[2] == "C" else "trzpień Weldon") if x),
                        "page": number, "DC": record["DC"], "NOF": record["NOF"]}
                for key, name in (("APMX", "APMX"), ("LU", "LU"), ("DCONMS", "DCONMS"), ("OAL", "OAL")):
                    if name in record:
                        tool[key] = record[name]
                if radius:
                    tool["RE"] = radius
                if "CHW" in record:
                    tool["CHW"] = record["CHW"]
                tools.append(tool)
        break
    return tools


def band_of(label):
    m = re.findall(r"\d+(?:\.\d+)?", label)
    if "<" in label and m:
        return f"0-{m[0]}"
    if len(m) == 1:
        return f"{m[0]}-"  # „Ø16” w tabeli oznacza średnice od 16 mm wzwyż
    return f"{m[0]}-{m[1]}" if len(m) >= 2 else None


def parse_tables(lines, number):
    """Tabele parametrów: nagłówek z „Vc” albo „Cutting Speed”, potem wiersze materiałów."""
    result = []
    for i, line in enumerate(lines):
        if not re.search(r"Vc \(m/min\)|Cutting Speed", line, re.I):
            continue
        starts = [m.start() for m in re.finditer(r"Vc \(m/min\)", line)]
        slotting = len(starts) >= 2
        cut = starts[1] if slotting else len(line)

        def bands_in(text):
            found = [band_of(b) for b in re.findall(r"Ø\s*(?:<\s*\d+(?:\.\d+)?|\d+(?:\.\d+)?\s*-\s*\d+(?:\.\d+)?|\d+(?:\.\d+)?(?![\d.]))", text)]
            return [b for b in found if b]

        bands = bands_in(line[:cut])
        bands2 = bands_in(line[cut:]) if slotting else []
        if not bands:
            continue
        title = "General" if re.search(r"Cutting Speed", line) else "Side milling"
        for back in lines[max(0, i - 7):i][::-1]:
            low = back.lower()
            if title == "General":
                break
            if "sotting" in low or "slotting" in low:
                title = "Slotting"
                break
            if "high speed" in low:
                title = "HSM"
                break
        if title != "General" and ("sotting" in line.lower() or "slotting" in line.lower()):
            title = "Slotting"
        for row in lines[i + 1:]:
            if not row.strip() or re.match(r"^\s*(ap|ae|Side|Slot|Cutting Data|SOLID|\d+\s*$)", row):
                break
            label = re.match(r"^\s*([A-Za-z][A-Za-z ()<>=.0-9-]*?)\s{2,}", row)
            if not label:
                break
            name = label[1].strip()
            found = [(m.start() + label.end(), float(m[1]), float(m[2])) for m in RANGE.finditer(row[label.end():])]
            if not found:
                continue
            # liczba zakresów musi dokładnie pasować do nagłówka; inaczej nie wiadomo, której średnicy brakuje
            if slotting:
                first = [(a, b) for x, a, b in found if x < cut - 6]
                second = [(a, b) for x, a, b in found if x >= cut - 6]
                if len(first) != 1 + len(bands) or len(second) != 1 + len(bands2):
                    continue
                parts = [("Side milling", first, bands), ("Slotting", second, bands2)]
            else:
                ranges = [(a, b) for _, a, b in found]
                if len(ranges) != 1 + len(bands):
                    continue
                parts = [(title, ranges, bands)]
            for op, rr, op_bands in parts:
                vc, fz = rr[0], rr[1:]
                # literówki w katalogu (np. „0.08-0.012”) pomijamy zamiast zgadywać
                fz_ok = {b: list(v) for b, v in zip(op_bands, fz) if v[0] <= v[1]}
                if vc[0] <= vc[1] and fz_ok:
                    result.append({"op": op, "material": name, "iso": iso_of(name), "vc": list(vc), "page": number, "fz": fz_ok})
    return result


def main(pdf, out):
    tools, tables, groups = [], [], []
    pending, series, description = [], "", ""
    for number, text in enumerate(pages(pdf), 1):
        if number < FIRST_PAGE or number > LAST_PAGE:
            continue
        lines = [l for l in text.splitlines() if l.strip()]
        found = series_name(lines)
        if found:
            series = found
        bullets = [l.strip().lstrip("•").strip() for l in lines[:12] if l.strip().startswith("•")]
        if bullets or found:
            description = ", ".join(re.sub(r"\s{2,}.*", "", b) for b in bullets)
        rows = parse_rows(lines, series, number, description)
        tools += rows
        pending += rows
        page_tables = parse_tables(lines, number)
        if page_tables:
            group = {"series": sorted({t["family"] for t in pending}), "tables": page_tables}
            for t in pending:
                t["table_group"] = len(groups)
            groups.append(group)
            pending = []
    print("narzędzia:", len(tools), "dwupiórowe:", sum(t["NOF"] == 2 for t in tools), "grupy tabel:", len(groups),
          "bez tabeli:", sum("table_group" not in t for t in tools))
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"kind": "endmills", "maker": "Morse", "source": os.path.basename(pdf), "page_base": "PDF", "tools": tools,
                   "materials": [], "guide": [], "priorities": [], "tables": groups}, f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main(*sys.argv[1:3])

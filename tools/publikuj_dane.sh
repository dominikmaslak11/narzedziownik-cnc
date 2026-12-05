#!/bin/sh
# Wysyła pliki danych z katalogów do PRYWATNEGO repozytorium, z którego pobiera je aplikacja.
# Nigdy nie wysyła niczego, jeśli repozytorium nie jest prywatne.
set -eu
REPO=dominikmaslak11/narzedziownik-cnc-dane
BASE="$HOME/narzedziownik-cnc-dane/baza"
CLONE="$HOME/narzedziownik-cnc-dane/repo"
[ "$(gh repo view "$REPO" --json isPrivate --jq .isPrivate)" = "true" ] || {
  echo "STOP: $REPO nie jest prywatne albo nie istnieje."; exit 1; }
[ -d "$CLONE/.git" ] || gh repo clone "$REPO" "$CLONE" -- -q
cd "$CLONE"
git config user.email "63723973+dominikmaslak11@users.noreply.github.com"
if git rev-parse -q --verify HEAD >/dev/null; then git pull -q --ff-only; fi
# Tylko te pliki; próbki z wycinkami katalogów zostają na laptopie.
for f in sandvik_toczenie.json predkosci.json materialy.json lamacze.json iscar_wiertla.json akko_wiertla.json tcap_ingersoll.json tcap_taegutec.json horn_mini.json czesci_akko.json czesci_horn.json czesci_iscar.json czesci_kennametal.json gwinty.json wiercenie_iscar.json hss_hartner.json wiercenie_narzedzia.json taegutec_rowki.json tcap_parametry.json taegutec_toczenie.json karty_materialow.json iscar_toczenie.json iscar_frezy.json sandvik_frezy_skladane.json morse_frezy.json tools_frezy.json; do
  python3 -I -c 'import json,sys; json.load(open(sys.argv[1]))' "$BASE/$f"
  cp "$BASE/$f" "$f"
  git add "$f"
done
if [ ! -f README.md ]; then
  printf '# Dane dla Narzędziownika CNC\n\nPrywatne. Dane wyciągnięte z katalogów producentów, chronione prawem autorskim.\nNie udostępniać i nie zmieniać widoczności repozytorium na publiczną.\n' > README.md
  git add README.md
fi
if git diff --cached --quiet; then echo "Dane bez zmian."; exit 0; fi
git commit -q -m "Aktualizacja danych"
git push -q -u origin HEAD
echo "Wysłano dane do $REPO"

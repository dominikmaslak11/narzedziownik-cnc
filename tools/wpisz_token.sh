#!/bin/sh
# Wpisuje token na telefonie przez kabel, bez przepisywania. Uruchom we WŁASNYM terminalu.
# Przedtem w aplikacji: Katalog -> dotknij pola „Token”. Telefony Xiaomi mogą blokować wpisywanie.
# Użycie: tools/wpisz_token.sh [numer_seryjny_z_adb_devices]
set -eu
printf 'Wklej token (nie będzie widoczny) i naciśnij Enter: '
stty -echo; trap 'stty echo' EXIT INT TERM
read -r TOKEN
stty echo; echo
case "$TOKEN" in
  *[!A-Za-z0-9_-]*|"") echo "To nie wygląda na token GitHuba."; exit 1 ;;
esac
# Polecenie idzie wejściem standardowym, żeby token nie trafił do dziennika telefonu ani listy procesów.
printf 'input text %s\nexit\n' "$TOKEN" | adb ${1:+-s "$1"} shell >/dev/null
echo "Wpisano. Dotknij w aplikacji „Zapisz token”."

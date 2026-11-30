# Narzędziownik CNC

Aplikacja na Androida pomagająca tokarzom i frezerom CNC dobierać narzędzia skrawające.

## Stan

Wersja 0.1: szkielet i automatyczna aktualizacja z GitHub Releases.

| Wersja | Zakres |
|---|---|
| 0.2 | Kreator (toczenie, gwinty), dekoder ISO, rysunki płytek, kalkulatory |
| 0.3 | Skaner: kody kreskowe, QR, Data Matrix, OCR etykiet |
| 0.4 | Dane katalogowe (na start Sandvik, Iscar, Kennametal), wyszukiwarka |
| 0.5 | Frezowanie, przecinanie, systemy firmowe |
| 0.6 | Asystent AI |

## Dane katalogowe

Repozytorium zawiera wyłącznie kod. Katalogi producentów, ich grafiki i dane z nich
są chronione prawem autorskim i nie są tu publikowane.

## Aktualizacje

Przy starcie aplikacja sprawdza najnowsze wydanie. Nowszą wersję pobiera, weryfikuje
sumę SHA-256 i instaluje. Android może poprosić o potwierdzenie. Bez sieci aplikacja
uruchamia się z ostrzeżeniem.

## Budowanie

    JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew test assembleDebug

Wydanie: podnieś wersję w `version.properties`, zacommituj, wypchnij i uruchom
`scripts/wydaj.sh`. Klucz podpisu jest trzymany poza repozytorium.

# Narzędziownik CNC

Aplikacja na Androida pomagająca tokarzom i frezerom CNC dobierać narzędzia skrawające.

## Stan

Wersja 0.12:

- asystent zapamiętuje Twoje narzędzia (po potwierdzeniu) i rozumie krótkie dopytania,
- opcjonalnie DeepSeek (własny klucz API) tłumaczy swobodne zdania na pytania do danych aplikacji,
- narzędzia Horn Supermini i Mini: rowki, podcięcia, wytaczanie i gwinty w otworach, z doborem oprawki,
- asystent tekstowy (działa na słowach kluczowych i wczytanych danych, bez internetu),
- narzędzia T-Cap i ich płytki,
- wiertła: węglikowe, korpusy, głowice i płytki (dane z katalogu Iscar) z dopasowaniem,
- posuw i głębokość skrawania dla łamaczy wióra Kennametal (w kreatorze i dekoderze),
- wyszukiwarka materiałów: oznaczenie z różnych norm → grupa, opis i prędkości w kreatorze,
- automatyczne pobieranie danych z prywatnego repozytorium (token tylko do odczytu, szyfrowany na telefonie),
- prędkości skrawania z katalogów (Iscar, Kennametal) w kreatorze toczenia, z numerem strony,
- katalog: wyszukiwanie oprawek i płytek oraz dopasowanie według płytki wzorcowej (dane wczytywane z pliku),
- motyw ciemny, jasny i o wysokim kontraście,
- skaner kodów (kreskowe, QR, Data Matrix) i cech z etykiet, także ze zdjęcia,
- pamięć rozpoznanych kodów (tylko na telefonie) i wyszukiwanie online,
- kreator toczenia, wytaczania i gwintów,
- dekoder cech ISO (płytki, noże, wytaczaki) i płytek do gwintów z rysunkami,
- sprawdzanie zgodności płytki z oprawką,
- porównanie kształtów płytek, kalkulatory,
- automatyczna aktualizacja z GitHub Releases.

**Posuw i głębokość skrawania są orientacyjne i nie pochodzą z katalogów; prędkości z katalogu
pojawiają się dopiero po wczytaniu pliku danych.** Przed użyciem
sprawdź dane producenta płytki.

| Wersja | Zakres |
|---|---|
| 0.9 | Płytki i oprawki Iscar i Kennametal |
| 0.5 | Frezowanie, przecinanie, systemy firmowe |
| 0.6 | Asystent AI |

## Skaner i prywatność

Obraz z aparatu jest rozpoznawany na telefonie (Google ML Kit); aplikacja nie wysyła zdjęć.
Biblioteka ML Kit może przesyłać Google dane diagnostyczne o swoim działaniu.
Wyszukiwanie online otwiera przeglądarkę dopiero po dotknięciu przycisku.

## Dane katalogowe

Repozytorium zawiera wyłącznie kod. Katalogi producentów, ich grafiki i dane z nich
są chronione prawem autorskim i nie są tu publikowane.

Programy w `tools/ekstrakcja` tworzą z własnej kopii katalogu plik `.json`, który wczytuje się
w aplikacji („Katalog” → „Wczytaj plik danych”). Pliku nie należy udostępniać dalej.

## Automatyczne dane

`tools/publikuj_dane.sh` wysyła pliki danych do prywatnego repozytorium (odmawia, gdy nie jest prywatne).
W aplikacji: „Katalog” → „Automatyczne pobieranie” → token typu *fine-grained* z dostępem tylko do tego
repozytorium i uprawnieniem *Contents: Read-only*. Przez kabel można go wpisać skryptem
`tools/wpisz_token.sh`.

## DeepSeek

Klucz API wpisuje się w aplikacji (Asystent → DeepSeek) i jest szyfrowany na telefonie. Model nie odpowiada
na pytania: zwraca tylko przeformułowane polecenie, które aplikacja wykonuje na własnych danych. Wysyłana jest
treść pytania i poprzedniego pytania.

## Aktualizacje

Przy starcie aplikacja sprawdza najnowsze wydanie. Nowszą wersję pobiera, weryfikuje
sumę SHA-256 i instaluje. Android może poprosić o potwierdzenie, a gdy instalacja się nie uda,
można dalej pracować na obecnej wersji. Bez sieci aplikacja
uruchamia się z ostrzeżeniem.

## Budowanie

    JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew test assembleDebug

Wydanie: podnieś wersję w `version.properties`, zacommituj, wypchnij i uruchom
`scripts/wydaj.sh`. Klucz podpisu jest trzymany poza repozytorium.

Wersja testowa (`assembleDebug`) instaluje się obok wydania i nie sprawdza aktualizacji.

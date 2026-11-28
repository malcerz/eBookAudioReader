# eBookAudioReader – P0
Natywny prototyp Android (API 29+), w całości offline, bez uprawnienia INTERNET.
Wersja 0.1.0-p0. Nie wymaga komputera do używania.

## Testowanie
GitHub Releases → najnowszy udany prerelease P0 → eBookAudioReader-P0-debug.apk.
APK jest również dostępny w GitHub Actions → Build Android APK → przebieg → Artifacts. Jest to testowy APK podpisany kluczem debug.
Po uruchomieniu dostępny jest tekst demonstracyjny. Dotknij środka ekranu, by otworzyć menu.
Lewa/prawa część ekranu lub gest poziomy: poprzednia/następna strona.
Przytrzymanie słowa wyświetla jego zakres UTF-16 (przygotowanie do synchronizacji).
W menu można otworzyć lokalny TXT UTF-8 (do 8 MiB), zmienić profil, ustawić symulowany otwór.
Trzy niezależne edytowalne profile zapisują kolor tła, szarość fontu, rozmiar, odstępy liter/słów,
interlinię, cztery marginesy, odstęp od aparatu i opcjonalne justowanie.
Tekst i pozycja ostatniej książki pozostają w pamięci prywatnej aplikacji.

## Architektura
- Slots: odejmowanie geometrii wycięć od każdego wiersza; testy jednostkowe.
- ReaderView: natywny Canvas/TextPaint, ICU BreakIterator (PL), zakresy tekstu niezależne od stronicowania.
- Profile: ustawienia lokalne.
- MainActivity: import przez Storage Access Framework, menu, zapis pozycji.
- Wycięcie: DisplayCutout.boundingRects, pełny ekran, dwa niezależne fragmenty wiersza.
  Prostokąt ograniczający otwór + konfigurowalny odstęp; symulacja centralnego otworu.
- Późniejsze formaty i audiobook: osobny model książki, stałe identyfikatory/offsety, WhisperLive.

## Ograniczenia P0
TXT UTF-8, jeden dokument, tekst LTR (polski), trzy profile. Brak automatycznego dzielenia
wyrazów według słownika, formatowania EPUB, ilustracji, biblioteki i audio. Justowanie ograniczone
do dodatkowych odstępów między słowami. Powrót do poprzedniej strony po zmianie układu
rekonstruuje strony z ograniczonego fragmentu tekstu; nie gwarantuje identycznego podziału.
Geometria rzeczywistego wycięcia, jakość typografii i stronicowanie wymagają testu na telefonie.
Nie dodano zewnętrznych silników czytnika ani nie wybrano licencji projektu.

## P1 – polska typografia
Domyślne justowanie, dzielenie polskich wyrazów również przy aparacie. Wzorce TeX (4053 reguły i 20 wyjątków) pochodzą z https://github.com/hyphenation/tex-hyphen, plik hyph-pl.tex, blob 1a3c6c1d3c802a1f5f6ca73fdf9093805fe7b762, licencja MIT w oryginalnym pliku. Łączniki są wyłącznie wizualne; offsety tekstu nie zmieniają się. Końcowe wiersze akapitów oraz pojedyncze słowa nie są rozciągane. Awaryjne łamanie na granicy grafemu dla zbyt szerokich niesłownikowych tokenów.

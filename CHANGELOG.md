# eBookAudioReader – P0
Natywny prototyp Android (API 29+), w całości offline, bez uprawnienia INTERNET.
Wersja 0.1.1-p1. Nie wymaga komputera do używania.

## Testowanie
GitHub Releases → najnowszy udany prerelease P1 → eBookAudioReader-P1-debug.apk.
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
TXT UTF-8, jeden dokument, tekst LTR (polski), trzy profile. Brak formatowania EPUB, ilustracji, biblioteki i audio. Justowanie ograniczone
do dodatkowych odstępów między słowami. Powrót do poprzedniej strony po zmianie układu
rekonstruuje strony z ograniczonego fragmentu tekstu; nie gwarantuje identycznego podziału.
Geometria rzeczywistego wycięcia, jakość typografii i stronicowanie wymagają testu na telefonie.
Nie dodano zewnętrznych silników czytnika ani nie wybrano licencji projektu.

## P1 – polska typografia
Domyślne justowanie, dzielenie polskich wyrazów również przy aparacie. Wzorce TeX (4053 reguły i 20 wyjątków) pochodzą z https://github.com/hyphenation/tex-hyphen, plik hyph-pl.tex, blob 1a3c6c1d3c802a1f5f6ca73fdf9093805fe7b762, licencja MIT w oryginalnym pliku. Łączniki są wyłącznie wizualne; offsety tekstu nie zmieniają się. Końcowe wiersze akapitów oraz pojedyncze słowa nie są rozciągane. Awaryjne łamanie na granicy grafemu dla zbyt szerokich niesłownikowych tokenów.

## P2 – EPUB/MOBI i przewijanie
EPUB 2/3 (HTML/XHTML w kolejności spine), klasyczny MOBI/KF7 (PalmDOC, HUFF/CDIC, bez DRM), TXT UTF-8. Import tekstu bez ilustracji, CSS i formatowania wydawcy; samodzielny KF8/AZW3 jeszcze nieobsługiwany. MOBI HUFF/CDIC zaadaptowano z foliate-js (MIT, John Factotum 2022), licencja w assets. Limit 64 MiB pliku, 16 MiB tekstu. Górne 20% ekranu: poprzednia strona, dolne 20%: następna, środek: menu. Pionowe przesuwanie przesuwa pikselowo tekst między stronami; podczas ruchu stałe wykluczenie aparatu, po puszczeniu reflow do najbliższego wiersza. Bez bezwładności w P2. Suwak szarości 0–255 z próbką. Aktualny APK: eBookAudioReader-P2-debug.apk.

## 0.3.0 – tryb pełnoekranowy i podpis Release
Dotknięcie środka przełącza pełny ekran i tryb z paskami systemowymi oraz dolnym menu (Otwórz, Profil, Ustawienia, Więcej). Menu zajmuje osobne miejsce nad systemową nawigacją, nie zasłania tekstu. Pozycja czytania pozostaje taka sama. Przycisk Wstecz zamyka menu. Góra/dół 20% i gest pionowy bez zmian.
GitHub Actions buduje assembleRelease i testReleaseUnitTest. Publikacja wyłącznie po podpisaniu stałym kluczem i sprawdzeniu certyfikatu. Wymagane repozytoryjne Actions secrets: KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD. Bez nich dostępny jest wyłącznie nieinstalowalny unsigned artifact, bez publikacji w Releases. CI versionCode = 1000 + GITHUB_RUN_NUMBER. Pierwsza instalacja po przejściu z innego podpisu wymaga usunięcia Debug.

## 0.3.1
Dolny pasek: otwórz, profil (długie przytrzymanie: edycja), A−, A+, szukaj, skok procentowy z postępem. Przytrzymanie ostatniej ikony otwiera dodatkowe opcje. Wyszukiwanie ignoruje wielkość liter, zawija się na końcu i podświetla wynik; kolejne wyszukiwanie kontynuuje od poprzedniego wyniku. Postęp jest pozycją początku widocznego tekstu, nie liczbą pikseli ani stron. 100% w oknie skoku otwiera ostatnią stronę. Mniejsze wykluczenie kamery: domyślny odstęp 0,5 dp, eliptyczna geometria kompaktowych wycięć, korekta skali 50–100% w profilu. Prostokątne notche zachowują pełną geometrię. Podczas przeciągania maska jest nieruchoma, po zakończeniu reflow; rzeczywisty rozmiar i układ wymagają testu na telefonie.

## 0.3.2 – numeracja stron
EPUB 3 page-list, EPUB 2 NCX pageList oraz jawne znaczniki epub:type=pagebreak/role=doc-pagebreak (z numerem) zachowywane z offsetami. MOBI obsługuje jawne oznaczenia w HTML, nie importuje osobnych APNX ani osadzonych indeksów Kindle. Jeśli brak metadanych, indeks stron ekranowych wyliczany z pełnoekranowego renderera (profil, rozmiar, wycięcie); liczenie porcjami na wątku UI. Numer strony i procent na ostatniej ikonie, dialog skoku po numerze lub procencie. Własne numery wydawcy mają pierwszeństwo i nie zmieniają się przy zmianie czcionki. Dla wcześniej zaimportowanej książki bez pliku book.pages trzeba ponowić import, aby odczytać metadane. Numeracja ekranowa odnosi się do stron układu od początku, także jeśli użytkownik przewinął środek strony. Nie rozpoznajemy przypadkowych numerów wydrukowanych jako zwykły tekst.

## 0.4.0 – odtwarzacz i konfiguracja Whisper
Pasek: numer strony z lewej, zwarte ikony otwarcia, profilu, A−, A+, wyszukiwania, menu audiobooka, play/pauza, procent z prawej. Oba wskaźniki tekstowe otwierają skok do pozycji. Odtwarzacz lokalny MediaPlayer + MediaSession + foreground service mediaPlayback, folder przez SAF (również podfoldery), naturalna kolejność plików, zapis folderu, utworu, pozycji i prędkości według skrótu tekstu książki. Prędkość 1–2× co 0,05, bez zmiany wysokości głosu w obsługiwanych dekoderach. Obsługa formatów zależna od dekoderów Androida. Ekran Whisper wybiera lokalny plik .bin przez SAF i zapisuje URI; brak silnika transkrypcji i synchronizacji w tej wersji. Brak INTERNET. Testy urządzenia wymagane.

## 0.5.0 – Whisper
Silnik z malcerz/Whisper_live, przypięty commit af2e27ee1976023131c94d886d1a98c707e2c1c0 (whisper.cpp + ggml, JNI, klasy WhisperContext/Lib/Segment/Word, ImportedAudioDecoder i ModelCache). CI pobiera źródła silnika bez zmiany repozytorium WhisperLive. Android NDK 25.2, CMake 3.22.1, arm64-v8a, CPU, maks. 6 wątków jak w WhisperLive. Lokalny model GGML kopiowany do cache przy pierwszym użyciu; transkrypcja aktualnego pliku lub folderu, PCM mono 16 kHz, okna 30 s/2 s overlap, polski. JSONL per plik z offsetami czasowymi słów w ms, identyfikator książki, SHA modelu i metadane pliku. Zapis atomowy po ukończeniu pliku; ponowne uruchomienie pomija ukończone pliki. Przerwanie usuwa tylko nieukończoną transkrypcję. Ekran transkrypcji trzyma ekran włączony; brak gwarancji pracy po wyjściu, brak synchronizacji tekst/audio. Wyniki w prywatnym katalogu aplikacji. Czasy słów są szacowane przez Whisper, w tym fallback z WhisperLive. Brak INTERNET. Test na urządzeniu konieczny.

## 0.6.0 – synchronizacja na żądanie
Dwa kierunki w menu audiobooka. Procent audio wyliczony z długości wszystkich plików; dekoder MediaExtractor seek + PCM crop odczytuje 12-sekundowe próbki. Dopasowanie 3-słowowych kotwic, minimum 5 zgodnych słów, odrzucanie niejednoznacznych powtórzeń; porównanie bez interpunkcji i wielkości liter. Audio→tekst: próbki wokół aktualnego czasu; tekst→audio: start od procentu, naprzemiennie ±1%, interpolacja między zapisanymi punktami; limit 24 prób na operację. Przeskok tylko po potwierdzonym dopasowaniu, audio pozostaje w pauzie. Cache próbek i mapa offsetów w prywatnym katalogu. Jeden kontekst Whisper na operację, wspólna kolejka z pełną transkrypcją. Nie wymaga pełnej transkrypcji. Ograniczenia: dopasowanie wymaga zgodnych wydań, nie gwarantuje sukcesu dla wszystkich nagrań, czasy słów są szacowane, pozycja audio zależy od dekodera. Test na urządzeniu konieczny.

## 0.7.0
Kalibracja zamiast pełnej transkrypcji w menu audiobooka. Dwie próbki 12 s około 1/3 i 2/3 łącznego czasu nagrania; przy braku jednoznacznego dopasowania sąsiednie próbki do 7 prób na punkt. Trwały zapis potwierdzonych punktów i pary kalibracyjnej; interpolacja i ekstrapolacja z kalibracji w obu kierunkach. Nie zmienia pozycji czytania ani słuchania; audio pauzowane. Częściowy sukces zapisywany. WhisperResident: pojedynczy kontekst natywny na szeregowym workerze, ładowanie w tle przy uruchomieniu i zmianie modelu, ponowne użycie podczas kalibracji i synchronizacji, zwolnienie przy zakończeniu MainActivity lub zmianie modelu. Android może zakończyć proces pod presją RAM. Reset flagi abort przed kolejnym zadaniem. Pełna transkrypcja nie jest dostępna w UI ani manifeście. Testy urządzenia wymagane.


## 0.8.0 – czytanie na głos (TTS CPU)
Menu audio → Czytanie na głos: e-book od bieżącego miejsca lub własny wpisany/wklejony tekst, ustawienia głosu i benchmark. Przeniesione silniki z Czytacza: system Android, Piper, Supertonic 3, Reverb INT8 XNNPACK. Bez Vulkan/QNN. Modele można wskazać ręcznie (oryginalne pliki) lub pobrać offline do późniejszego użycia; pliki są kopiowane do prywatnego katalogu roboczego. Synteza działa w usłudze pierwszoplanowej, a słowa w e-booku są podświetlane orientacyjnie dla silników neuronowych. Audiobook i TTS wykluczają się. Kalibracja i Whisper pozostają bez zmian. Wagi Reverb są tylko do użytku niekomercyjnego; dekoder Higgs – licencja Boson AI i Meta Llama 3 (informacja w ustawieniach głosu).

## 0.8.2
Benchmark TTS: ustawienia liczby wątków osobno dla Piper, Supertonic i Reverb (ExecuTorch Module.load numThreads). Test 1,2,3,4,6,8 dla wybranego modelu, rozgrzewka, 3 s stabilizacji, 10 s pomiaru spoczynkowego, min. 45 s syntezy (do 30 cykli). Raport energii całkowitej i po odjęciu spoczynku na cykl i minutę audio. Rekomendacja najniższej dodatniej energii netto/cykl przy >=1.5x realtime; ręczne zastosowanie. Nie mierzy odtwarzania; szacunek mocy na podstawie prądu i napięcia baterii. Sync: wczytanie punktów kalibracyjnych do mapy, przewidywanie offsetu z interpolacji, pierwsza próbka wycentrowana wokół czasu audio, dopasowanie najbliższego potwierdzonego fragmentu po sprawdzeniu globalnej jednoznaczności. Szybka ścieżka dla bardzo bliskich zapisanych punktów. Raport przewidywanej i znalezionej pozycji i liczby prób. Kalibracja nie gwarantuje dopasowania przy pierwszej próbce.

## 0.8.3
Akapity: jeden separator niezależnie od liczby pustych linii, dodatkowe 10% normalnego kroku wiersza; nie modyfikuje importowanego tekstu ani offsetów synchronizacji. Indeks stron ekranowych przeliczany z nowej geometrii. Pasek: strona, TTS play/stop (przytrzymaj: menu TTS), otwórz, profil, zwarta grupa A−/A+, szukaj, audiobook, play/pauza audiobooka, procent. Wzajemne wykluczanie odtwarzania TTS i audio. Material 3 DayNight, dynamiczne kolory Android 12+, tonalny pasek dopasowany do jasności profilu, MaterialAlertDialogBuilder i MaterialButton, dynamiczna paleta Compose dla ustawień TTS. Modernizacja inspirowana Material 3 Expressive, bez pełnego przepisywania UI do Compose ani zmiany targetSdk. Weryfikacja fizyczna na Androidzie 17 pozostaje konieczna.

## 1.0
Ustawienia TTS / Czytanie / Audiobook, wspólne kontrolki, link Postaw mi kawę. Regulacja akapitów 0–100% dodatkowego kroku wiersza (domyślnie 10%), pinch zoom 25% na szerokość ekranu, zapis rozmiaru aktywnego profilu, ikona adaptacyjna. Reverb CPU INT8 zachowany; GPU Vulkan INT4 wykorzystuje natywny sampler, Verbalis, tokenizer i kodek FP16 z malcerz/Reverb (Apache-2.0, commit e47daa9e146aff25bd90b99a23c9a168fcbe9251). NDK28, oddzielny proces i SONAME runtime; brak QNN. Modele Vulkan pobierane/importowane osobno; własny głos nadal tworzony istniejącym enkoderem CPU ONNX, nie przeniesiono enkodera Vulkan. Benchmark energii dostępny, sweep CPU nie dotyczy Vulkan. Budowa lokalna: checkout przypiętego repo do vendor/reverb, zainstaluj NDK 28.2.13676358, CMake 3.22.1, patchelf i uruchom scripts/build-reverb-vulkan.sh przed Gradle. Test na urządzeniu wymagany; licencja wag Reverb niekomercyjna.

## 1.0.1
Naprawa loadera Reverb Vulkan (Android: błędna nazwa z VERNEED). Biblioteka dostawcy libexecutorch.so ma SONAME libexecutorch_jni.so; pakujemy jej niezmodyfikowane bajty pod nazwą SONAME i ładujemy w osobnym procesie. Bez patchelf. Zachowano oryginalny backend Vulkan i CPU. CI sprawdza SHA-256/identyczność obu bibliotek z przypiętym Reverb oraz zgodność SONAME, DT_NEEDED i wersjonowanych zależności w gotowym APK. Weryfikacja statyczna nie zastępuje testu dlopen i syntezy na Androidzie. Do lokalnej kompilacji nie potrzeba patchelf.

## 1.0.2
Instrukcja użytkownika PL/EN na GitHub i w aplikacji (te same źródła Markdown, sprawdzane przez CI), ekran startowy bez książki, ponowne otwieranie pomocy bez usuwania książki. Wybór 7 rodzin fontów Androida per profil. Język interfejsu PL/EN niezależny od modeli mowy. Przetłumaczono menu, ustawienia, benchmark i synchronizację. Surowe logi i niektóre komunikaty backendów mogą pozostać w języku źródłowym.

## 1.0.3
Słuchanie → czytanie: bez procentu, kalibracji i skanowania długości całej playlisty. Bezpośrednia transkrypcja ostatnich 12 s do chwili zatrzymania (ponowienie 24/30 s), opcjonalnie końcówka poprzedniego pliku, globalne jednoznaczne dopasowanie i ostatnie potwierdzone słowo. Zapis lokalnych punktów dla kierunku odwrotnego, zachowanie starej kalibracji. Aktualizacja instrukcji PL/EN.

## 1.0.4
EPUB i MOBI KF7: import ilustracji rastrowych i okładek, osobne pozycje układu bez zmiany offsetów tekstu; paginacja, przewijanie, skalowanie i trwały cache ilustracji. Okładki audiobooków z metadanych plików lub plików w folderze, osobny ekran podczas odtwarzania i MediaSession. Ponowny import tego samego tekstu zachowuje pozycję i kalibrację. SVG wektorowy i CSS wydawcy nieobsługiwane. Testy importu EPUB/MOBI i mapowania offsetów.

## 1.0.5
Aktualizator GitHub Releases: manifest update.json generowany z podpisanego APK, versionCode, SHA-256, rozmiar i certyfikat. JobScheduler sprawdza przy uruchomieniu i okresowo co godzinę, ustawienia PL/EN, kontrola Wi-Fi, PackageInstaller i obsługa potwierdzeń systemowych. Domyślnie automatyczna instalacja wyłączona.

## 1.0.6
Microsoft Azure Neural REST TTS (Marek, Zofia, Agnieszka), region i klucz API szyfrowany Android Keystore, lokalny limit znaków 500000/miesiąc UTC, tempo i pitch, bufor audio i przybliżone podświetlanie słów. Benchmark online wyłączony. Instrukcja PL/EN.

## 1.0.7
Gest przy prawej krawędzi: regulacja jasności czcionki 0–255 w aktywnym profilu, bez zmiany tła i jasności ekranu. Rozdzielanie słów przez wycięcie aparatu w tym samym wierszu bez dywizu i reguł sylabicznych, jeżeli dalsza część mieści się w następnym obszarze. Aktualizacja instrukcji PL/EN i testy.

## 1.0.8
Reverb CPU i Vulkan: samodzielne myślniki, półpauzy i pauzy dialogowe pomijane przed syntezą. Obsługa myślnika przyklejonego do początku słowa. Zachowane minusy liczbowe i łączniki w wyrazach złożonych, oryginalny tekst, offsety i jedna referencja głosu. Testy normalizacji, instrukcje PL/EN.

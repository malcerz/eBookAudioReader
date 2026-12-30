# [Pobierz najnowszy Release APK](https://github.com/malcerz/eBookAudioReader/releases/latest)

[English instructions](README.en.md)

# eBookAudioReader — Czytacz

Czytaj e-booki, słuchaj audiobooków i przełączaj się między tekstem a nagraniem tej samej książki. Aplikacja działa lokalnie na Androidzie 10 lub nowszym (ARM64). Internet jest potrzebny do pobrania modeli i aktualizacji, nie do lokalnego czytania, syntezy ani synchronizacji.

## Funkcje

- E-booki EPUB, klasyczny MOBI (KF7) i TXT UTF-8 bez DRM. Importowany jest tekst wraz z osadzonymi ilustracjami i okładkami (JPEG, PNG, GIF, WebP, BMP; animacje jako nieruchomy obraz). Nie odtwarza oryginalnego CSS ani samodzielnych grafik wektorowych SVG.
- Pełnoekranowy czytnik: polskie dzielenie wyrazów, justowanie, tekst opływający wycięcie aparatu, trzy niezależne profile wyglądu.
- Odtwarzacz lokalnych audiobooków z zapamiętywaniem folderu, utworu, pozycji i prędkości (1–2×), także w tle.
- Dwukierunkowa synchronizacja e-booka i audiobooka za pomocą lokalnego Whispera, bez transkrybowania całego audiobooka.
- Czytanie na głos (TTS): system Android, Piper, Supertonic 3 i Reverb (CPU INT8 lub GPU Vulkan INT4). W Reverb można używać własnego głosu z próbki WAV.
- Benchmark szybkości i zużycia energii TTS oraz liczby wątków CPU.
- Polski i angielski interfejs. Silniki i modele mowy oraz synchronizacja są obecnie skonfigurowane głównie do języka polskiego.

## 1. Instalacja i pierwsze uruchomienie

Pobierz podpisany plik eBookAudioReader-release.apk z najnowszego Release i zainstaluj go. Android może poprosić o zezwolenie na instalację z danego źródła. Aktualizacja z poprzedniej wersji Release zachowuje dane, jeśli podpis aplikacji jest ten sam.

Jeżeli nie otwarto jeszcze książki, czytnik wyświetla tę instrukcję. Wybierz ikonę folderu na pasku. Jeżeli pasek jest ukryty, dotknij środka ekranu. Wskaż lokalny plik książki. Aplikacja zapamięta ostatnią książkę i pozycję. Książki zaimportowane przed 1.0.4 otwórz ponownie z oryginalnego pliku, aby wczytać ilustracje. Jeżeli tekst jest identyczny, pozycja i kalibracja pozostaną zachowane.

## 2. Czytanie i gesty

- Dolne 20% ekranu: następna strona. Górne 20%: poprzednia.
- Przesuwanie pionowe: płynne przewijanie tekstu. Przy prawej krawędzi (pas do 32 dp) przesunięcie palcem w górę rozjaśnia czcionkę, w dół przyciemnia. Odcień 0–255 zapisywany jest w aktywnym profilu; tło i jasność ekranu pozostają bez zmian.
- Środek ekranu: pokaż lub ukryj pasek i paski systemowe.
- Szczypanie dwoma palcami: zmniejsz lub zwiększ czcionkę. Zmiana rozstawu o szerokość ekranu odpowiada zmianie rozmiaru o 25%.
- Numer strony (po lewej) lub procent (po prawej): skok do strony lub pozycji procentowej.
- Lupka: wyszukiwanie tekstu. Ikona palety: zmiana profilu (długie przytrzymanie otwiera ustawienia).
- Koło zębate: ustawienia TTS, Czytanie i Audiobook.

W obrębie jednego wiersza słowo może zostać rozdzielone wycięciem aparatu bez dywizu (np. „prze   rywa”). Zwykłe przenoszenie między wierszami nadal korzysta z polskich reguł.

W ustawieniach Czytanie wybierz krój i rozmiar czcionki, kolory, odstępy liter i słów, interlinię, dodatkowy odstęp akapitów, marginesy, justowanie i geometrię wycięcia aparatu. Zapisz profil. Zmiana wyglądu nie zmienia zapisanych offsetów książki ani kalibracji.

## 3. Czytanie na głos (TTS)

W ustawieniach TTS wybierz silnik. Systemowy TTS korzysta z głosów zainstalowanych w Androidzie. W pozostałych silnikach pobierz model lub wskaż jego pliki. Dostępne są głosy i ustawienia tempa, a w silnikach CPU także liczba wątków.

Przycisk książki z symbolem Play tuż za numerem strony rozpoczyna czytanie od bieżącego miejsca; ponowne dotknięcie zatrzymuje. Przytrzymaj go, aby otworzyć menu TTS, w tym czytanie własnego wpisanego lub wklejonego tekstu.

Reverb oferuje CPU INT8 oraz Vulkan INT4 (wymaga kompatybilnego GPU i sterownika Vulkan). Wybierz model i dekoder odpowiednie dla wariantu. Własny głos: zainstaluj enkoder, wskaż czystą próbkę WAV (3–20 s), podaj dokładną transkrypcję i nazwę, a następnie utwórz głos lokalnie. Używaj głosów, do których masz zgodę. Enkoder własnego głosu działa na CPU. Wagi Reverb są przeznaczone do użytku niekomercyjnego (CC BY-NC 4.0). Reverb CPU i Vulkan pomijają myślniki dialogowe w syntezie (także półpauzy i pauzy), bez zmiany tekstu książki ani wybranej referencji głosu. Minus przy liczbach i łączniki wewnątrz słów pozostają.

Benchmark modelu mierzy szybkość syntezy i energię telefonu bez odtwarzania dźwięku. Odłącz ładowarkę i zachowaj stałą jasność ekranu. Benchmark wątków porównuje konfiguracje CPU; nie dotyczy Vulkan.

### Microsoft Azure Neural (online)

W ustawieniach TTS wybierz Microsoft Azure Neural. Utwórz zasób Speech w portalu https://portal.azure.com (np. plan F0), skopiuj klucz z Keys and Endpoint oraz kod regionu (np. westeurope), zapisz je w aplikacji i wybierz Marek, Zofia lub Agnieszka. Odsłuchaj próbkę. Czytany tekst trafia do Microsoft przez HTTPS; klucz jest szyfrowany za pomocą Android Keystore i nie trafia do repozytorium ani eksportu modeli. Tempo i wysokość głosu są regulowane. Podświetlanie słów korzysta z istniejącego przybliżonego timingu Czytacza. Odtwarzanie działa również przy wygaszonym ekranie.

Domyślny lokalny limit to 500 000 znaków na miesiąc UTC, odpowiadający typowemu darmowemu limitowi standardowych głosów w F0. To zabezpieczenie lokalne, nie stan rozliczeń Azure; liczy także nieudane próby i syntezę do bufora. Nie uwzględnia zużycia innych aplikacji ani wszystkich zasad rozliczeń. Zweryfikuj plan i rzeczywiste zużycie w Azure. Można zmienić limit (0 oznacza brak lokalnego limitu). Po jego przekroczeniu lub przy błędzie sieci aplikacja zatrzymuje syntezę; wybierz lokalny silnik i kontynuuj. Benchmark sieciowy jest wyłączony.

## 4. Audiobook i synchronizacja

Otwórz e-book, wybierz ikonę słuchawek lub zakładkę Audiobook, a następnie wskaż folder z nagraniami tej samej książki. Pliki z podfolderów są sortowane naturalnie. Możesz wybrać rozdział, przewijać nagranie i zmieniać prędkość. Prawy przycisk Play/Pauza steruje audiobookiem niezależnie od TTS. Oba źródła nie grają równocześnie. Podczas słuchania wyświetlana jest okładka z metadanych bieżącego pliku lub pierwszego pliku, a w razie ich braku z pliku cover.jpg, folder.png lub podobnego w głównym folderze audiobooka. Okładka trafia też do powiadomienia i systemowych kontrolek multimediów. Dotknij okładki, aby wrócić do tekstu bez zatrzymania audio; przywróć ją z menu audiobooka.

Aby włączyć synchronizację, wskaż lokalny wielojęzyczny model Whisper GGML (.bin), np. ggml-small-q8_0.bin. Model ładuje się w tle i pozostaje w RAM, dopóki proces aplikacji działa.

- Słuchanie → czytanie: aplikacja zatrzymuje audiobook i przekazuje Whisperowi ostatnie 12 sekund już odsłuchanego nagrania, kończące się dokładnie w miejscu zatrzymania. Szuka rozpoznanych słów bezpośrednio w całej książce, bez korzystania z procentu postępu ani kalibracji. Ustawia tekst na ostatnim potwierdzonym słowie, aby nie pominąć treści. Jeśli dopasowanie nie jest jednoznaczne, próbuje dłuższego fragmentu (24, następnie 30 sekund), nadal bez odczytu przyszłego nagrania. Na początku rozdziału może dołączyć końcówkę poprzedniego pliku.
- Czytanie → słuchanie: odnajdź bieżący fragment e-booka w audiobooku. W tym kierunku pozycja procentowa i zapisane punkty pozwalają zawęzić wyszukiwanie. Opcjonalna Kalibracja (⅓ i ⅔) poprawia przewidywanie pozycji audio. Punkty potwierdzone podczas słuchania → czytania również pomagają w kierunku odwrotnym.

Dopasowanie jest potwierdzane rozpoznanymi słowami. Po synchronizacji audiobook pozostaje w pauzie. Zgodność wydań książki i audiobooka ma znaczenie; nie każde nagranie daje jednoznaczne dopasowanie.

## 5. Aktualizacje

W ustawieniach otwórz Aktualizacje aplikacji. Domyślnie Czytacz sprawdza nowe wydania na GitHubie przy uruchomieniu i co godzinę w tle (Android może opóźnić sprawdzenie), pobiera APK wyłącznie przez Wi-Fi i nie instaluje go bez polecenia. Możesz włączyć automatyczną instalację. Przy pierwszym użyciu zezwól Czytaczowi na instalowanie aplikacji z tego źródła. Aktualizator porównuje versionCode, SHA-256, nazwę pakietu i certyfikat podpisu. Nie wymaga roota, ADB ani Shizuku. System może zażądać potwierdzenia instalacji; włącz powiadomienia o aktualizacjach. Automatyczna instalacja jest odłożona, gdy aplikacja jest otwarta, trwa import, synchronizacja, benchmark, pobieranie modelu lub tworzenie głosu. Domyślnie chroni też odtwarzanie audiobooka i TTS. Dostępne są ręczne sprawdzenie, pobranie i instalacja. Pierwszą wersję z aktualizatorem (1.0.5 lub nowszą) zainstaluj ręcznie.

## 6. Język i pomoc

W ustawieniach wybierz Polski lub English. Instrukcję można ponownie otworzyć z ustawień lub menu pod długim przytrzymaniem numeru strony/procentu. Nie usuwa to otwartej książki.

[Postaw mi kawę](https://buycoffee.to/malcerz)

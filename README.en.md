# [Download the latest Release APK](https://github.com/malcerz/eBookAudioReader/releases/latest)

[Polska instrukcja](README.md)

# eBookAudioReader — Czytacz

Read e-books, listen to audiobooks and switch between the text and recording of the same book. The app runs locally on Android 10 or later (ARM64). Internet access is needed for model downloads and updates, not for local reading, speech synthesis or synchronization.

## Features

- DRM-free EPUB, classic MOBI (KF7) and UTF-8 TXT e-books. Imports text with embedded illustrations and covers (JPEG, PNG, GIF, WebP, BMP; animated images shown as stills). Original CSS and standalone SVG vector graphics are not rendered.
- Full-screen reader: Polish hyphenation, justification, text flowing around the camera cutout, three independent appearance profiles.
- Local audiobook player with remembered folder, track, position and speed (1–2×), including background playback.
- Two-way e-book/audiobook synchronization using local Whisper, without transcribing the entire audiobook.
- Text-to-speech (TTS): Android system, Piper, Supertonic 3 and Reverb (CPU INT8 or GPU Vulkan INT4). Reverb supports custom voices from WAV samples.
- TTS speed, energy and CPU-thread benchmarks.
- Polish and English interface. Speech models and synchronization are currently configured primarily for Polish.

## 1. Installation and first launch

Download the signed eBookAudioReader-release.apk from the latest Release and install it. Android may ask permission to install from that source. Updating from an earlier Release preserves data when the app signature is the same.

If no book has been opened, the reader displays this guide. Select the folder icon on the toolbar. If the toolbar is hidden, tap the center of the screen. Choose a local book file. The app remembers the last book and position. Reopen books imported before 1.0.4 from the original file to load illustrations. If the text is identical, the position and calibration are preserved.

## 2. Reading and gestures

- Bottom 20% of the screen: next page. Top 20%: previous page.
- Vertical swipe: smooth text scrolling. Swipe up within the right-edge strip (up to 32 dp) to brighten text or down to darken it. Grayscale 0–255 is saved in the active profile; background and screen brightness remain unchanged.
- Center of the screen: show or hide the toolbar and system bars.
- Two-finger pinch: decrease or increase font size. A change in finger separation equal to the screen width changes the font size by 25%.
- Page number (left) or percentage (right): jump to a page or percentage position.
- Magnifying glass: text search. Palette icon: switch profile (long press opens settings).
- Gear icon: TTS, Reading and Audiobook settings.

Within a single line, a word may be split across the camera cutout without a hyphen (e.g. “inter   rupt”). Normal line wrapping retains Polish hyphenation rules.

In Reading settings, choose font family and size, colors, letter and word spacing, line height, additional paragraph spacing, margins, justification and camera cutout geometry. Save the profile. Appearance changes preserve book offsets and calibration.

## 3. Text-to-speech (TTS)

Choose an engine in TTS settings. System TTS uses voices installed in Android. For other engines, download a model or select its files. Voice and speed controls are available, as well as CPU-thread settings for CPU engines.

The book/play button immediately after the page number starts reading from the current position; tap again to stop. Long press opens the TTS menu, including reading your own typed or pasted text.

Reverb offers CPU INT8 and Vulkan INT4 (requires a compatible GPU and Vulkan driver). Select the model and decoder for your variant. For a custom voice, install the encoder, select a clean WAV sample (3–20 s), enter its exact transcript and a name, then create the voice locally. Use voices you have permission to use. The custom voice encoder runs on CPU. Reverb weights are for non-commercial use (CC BY-NC 4.0). Both CPU and Vulkan suppress dialogue dashes during synthesis, including en and em dashes, without altering book text or the selected voice reference. Signed numbers and hyphens inside words are preserved.

The model benchmark measures synthesis speed and phone energy without playing audio. Unplug the charger and keep screen brightness constant. The thread benchmark compares CPU configurations; it does not apply to Vulkan.

### Microsoft Azure Neural (online)

In TTS settings select Microsoft Azure Neural. Create a Speech resource at https://portal.azure.com (e.g. F0), copy its key from Keys and Endpoint and its region code (e.g. westeurope), save them in the app, and choose Marek, Zofia or Agnieszka. Play a sample. Spoken text is sent to Microsoft over HTTPS; the key is encrypted using Android Keystore and excluded from repositories and model exports. Speed and pitch are adjustable. Word highlighting uses the reader's existing approximate timings. Screen-off playback is supported.

The default local guard is 500,000 characters per UTC month, corresponding to the typical free standard-voice quota in F0. This is local protection, not Azure billing information; it includes failed attempts and buffered synthesis, but excludes other apps and does not reproduce all billing rules. Verify your plan and actual usage in Azure. The limit can be adjusted (0 disables it). On quota or network errors synthesis stops; select a local engine and resume. Network benchmarking is disabled.

## 4. Audiobooks and synchronization

Open the e-book, select the headphones icon or Audiobook tab, then choose the folder containing recordings of the same book. Files in subfolders are naturally sorted. Select a chapter, seek and adjust playback speed. The right Play/Pause button controls the audiobook independently of TTS. The two sources do not play simultaneously. While listening, the cover is extracted from the current or first audio file, or from cover.jpg, folder.png or similar files in the audiobook's root folder. Artwork also appears in notifications and system media controls. Tap the cover to return to the text without stopping audio; restore it from the audiobook menu.

To enable synchronization, select a local multilingual Whisper GGML model (.bin), such as ggml-small-q8_0.bin. The model loads in the background and stays in RAM while the app process remains alive.

- Listening → reading: the app pauses the audiobook and gives Whisper the last 12 seconds of already heard audio, ending exactly at the paused position. It searches recognized words directly throughout the book, without using progress percentages or calibration. Reading resumes at the last verified word so no text is skipped. If the match is ambiguous, it tries longer samples (24, then 30 seconds), still without reading future audio. At a chapter boundary it may include the end of the preceding file.
- Reading → listening: find the current e-book passage in the audiobook. In this direction, progress percentages and saved anchors help narrow the search. Optional Calibration (⅓ and ⅔) improves audio-position prediction. Verified listening-to-reading anchors also help the reverse direction.

Matches are verified against recognized words. The audiobook remains paused after synchronization. Matching editions matter; not every recording yields an unambiguous match.

## 5. App updates

Open App updates in settings. By default the reader checks GitHub at launch and hourly in the background (Android may delay checks), downloads APKs only on Wi-Fi, and does not install without a command. You can enable automatic installation. On first use, allow the reader to install apps from this source. Updates are validated by versionCode, SHA-256, package name and signing certificate. No root, ADB or Shizuku is required. Android may request installation confirmation; enable update notifications. Automatic installation is deferred while the app is open or importing, synchronizing, benchmarking, downloading a model or creating a voice. Audiobook and TTS playback are protected by default. Manual check, download and installation are also available. Install the first version with the updater (1.0.5 or later) manually.

## 6. Language and help

Choose Polski or English in settings. Reopen this guide from settings or the menu reached by long-pressing the page number/percentage. This does not delete the open book.

[Buy me a coffee](https://buycoffee.to/malcerz)

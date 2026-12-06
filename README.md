# TwinLeaf Manga

Native Android starter project for the AYN Thor.

## Current implementation
- Native Android Activity, not a web wrapper.
- Uses Android's `DisplayManager` and `Presentation` APIs to find and render to a secondary display.
- Imports CBZ/ZIP archives through Android's document picker.
- Extracts JPG, JPEG, PNG, WEBP and GIF pages for offline reading.
- Displays consecutive pages across the primary and secondary displays when a presentation display is available.
- Right-to-left manga reading convention; D-pad left/right, Page Up/Down and L1/R1 page navigation.
- Touch navigation on both panels: tap the right half or swipe left to advance; tap the left half or swipe right to go back.
- Red-and-black reader interface, page progress slider, per-page bookmarks and saved reading position.
- Volume keys turn pages; A imports a book and B toggles a bookmark.
- Stores imported pages in the app's private files directory.

## Build
The GitHub Actions workflow builds a debug APK on pushes to `main` and manual dispatch. Download the artifact named **TwinLeaf-Manga-debug-apk** from the workflow run.

Requirements: JDK 17, Gradle 8.9, Android SDK Platform 35.

## AYN Thor testing
Android device display routing varies by firmware. The app discovers a secondary display using `DisplayManager`; if the Thor exposes its lower panel as a presentation display, it renders the next manga page there. If the firmware exposes both panels as one logical display, the app falls back to single-screen mode. Verify on-device and adjust display selection if needed.

## Supported import
CBZ/ZIP containing image files. CBR/RAR and PDF are not included in this first native build.

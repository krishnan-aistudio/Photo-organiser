# Photo Organiser

An Android app that organises your photos and videos from a plain-language prompt
("Group by trip", "Find receipts", "Separate screenshots") **without moving any files**.
Albums are views inside the app; every photo stays in its original folder.

## How it works

1. **Choose folders** – the whole phone, folders ticked from a list, or any path picked
   with the system folder picker. Subfolders are included.
2. **Scan** – Google ML Kit runs on the phone (free, offline) and records labels
   (dog, food, beach, sky…) and any readable text for each photo. Results are saved in the
   app's private storage, so each photo is only scanned once. Tap *Scan new* later to pick up new photos.
3. **Prompt** – your prompt plus a *text summary* of the library (labels, folders, dates,
   counts) goes to Claude, which returns an organising plan. The plan is applied on the phone.
   Photos themselves are never uploaded.
4. **Browse** – albums show as rows; tap one for a grid, tap a photo for details,
   *Open in Gallery* or *Share*. *Save view* keeps a prompt so it re-runs on new photos.

Without an API key the app still works with simple keyword matching and grouping by
date, month, year, folder or event.

## Clean up (merged from SnapSort)

- **Storage summary** – total size, split into photos, videos and screenshots.
- **Exact copies** – files are grouped by size first; only same-size files are read and
  fingerprinted (SHA-256, remembered between runs). Videos are included. The best copy
  (camera folder, then oldest) is kept; the rest are pre-selected.
- **Similar shots** – a 64-bit difference hash is made during the scan. Photos taken within
  30 minutes of each other are compared and grouped (no 600-photo limit). Nothing is
  pre-selected; the sharpest-looking shot is marked "Best".
- **Safe delete** – Android's own confirmation dialog every time. On Android 11+ items go to
  the system recycle bin and can be restored from the Clean up tab for about 30 days.

## Background scan

The scan runs in WorkManager as a foreground job with a progress notification
(`mediaProcessing` on Android 15+, `dataSync` on 10–14), so it continues if you leave the app.
New photos are picked up automatically, and files deleted elsewhere are forgotten.

## Settings

- **Claude API key** – from console.anthropic.com. Stored only on the phone.
- **Model** – defaults to `claude-haiku-5-5`.
- **Include videos** – on by default.
- **Theme** – follow phone, light or dark.

## Permissions

Media read access (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, or `READ_EXTERNAL_STORAGE`
on Android 12 and older), notifications and foreground service for the background scan,
`WRITE_EXTERNAL_STORAGE` on Android 8–9 only (for deleting), and internet for the Claude call.
Organising never moves or renames files.

## Building

Every push to `main` builds the APK with GitHub Actions and attaches it to the
**Releases → latest** page. To build locally, open the folder in Android Studio
(JDK 17, Android SDK 35) and run the `app` configuration.

The included `app/debug.keystore` is a throwaway signing key so that each new build
installs over the previous one. Use your own key before publishing to the Play Store.

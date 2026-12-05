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

## Settings

- **Claude API key** – from console.anthropic.com. Stored only on the phone.
- **Model** – defaults to `claude-haiku-5-5`.
- **Include videos** – on by default.

## Permissions

Read-only media access (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, or
`READ_EXTERNAL_STORAGE` on Android 12 and older) and internet for the Claude call.
No write, move or delete permission is requested.

## Building

Every push to `main` builds the APK with GitHub Actions and attaches it to the
**Releases → latest** page. To build locally, open the folder in Android Studio
(JDK 17, Android SDK 35) and run the `app` configuration.

The included `app/debug.keystore` is a throwaway signing key so that each new build
installs over the previous one. Use your own key before publishing to the Play Store.

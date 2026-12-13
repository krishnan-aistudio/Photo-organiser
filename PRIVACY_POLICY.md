# Privacy Policy – Photo-Organiser

*Draft. Last updated: 13 December 2026. Review it with your own legal adviser before publishing,
and keep it in step with the in-app copy in `ui/screens/SettingsScreens.kt`.*

## Summary

Photo-Organiser analyses your photos and videos on your phone. Your photos are never uploaded
to any server. The app has no account and no cloud storage.

## What the app reads

With your permission, the app reads the photos and videos Android lets it see: all of them, or
on Android 14 and newer only the ones you select. It uses:

- file name, size, date taken and date modified
- width and height, file type, folder, and video length
- small thumbnails that Android makes for each item

## What it works out, on the phone

From each thumbnail the app works out:

- a 64-bit look-alike fingerprint
- a sharpness estimate
- descriptive labels from Google ML Kit, which runs offline on the phone
- any readable text (screenshots and photos with text are read once more from a larger copy,
  still on the phone)
- brightness and sharpness estimates
- what it works out from those: categories with a confidence, the kind of screenshot, and for
  documents and receipts the type, shop or organisation, date, total and reference number. No
  numbers are read from identity documents.
- which photos you opened in the app (for Recently Viewed), favourites you mark in the app, and
  your last 10 searches

For files that share a byte size with another file, it also calculates a SHA-256 fingerprint of
the file contents to confirm identical copies.

For **Smart Categories** it reads each image's own metadata blocks, never its pixels: camera and
software EXIF tags (make, model, software, description, comment), XMP, C2PA Content Credentials
and PNG text chunks. From these and the labels and text above it works out Smart Categories with a
confidence, a content type, the script of the text, and an origin label (confirmed AI provenance,
likely AI-generated, possibly edited, or unknown origin). Location tags are not read for this.

For **videos** it reads, on the phone, the length, resolution, bitrate, frame rate, whether there is
sound, the encoder name and the same kinds of metadata blocks (XMP, C2PA), and makes a look-alike
fingerprint from three tiny (64 px) frames to suggest possible duplicates. The built-in player
remembers where you stopped watching. Nothing about your videos leaves the phone.

## Where it is stored

All of this is kept in the app's private database on your phone. It never contains copies of your
photos. You can remove it at any time with **Settings → Clear scan data**, remove just the labels,
text, categories, Smart Categories and document details with **Organisation → Clear derived data**
(categories you set by hand are kept), clear the viewed
history there, or uninstall the app.

When "Organise new photos automatically" is on, the app notices new photos through Android's media
library and processes them in the background, on the phone, with a visible notification.

## Deleting

The app never deletes anything by itself. Files are removed only after you review them and confirm
in Android's own dialog. On Android 11 and newer they go to the system recycle bin first by default,
and you can restore them for about 30 days.

## Optional Claude prompts

This applies only if you add your own Claude API key in Settings. When you use **Organise with a
prompt**, the app sends your prompt and a text summary (labels, folder names, dates and counts) to
Anthropic's API over an encrypted connection. Photos, thumbnails and fingerprints are never sent.
Anthropic's own privacy policy covers that request.

## Advertising

The free app shows banner ads from Google AdMob on the Home, Albums and Insights screens. Google may
collect device identifiers (such as the advertising ID) and usage data to show and measure ads.
Where the law requires it (for example in the EEA and the UK), you are asked for consent before ads
load, and you can change your choice in **Settings → Ad privacy choices**. Ads never have access to
your photos. See Google's policy: https://policies.google.com/technologies/ads

## What is not collected

No account, name, email, contacts or location. The app does not send file names or photo details to
any analytics or crash-reporting service.

## Permissions

| Permission | Why |
|---|---|
| Photos and videos (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`; `READ_EXTERNAL_STORAGE` on Android 10–12) | To find, measure and organise your media |
| Notifications, foreground service | To show scan progress while scanning in the background |
| Internet | For ads, and for the optional Claude prompt |

You can change or revoke photo access at any time in Android Settings → Apps → Photo-Organiser →
Permissions.

## Children

The app is not directed at children under 13.

## Changes and contact

This policy may change with new versions of the app. For questions, open an issue at
https://github.com/krishnan-aistudio/photo-organiser/issues

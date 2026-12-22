# Privacy Policy: FrameSort – Gallery Organizer

*Last updated: 16 December 2026. This is a draft written from what the app's code does. Have it
reviewed by a legal adviser before you publish it. The contact address below is a placeholder (the
project's issue tracker); replace it with a real support email before release. Keep it in step with
the in-app copy in `ui/screens/SettingsScreens.kt`.*

## 1. In short

- **Your photos and videos stay on your phone unless you turn on Google Drive backup.** All
  analysis runs on the device. There is no server of ours. If you sign in with Google and choose
  categories or albums to back up, copies of those photos go **only to your own Google Drive**
  (section 6.3).
- **The app only reads what you allow.** You can give access to all photos, to selected photos
  only (Android 14+), or none.
- **Text in pictures is read on the phone.** Scans read it only in screenshots and pictures likely
  to carry text (you can turn this off); any other photo only when you ask.
- **Nothing is deleted without you.** Every deletion is reviewed by you and confirmed in Android's
  own dialog.
- **Google services talk to the internet:** AdMob for ads (after consent where required), ML Kit
  diagnostics (no images or text), and, only if you turn it on, Google Drive backup. Section 6
  explains each.
- **Text languages you turn on are downloaded.** Settings → Read text in photos → Text languages
  downloads that language's reading file (Tesseract, from GitHub). Nothing is sent; the text is
  still read on the phone.
- **Better photo sorting, if you turn it on, is downloaded.** Settings → Better photo sorting
  downloads a picture model (about 41 MB, from GitHub). It looks at the scan's small copy of each
  photo on the phone; nothing is sent.

## 2. Who is responsible

FrameSort – Gallery Organizer ("FrameSort") is published by its developer ("we"). Contact: see section 13.

## 3. What the app reads from your phone

With your permission, through Android's media library:

- file name, folder, size, type, width and height, date taken and date modified, video length
- the small thumbnails Android makes for each picture (about 720 px)
- for an action that needs it, a larger copy of one picture (about 1600 px), described below
- for duplicate checks, the file's bytes, read in small chunks and never kept
- for the Docs tab: PDF, Word, Excel, PowerPoint and text files in the folders and files you pick in Android's picker (on Android 10, on the phone's storage, with the same storage permission as photos) (see Scan documents below)

The app does **not** read your location (GPS tags are not used), contacts, microphone or camera. It
does not read the accounts on your phone; if you sign in for Drive backup, Google tells the app only
your Google account's email address.

## 4. What each action does, on the phone

| Action | What happens | What is kept |
|---|---|---|
| **Scan** (you start it, or automatic if you turn that on) | Image labels from Google ML Kit (offline model); a 64-bit look-alike fingerprint; sharpness and brightness estimates; categories worked out from these | Labels, fingerprint, estimates, categories |
| **Copy check** (part of the scan) | For files that share their exact size with another file, a SHA-256 checksum of the contents, to confirm identical copies | The checksum |
| **Read text (OCR)**, during scans for screenshots and pictures likely to carry text (labelled as paper, receipts, posters or newspapers, or saved in chat, download or scan folders; Settings → Read text in photos → Read text while scanning turns it off), and when you tap it for a photo, a selection, or all photos | ML Kit reads English in a ~1600 px copy, offline; Tesseract reads the Indian languages you turn on, also offline. The text is used for search, receipts, screenshot types and Smart Categories | The text, and details found in it (document type, shop, date, total, reference). Text with identity numbers (Aadhaar, PAN, passport, voter ID, driving licence) is encrypted with a key that never leaves the phone. Locked categories (ID & Personal Documents and Medical unless you change them in Settings → Locked categories) and their photos open only after fingerprint, face, screen lock, or the pattern or password you set in the app (only a salted hash of it is stored); until then their text is not shown or searched |
| **Scan documents** (Docs tab; you start it) | Finds PDF, Word, Excel, PowerPoint and text files in the folders and files you picked (Android 11+; you can remove a folder at any time), or on the phone's storage (Android 10). Reads the text of office and text files, and the first 2 pages of PDFs with ML Kit, offline. Sorts them into categories by keywords. Files are never copied, moved, changed or uploaded | File name, folder, size, date, up to 6,000 characters of text, categories. Text of ID and Medical files is encrypted; those categories open only after fingerprint, face or screen lock |
| **Smart Categories** | Reads each image's own metadata blocks, not its pixels: EXIF camera and software tags, XMP, C2PA Content Credentials, PNG text. Works out categories, the script of the text, and whether the file says it was made or edited with AI | Categories, content type, origin label |
| **Videos** | Length, resolution, bitrate, frame rate, sound, encoder and metadata blocks; a fingerprint from three tiny (64 px) frames to suggest possible duplicates | These details; where you stopped watching |
| **Search** | Matches your words against the data above | Your last 10 searches |
| **Organise with a prompt** | Builds albums by keywords on the phone | Albums and views you save |
| **Recently viewed, favourites** | Records photos you open in the app and favourites you mark | The list (limited in length) |
| **Google Drive backup** (off until you sign in and choose categories or albums) | Uploads the photos in the categories and albums you chose to a "FrameSort" folder in your own Google Drive, one folder per category or album; new and edited photos are added once a day and when you tap Back up now, on Wi-Fi only unless you allow mobile data | Your Google account's email, your choices, the Drive folder ids, and a list of which photos were uploaded (so nothing is uploaded twice) |
| **Clean up and delete** | Suggests duplicates, similar, large and blurred items. You choose; Android asks you to confirm | A history of scans and clean-ups (counts and sizes) |

Nothing in this table is sent anywhere, except the photos you choose for Google Drive backup, which
go to your own Drive.

## 5. Where it is stored and for how long

- In the app's **private storage** on your phone (a Room database and app settings). Other apps
  cannot read it. It never holds copies of your photos.
- **Android backup is turned off** for the app, so this data is not copied to cloud backups.
- It is kept until you remove it or uninstall the app. When a photo is deleted, its data is
  removed from categories, albums, search and video data.

## 6. What leaves your phone

**Thumbnails, fingerprints, labels, text, categories and search data are never sent.** Your
photos and their file names leave the phone only if you turn on Google Drive backup, and then only
to your own Drive. Only these Google components use the internet:

1. **Google AdMob and the User Messaging Platform (ads and consent).** The free app shows banner
   ads on the Albums and Insights screens only, never on clean-up, deletion or photo screens.
   Google may collect device identifiers (such as the advertising ID), IP address and ad
   interaction data to show and measure ads, and may show personalised ads where you allow it.
   In the EEA, the UK and other places where the law requires it, you are asked for consent before
   ads load; change it any time in **Settings → Ad privacy choices**. See
   https://policies.google.com/technologies/partner-sites
2. **Google ML Kit diagnostics.** ML Kit runs on the phone, but Google's SDK sends diagnostic and
   usage information to Google over HTTPS: device model and OS version, the app's package name
   and version, a per-installation identifier, performance and error data, and input/output sizes.
   According to Google, it does not include your images or the text read from them. See
   https://developers.google.com/ml-kit/android-data-disclosure

3. **Google Drive backup (optional, off by default).** When you tap *Sign in with Google*,
   Google's own screen asks you to let the app "see, edit, create and delete only the specific
   Google Drive files you use with this app" (the `drive.file` permission). The app cannot see any
   other file in your Drive. It then uploads the original files of the photos in the categories
   and albums you picked, with their file names, over HTTPS, into a "FrameSort" folder in
   your Drive. Android removes the photos' GPS location tags from what it hands to the app, so
   the copies in Drive have no location. The upload goes straight from your phone to Google; we
   never receive your photos, your sign-in or your access tokens (Google Play services keeps the
   tokens). The copies are stored under your Google account and Google's terms and privacy policy
   (https://policies.google.com/privacy), and they count towards your Drive storage. Category lists
   and other app data are not uploaded.

We do not use analytics or crash-reporting services, and we receive none of this data ourselves.

## 7. What we do not do

- We do not sell, rent or share your data.
- We do not build a profile of you. We have no account system; the Google account email used for
  Drive backup stays on your phone.
- We do not use your photos to train any model.
- We do not read photos you have not given access to.

## 8. Your choices and controls

- **Photo access:** change or revoke it in Android Settings → Apps → FrameSort – Gallery Organizer → Permissions,
  or choose "Select photos" so the app sees only those.
- **Folders and videos:** limit scans to chosen folders, or leave videos out (Settings).
- **Text reading:** off unless you ask; stop it at any time in Settings → Text in photos.
- **Automatic organising of new photos:** on after your first scan; switch it off in Settings.
- **Erase the app's data:** Settings → Clear scan data; Organisation → Clear derived data (labels,
  text, categories, document details; categories you set by hand are kept); clear the viewed
  history; or uninstall the app.
- **Ads consent:** Settings → Ad privacy choices.
- **Google Drive backup:** off unless you sign in. In Settings → Google Drive backup you choose the
  categories and albums, Wi-Fi only and charging only, and can stop a backup. *Sign out* stops all
  backups, removes the app's access to your Drive and forgets your choices on the phone. Copies
  already in your Drive stay there until you delete them in Google Drive. You can also remove the
  app's access at https://myaccount.google.com/permissions

## 9. Deleting photos

The app never deletes anything by itself. Files are removed only after you review the selection
and confirm in Android's own dialog. On Android 11 and newer, items go to the system recycle bin
first by default, and you can restore them for about 30 days. Only the copy on this phone is
affected. Copies in your Google Drive backup are not deleted; remove them in Google Drive if you
want.

## 10. Permissions

| Permission | Why |
|---|---|
| Photos and videos (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`; `READ_EXTERNAL_STORAGE` on Android 10–12) | To find, measure and organise your media |
| Notifications, foreground service (data sync, media processing) | To show progress while a scan, text read or Drive backup runs in the background |
| Internet | For ads and consent, for downloading text languages and the Better photo sorting model you turn on, and for Google Drive backup if you turn it on (section 6) |

## 11. Security

All analysis is local; Drive uploads use HTTPS directly to Google. Data stays in app-private storage, protected by Android's app sandbox and
your phone's encryption and screen lock. Network traffic from the Google components above uses
HTTPS. No password or key is stored by the app (the optional Claude API key setting was removed,
and a key saved by an older version is erased on start).

## 12. Children

The app is not directed at children under 13, and we do not knowingly collect data from them.

## 13. Your rights, changes and contact

Because we hold no data about you on any server, your data is under your control on your phone
and in your own Google Drive (section 8). For data Google processes for ads, ML Kit diagnostics or
Drive, see Google's privacy policy
(https://policies.google.com/privacy) and your Google account settings. Depending on where you live
(for example the EU/UK GDPR or India's Digital Personal Data Protection Act, 2023), you may have
rights to access, correct, erase or object; contact us and we will help.

We may update this policy with new versions of the app; the date at the top shows the latest
version, and the app shows the current text under Settings → Privacy policy.

**Contact:** https://github.com/krishnan-aistudio/photo-organiser/issues *(placeholder: replace with
a support email before publishing)*

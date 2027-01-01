# FrameSort – Gallery Organizer: domain guide (draft for review)

*Draft written 18 December 2026 from the app as it is on the main branch today. It describes only
what the app does now, not what is planned.*

## How to read this guide

Every rule below has a label:

- **Confirmed**: the app's code and its tests show this behaviour.
- **Inference**: the code points this way, but no test or explicit rule proves it, or it is a
  reading of intent. Please confirm or correct.
- **Open question**: the app does not settle this, or two parts of the app disagree. A product
  decision is needed.
- **Decided** / **Decided, not built** (section 9 only): the product owner has answered the
  question; "not built" means the app does not do it yet.

Some of the requested topics (roles, simulated identity, request visibility) come from a template
for apps with users and servers. This app has neither, so those sections explain what stands in for
them here rather than inventing rules.

---

## 1. What problem the app solves

People's phones fill up with thousands of photos, screenshots, forwards and videos. They can't find
the bill or ID card they photographed, they run out of storage, and they keep duplicate and blurry
copies they never look at. FrameSort is an Android gallery that sorts the photos and videos
already on the phone into categories, helps the owner find things by everyday words, and helps them
free space safely.

| # | Statement | Label |
|---|---|---|
| 1.1 | The app works on the photos and videos already stored on the phone. It does not take photos itself. | Confirmed |
| 1.2 | All sorting, text reading and analysis happens on the phone. Photos are not uploaded anywhere by the parts of the app that are switched on today. | Confirmed |
| 1.3 | The app never moves, renames or copies the owner's files to organise them. Albums and categories are lists of references to the files. | Confirmed |
| 1.4 | The app deletes a file only after the owner picks it, reviews it, and confirms in Android's own system dialog. | Confirmed |
| 1.5 | The main business areas are: browsing (photos, videos, albums), automatic sorting (Smart Categories), finding (search and text in photos), storage clean-up (copies, similar, large, blurry, videos), and protecting sensitive photos (ID and medical). | Confirmed |
| 1.6 | The app is aimed first at users in India: categories and word lists cover Aadhaar, PAN, voter ID, Onam, Vishu, UPI codes and Malayalam words, and optional text reading covers Indian scripts. | Inference |
| 1.7 | The app earns money from ads, after the owner's ad consent choice: a banner under every screen, and a video ad the owner agrees to each time they open a Pro feature (1 Jan 2027). Without a connection Pro features open without an ad. | Confirmed |

## 2. Roles and identity

| # | Statement | Label |
|---|---|---|
| 2.1 | There is one role: the phone's owner. There are no accounts, no sign-in, no admins and no other users. | Confirmed |
| 2.2 | There is no simulated or demo identity. The app treats whoever holds the unlocked phone as the owner. | Confirmed |
| 2.3 | Locked categories open with the method the owner picks in Settings → Locked categories: fingerprint (or face, or the phone's own screen lock), or a pattern or password set in the app. Only a salted hash of the app's pattern or password is stored. Identity numbers still use Android's own prompt (see section 4). | Confirmed |
| 2.4 | A Google sign-in exists only for the Google Drive backup, which is switched off in the current build (see section 7). | Confirmed |
| 2.5 | Two phones never share data. Each install keeps its own private database on that phone. | Confirmed |
| 2.6 | Should a shared phone (family tablet) ever need more than one person's view, or is single-owner the permanent model? | Open question |

## 3. Business entities in plain terms

| Entity | Meaning | Label |
|---|---|---|
| Media item | One photo or video that Android reports on the phone. The app keeps facts about it (size, date, shape, length) and what it learned (labels, text read from it, sharpness, brightness, a quality score, whether it looks like a screenshot or a document). | Confirmed |
| Photo category (older set) | Thirteen broad groups used by smart albums and search: People & family, Nature, Food, Vehicles, Pets, Travel, Screenshots, Documents, Receipts & bills, Possible memes, Products, Social media, Other. A photo can be in several. | Confirmed |
| Smart Category | The newer, richer sorting shown under Albums: 27 built-in photo categories (for example Politics, News, Bills & Invoices, Medical, ID & Personal Documents, Tickets & Bookings, Selfies, Memes & Forwards), each with subcategories, plus "Unclassified". There are separate video categories (Camera, WhatsApp, Screen recordings, Downloaded, Movies, AI generated, Social, Large, Long, Recently added). | Confirmed |
| Custom category | A Smart Category the owner creates, optionally with keywords. Photos whose text or labels contain those words are added to it. | Confirmed |
| New category (found by the scan) | A Smart Category the app makes by itself when at least one photo clearly shows a subject, such as dogs or cars. The name comes from a fixed list of 33 subjects. The owner can rename or delete it; a deleted one is not made again. | Confirmed |
| Home | The auto-created category for a photo that fits no other one: a broad one (People, Animals, Vehicles, Home & rooms, Outdoors & buildings, Things) if the app is sure enough, else where the photo came from (Camera photos, WhatsApp photos, Downloaded photos, a folder's name). It keeps Unclassified empty. | Confirmed for "no photo stays in Unclassified"; the order of homes is a recommendation |
| Category assignment | The link between one photo and one category, with how sure the app is and where it came from: worked out automatically, added by the owner, or removed by the owner. | Confirmed |
| Tag | Extra facts per photo used to explain and filter Smart Categories, such as content type and language of the text. | Confirmed |
| Origin finding | For each photo, whether its file says it was made or edited by AI, taken by a camera, or is unknown, with the reasons in plain words. | Confirmed |
| Document details | For photos of bills, receipts and tickets: type, merchant, date, amount, currency and reference number read from the text. The owner can correct them. | Confirmed |
| Screenshot type | Payments, shopping, travel & bookings, chats, social media or other information. | Confirmed |
| User album | A named list the owner makes and fills. It holds references only; deleting an album never deletes photos. | Confirmed |
| Smart album | A ready-made list worked out on the fly (Recently added, Recently viewed, Screenshots, Documents, Favourites, Blurry, Similar, Best photos and others). Nothing is stored for it. | Confirmed |
| Folder album | A phone folder shown as an album (Camera, Screenshots, WhatsApp, Downloads and so on). | Confirmed |
| Favourite | A photo marked as a favourite in this app, shown together with Android's own gallery favourites. | Confirmed |
| View history | Photos opened in this app, used for "Recently viewed". The owner can clear it. | Confirmed |
| Copy group | Two or more files with exactly the same content, with one suggested to keep. | Confirmed |
| Similar group | Photos that look almost the same and were taken within about half an hour of each other, labelled "Very similar" or "Possibly similar", or shots of the same scene within five minutes ("Same scene"), with one recommended to keep and a reason. | Confirmed |
| Video review group | Videos that are exact copies, possible duplicates or similar, with a suggested keeper. | Confirmed |
| Scan | One run of the background job that checks for copies, analyses photos and sorts them. Each run is recorded with counts and an outcome. | Confirmed |
| Clean-up record | A record of each delete: how many were asked for, deleted and failed, space freed, and whether they went to the recycle bin. | Confirmed |
| Recycle bin | Android's own bin (Android 11 and newer). Items there can be restored or removed for good. | Confirmed |
| Video playback position | Where the owner stopped watching a video, so it resumes there. | Confirmed |
| Document file | A PDF, Word, Excel, slides or text file for the Docs organiser, which is hidden in the current build (see section 7). | Confirmed |

Seed data: the only data the app ships with is its built-in category list. On every start it adds
any missing built-in categories and refreshes their names and descriptions, but keeps the owner's
choice of which ones are switched on. (Confirmed)

## 4. Visibility rules: who sees what

The app has no "requests" from other users. The rules below are the closest equivalent: what the
owner sees, and what is held back.

### Photo access

| # | Statement | Label |
|---|---|---|
| 4.1 | With full photo access, the app sees every photo and video on the phone. | Confirmed |
| 4.2 | With "selected photos only" access (Android 14+), the app sees only the items the owner picked, says how many are allowed, and offers "Select more" and "Allow all". | Confirmed |
| 4.3 | With limited access, the app does not forget photos it can no longer see, because they may still exist. | Confirmed |
| 4.4 | With no access, the app shows "Photo access is off" with a button to allow it, or to open Android settings if the owner said "don't ask again". A scan still finishes, with nothing found. | Confirmed |
| 4.5 | Access is checked again each time the owner returns to the app, so turning it off in Android settings takes effect straight away. | Confirmed |

### Which photos are scanned

| # | Statement | Label |
|---|---|---|
| 4.6 | By default all folders and videos are included. The owner can limit scanning to chosen folders and turn videos off. | Confirmed |
| 4.7 | Text is read during a scan only from photos likely to hold text (screenshots, paper, receipts, posters, chat and download folders, scan-like file names). Other photos are read only when the owner asks. The owner can switch scan-time reading off. | Confirmed |

### Category visibility

| # | Statement | Label |
|---|---|---|
| 4.8 | An automatic category is shown only if the app is at least 60% sure. From 60% to 75% it is worded "Possibly"; above that, "Likely". | Confirmed |
| 4.9 | A category the owner adds always shows. A category the owner removes never comes back, even after a rescan. | Confirmed |
| 4.10 | A category the owner switches off is hidden everywhere, along with its subcategories. | Confirmed |
| 4.11 | A photo in ID & Personal Documents is shown in no other Smart Category, unless the owner added it to another one by hand. | Confirmed |
| 4.12 | "AI Generated" is decided only from what the file itself declares (or a known AI app's folder), never from how the picture looks. | Confirmed |

### Locked categories and identity numbers

| # | Statement | Label |
|---|---|---|
| 4.13 | The owner chooses which Smart Categories are locked (any top-level category, their own included); ID & Personal Documents and Medical are locked until they change it. Opening a locked category, any of its subcategories, or one of its photos from anywhere (Photos, search, albums, full screen) first asks to unlock. Until then only a lock shows: no photo and no text. The Locked categories page is itself behind the lock while anything is locked. | Confirmed |
| 4.14 | A photo whose text holds an identity number is treated as private even before it is sorted into ID & Personal Documents. | Confirmed |
| 4.15 | Once unlocked, private content stays open until the app goes to the background, then locks again. | Confirmed |
| 4.16 | While private content is on screen, it cannot be captured in screenshots, screen recordings or the Recents view. | Confirmed |
| 4.17 | Identity numbers (Aadhaar, PAN, passport, voter ID, driving licence) are shown masked to the last four characters. The full text is kept encrypted on the phone and shown only after unlocking. Copied text is marked sensitive so Android hides it in the clipboard preview. | Confirmed |
| 4.18 | With fingerprint chosen and no screen lock on the phone, private content cannot be unlocked, and the owner is told to set one. With the app's pattern or password, five wrong tries start a wait of 30 seconds that doubles with each further wrong try, up to 15 minutes. "Forgot? Use phone lock" always opens it with the phone's own lock. | Confirmed |
| 4.19 | The app does not read numbers from identity documents into document details (merchant, amount and so on). | Inference |

## 5. Status values and what happens at each

A stored status value does not mean there is a workflow around it. Most statuses below are written
by a background job and only shown, never acted on by the owner.

### Scan outcome

| Status | What currently happens | Label |
|---|---|---|
| Running | Written when a scan starts. Progress shows on screen and in a quiet notification. | Confirmed |
| Completed | The scan finished. Smart Category sorting and video analysis start next. | Confirmed |
| Cancelled | The owner pressed Stop, or Android stopped the job. Work done so far is kept, and the next scan resumes. The app says "Last scan stopped. Scan again." | Confirmed |
| Failed | Something went wrong. Android retries the scan later on its own. | Confirmed |
| Interrupted | A scan was still marked running when a new one started (for example the phone killed the app). Shown the same as a stopped scan. | Confirmed |

Scans start when the owner taps Scan, when new photos arrive (on by default after the first scan),
or daily while charging if auto-scan is on (off by default). (Confirmed)

### Smart Category sorting of one photo

| Status | What currently happens | Label |
|---|---|---|
| Done | The photo is sorted. It is sorted again only if the file, its text or the rules change. | Confirmed |
| Failed | The photo could not be read. It is tried up to three times across runs, then left alone until the file changes. The owner is not told which photos failed. | Confirmed (last part Inference) |

### Category assignment source

| Value | What currently happens | Label |
|---|---|---|
| Automatic | Worked out by the app. Replaced on each re-sort. | Confirmed |
| Added by owner | Always shown, survives rescans and "re-sort everything". | Confirmed |
| Removed by owner | Hides that category for that photo for good. | Confirmed |

### Origin of a photo

| Value | What currently happens | Label |
|---|---|---|
| Confirmed AI provenance | The file declares it was made by AI. Goes into AI Generated. | Confirmed |
| Likely AI-generated | Strong signs (generator settings, known AI app). Goes into AI Generated. | Confirmed |
| Possibly edited | Signs of editing or AI editing. Shown on the photo's details only, not in AI Generated. | Confirmed |
| Unknown origin | No evidence either way. | Confirmed |

### Other values

| Value | What currently happens | Label |
|---|---|---|
| Document details "edited by owner" | The owner's corrections are never overwritten by a re-scan, and survive "clear scan data". | Confirmed |
| Video "unreadable" | Listed in the Video Review Centre as a video that can't be played or read. | Confirmed |
| Category "switched off" | Hidden everywhere; built-in categories can be switched off but not deleted; custom ones can be deleted. | Confirmed |

### Delete outcomes (shown, not stored as a status)

| Outcome | What the owner is told | Label |
|---|---|---|
| All deleted | "Deleted N photos · X freed", or "Moved to bin" when the bin is used. | Confirmed |
| Some failed | "Deleted N of M. K items are still on your phone." | Confirmed |
| Owner cancelled Android's dialog | "Cancelled. Nothing was deleted." | Confirmed |
| Already deleted elsewhere | "Already deleted elsewhere." The app forgets those files but doesn't count them as deleted. | Confirmed |
| Android couldn't start the request | "Android couldn't start the delete request. Nothing was deleted." | Confirmed |

## 6. Access problems and errors in plain language

| # | Situation | What the owner experiences | Label |
|---|---|---|---|
| 6.1 | Photo access refused | A red banner with "Allow access", or "Open Settings" after a permanent refusal. | Confirmed |
| 6.2 | Only some photos allowed | An amber banner with the count, "Select more" and "Allow all". | Confirmed |
| 6.3 | Delete refused or cancelled in Android's dialog | Nothing is deleted; the message says so. The app never reports a delete Android did not confirm. | Confirmed |
| 6.4 | Selecting every copy in a copy group | An extra warning before deleting, so the owner doesn't lose the last copy. | Confirmed |
| 6.5 | Another delete already running | The second delete is ignored. Only one delete runs at a time. | Confirmed |
| 6.6 | Recycle bin on Android 10 | Not available: deletes are permanent and Android asks for each file. On newer phones the bin is on by default and items can be restored for about 30 days. | Confirmed |
| 6.7 | Unlocking with no screen lock set | "Set a screen lock (fingerprint, pattern or PIN) first." | Confirmed |
| 6.8 | Unlock cancelled | The lock screen stays; no message. | Confirmed |
| 6.9 | A photo can't be read during a scan | It is counted as an error in the scan record and skipped; the scan continues. | Confirmed |
| 6.10 | Files deleted by another app | Forgotten at the next scan or refresh, including from albums, categories and favourites. | Confirmed |
| 6.11 | Deleting only affects this phone | The delete dialog says only the copy on this phone is affected, and that backups in Google Photos or other cloud apps are not deleted. | Confirmed |

## 7. Workflows not implemented (or switched off)

| # | Item | Label |
|---|---|---|
| 7.1 | **Document organiser (Docs tab)** (not in the first release, see section 9) for PDF, Word, Excel, slides and text files, with Finance, Bills, Tax, Insurance, Medical (locked), ID (locked) and other groups. The code exists but the tab is hidden in the current build. | Confirmed |
| 7.2 | **Google Drive backup** (not in the first release, see section 9) of chosen categories and albums. The code exists but the option is hidden in Settings and has not been tested on a phone. | Confirmed |
| 7.3 | **In-app update prompt.** Not in the current build. | Confirmed |
| 7.4 | **Face recognition or grouping by person.** Not present; "People & family" comes from general labels like selfie or smile only. | Confirmed |
| 7.5 | **Reading QR codes and barcodes.** The QR category is found from surrounding text only; codes are not decoded. | Confirmed |
| 7.6 | **Search by meaning.** Search matches categories, labels, text, dates and names, and with Smart scan also what photos show, from a fixed list of about 3,000 words. | Confirmed |
| 7.7 | **"Organise with a prompt"** turns a typed request into albums using simple keyword rules on the phone, not an AI model. | Confirmed |
| 7.8 | **Restoring single items from the recycle bin.** Only "restore all" and "empty bin" exist. | Confirmed |
| 7.9 | **Automatic deletion.** None; every delete is chosen and confirmed by the owner. | Confirmed |
| 7.10 | **Telling the owner which photos failed to sort**, or letting them retry. Not built yet; the owner has decided it should be (see section 9). | Inference |
| 7.11 | **A help centre or public issue page.** Help & feedback in Settings opens an email to the support address, which is also the privacy contact. | Confirmed |

## 8. Open questions for the product owner

1. **Two category systems.** The older 13 photo categories (used by smart albums and search) and the
   newer 27 Smart Categories overlap (for example Travel, Food, Documents, Screenshots in both). Which
   one is the product's official sorting, and should the other be retired?
2. **Single owner.** Is "whoever holds the unlocked phone is the owner" the permanent model?
3. **Lock scope.** Answered, see 9.3.
4. **Recycle bin on Android 10.** Is permanent-only deletion acceptable for those phones?
5. **Ads.** Banners appear only on Albums and Storage insights. Is that the final placement?
6. **Support email.** Which address should replace the public issue page before release?

## 9. Decisions made by the product owner

These are answers to earlier open questions. They are decisions only, and the sections above still
describe the app as it works today.

| # | Decision | Date | Label |
|---|---|---|---|
| 9.1 | The app should tell the owner about photos it could not sort. Today it tries up to three times and then stays silent. | 18 Dec 2026 | Decided, not built |
| 9.2 | Neither the Docs tab nor Google Drive backup is part of the first release. Both stay hidden, as they are in the current build. | 18 Dec 2026 | Decided |
| 9.3 | The owner can lock any category and choose to unlock with fingerprint, a pattern or a password. | 18 Dec 2026 | Decided, built (see 2.3, 4.13) |

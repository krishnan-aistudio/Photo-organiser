# Smart scan (picture model)

A small picture model (41 MB) is packed in the app. While Settings → **Smart scan** is on (the default), the scan
matches every photo against short descriptions ("a photo of food", "a photo of a temple"). The
best match is one more piece of evidence for Smart Categories, next to ML Kit labels and the text
read from the photo. It runs on the phone, on the scan's 720 px thumbnail; no photo is sent anywhere.

The same look at each photo also finds subjects for new categories: see [NEW_CATEGORIES.md](NEW_CATEGORIES.md).

## Model

- **TinyCLIP ViT-40M/32, Text-19M, LAION-400M** (Microsoft, MIT licence):
  https://huggingface.co/wkcn/TinyCLIP-ViT-40M-32-Text-19M-LAION400M
- Only the picture half runs on the phone. It was converted to TFLite with int8 weights
  (`tools/visual/make_model.py`) and is in `app/src/main/assets/visual/`, stored uncompressed in the APK so the app reads it in place.
  `VisualSortTest` checks its SHA-256. A new model file also needs new prompt tables.
  Older app versions download it: from the website repository's `models/`, or before 26 December 2026 from this repository's
  release `model-tinyclip-v1`. Keep both files while those versions are in use.
- **Updating from a version that downloaded it:** the downloaded copy is deleted, and Smart scan stays on or off as it was.
- The text half ran once on a computer: the prompt embeddings are in
  `app/src/main/assets/visual/prompts-v2.bin` (243 KB). The prompts are in `tools/visual/prompts.py`.
- **Why not MobileCLIP:** Apple's MobileCLIP weights are under the Apple ML Research licence, which
  allows research only and rules out commercial products. This app shows ads, so it can't ship them.

## How it is used (`SmartClassifier.visualRules`)

- The model's best group (20 groups, see below, or "other") and its share (softmax over all 121
  prompts, summed per group).
- Share 0.7 or more on a photo with little text: counts on its own (shown).
- Share 0.5 to 0.7, any match on a screenshot or text-heavy picture, and always for notes,
  receipts and selfies: a hint that needs a second sign (a label, words in the text, the front camera).
- Once the model has looked at a photo, ML Kit labels no longer decide food, nature, sports,
  religious, events or places (user rule 2026-12-19): the model does. Labels still count for what
  it doesn't decide (gadgets, memes, selfies, QR codes, boards, documents, maps).
- **Basic sorting** (the ML Kit label rules) has no setting. It is off while Smart scan is on, and
  takes over by itself while Smart scan is off (user rule 2026-12-30). Text, folders and file details
  count either way, and so does what the model already saw in a photo. Switching Smart scan re-sorts.

## Accuracy (618 labelled real photos)

Food-101 dishes (60), CORD shop receipts (40), SUN397 scenes (nature, temples and churches, sports
grounds, airports and landmarks, and everyday rooms, shops and streets that must stay unsorted),
Flickr everyday photos (200, labelled from their captions), and the app's own phone screenshots.
The embeddings of all 618 are in `app/src/test/resources/visual-eval.tsv`; `VisualSortTest` checks
these numbers on every build.

| Share threshold | Right | Wrong | Found (of 323 that have a category) |
|---|---|---|---|
| 0.5 (hint) | 94% | 20 | 77% |
| 0.7 (counts alone) | 99% | 3 | 66% |

Per group at 0.6: food 60/60, receipts 39/40, nature 57/75, sports 48/74, temples/churches 14/30,
places 15/42. Most "wrong" answers were photos the captions didn't call a sport (skateboarding,
surfing) or a party. Temples and places are found least often, so they stay hints in practice.

Model sizes compared (same photos, threshold 0.6):

| TinyCLIP picture model | Parameters | Right | Found | Desktop CPU, 1 thread |
|---|---|---|---|---|
| ViT-8M/16 | 8 M | 95% | 66% | 40 ms |
| ViT-39M/16 | 39 M | 90% | 73% | 137 ms |
| **ViT-40M/32 (used)** | 40 M | 96% | 73% | 48 ms (int8 TFLite: 9 to 27 ms) |
| ViT-61M/32 | 61 M | 96% | 70% | 81 ms |

## Less text reading

Text is read during scans for the categories that depend on it (bills, ID cards, tickets, documents),
not for every picture (user rule 2026-12-19). Once the model has looked, a picture in a WhatsApp,
Telegram or Download folder that is plainly a photo is not read. Plainly a photo means food, scenery,
sports, a temple, an event, a place, a selfie, a gadget or a wallpaper, at share 0.7 or more
(`IndexPolicy.plainPhoto`), or people, animals, vehicles, rooms or outdoors with no sign of a text group
(`IndexPolicy.noTextLikely`: on the labelled pictures this skips 119 instead of 36 of 200 everyday photos and none
of the 191 receipts, cards, x-rays and app screenshots). These are still read, whatever the model says:
- screenshots;
- pictures ML Kit labels as paper, a receipt, a poster or a newspaper;
- pictures with a document word in their folder or name (bill, invoice, ticket, Aadhaar, scan).

Each of them is read once, at 1600 px. An earlier version checked the 720 px thumbnail first, but on an
Android 14 emulator that check cost as much as the read itself (about 3.2 s each on a photo, against 28 ms for
the labels and 102 ms for the picture model; a phone is much faster, but text is the costly step there too).

A paper bill on a dinner table is still read through its "Receipt" label. Reading text on request is unchanged.

Words read from a plain photo also no longer decide the picture categories (Food, Nature, Sports,
Religious, Events, Travel, Technology, Selfies, Wallpapers): a "cricket" T-shirt in a food photo
isn't Sports. The words still decide the text categories (bills, ID cards, tickets, documents,
medical, news...). On pictures that aren't plain photos, words count for every category as before,
because there the text is the content: recipe cards, menus, match scorecards and tour posters. Rules v9.

## More categories (prompts v2, 2026-12-19)

Version 2 of the prompts adds 12 groups, so the model covers 20 categories. They were tested on 900 more
labelled pictures:
- 56 phones, laptops, cameras and headphones, 14 watches and 48 everyday objects (Caltech-101).
- 100 memes (Hateful Memes) and 40 selfies (public selfie sets).
- 192 scanned documents (RVL-CDIP: letters, forms, reports, news articles, ads, invoices).
- 40 charts (ChartQA) and 57 phone photos of QR codes.
- 100 greeting and wishes cards and 25 fireworks photos.
- 50 phone wallpapers and 40 product photos.
- 48 Aadhaar-style cards (synthetic), 30 chest x-rays and 30 handwritten prescriptions (synthetic).

Locked categories are included as well (user rule 2026-12-19: the model runs on the phone). Their lock works as before.

| Group | Share 0.5: found, wrong | Share 0.7: found, wrong | Used as |
|---|---|---|---|
| Gadgets | 52/56, 0 | 48/56, 0 | Technology > Gadgets, counts alone |
| Memes | 67/100, 0 | 50/100, 0 | Memes & Entertainment, counts alone |
| QR codes | 40/57, 0 | 36/57, 0 | QR codes > Barcodes, counts alone |
| Documents | 65/120, 0 | 17/120, 0 | Documents, counts alone |
| Festivals | 24/32, 0 | 16/32, 0 | Festivals & Celebrations, counts alone |
| Wishes cards | 88/93, 1 | 35/93, 1 | Memes & Forwards > Good morning & wishes, counts alone |
| Wallpapers | 33/50, 0 | 30/50, 0 | Wallpapers, counts alone (little text only) |
| Medical | 30/60, 5 | 30/60, 0 | Medical, counts alone (x-rays 30/30; prescriptions are found by their words) |
| ID cards | 48/48, 0 | 48/48, 0 | ID & Personal Documents, hint only |
| Charts | 35/40, 1 | 23/40, 1 | Educational > Infographics, hint only |
| News pages | 9/12, 0 | 5/12, 0 | News, hint only |
| Selfies | 31/40, 6 | 15/40, 1 | Selfies, hint only |

- **Groups that carry text** (memes, documents, cards, QR codes, ID cards, medical, charts, news) count on pictures
  full of text, but never on screenshots.
- **ID cards stay a hint** because bank and membership cards look the same. The Aadhaar test cards are about ten
  cards in several edits, so the 48/48 overstates it. Synthetic passports pasted on documents were mostly read as
  documents and were left out.
- **Not added:**
  - Ads: 1 of 12 found.
  - Tickets, Warranty and Politics: no labelled pictures to test on.
  - Social Media: told apart by app and folder, not by looks.
  - AI Generated: by rule, from provenance only, never from looks.
  - Pets: there is no Pets Smart Category.
- **The trade-off:** more groups split the share, so a few older ones are found less often at 0.7. Nature went from
  43 to 40 of 75 and memes from 64 to 50, with no more wrong answers.
- **Overall:** 98.9% right at 0.7 and 96.3% at 0.5 across all labelled pictures.
- **What is in the test set:** `visual-eval.tsv` has 866 pictures, adding the Caltech-101 (CC BY 4.0), greeting
  card (Apache 2.0) and chest x-ray (CC BY 4.0) embeddings. The other sets don't allow sharing derived files, so
  their numbers come from a one-off run.
- **Updating:** photos are matched again once after the update.

## Size and speed

- APK: the model adds 41 MB and the TFLite runtime (`com.google.ai.edge.litert`) a few MB. Nothing is downloaded.
- Speed: 9 ms per photo (LiteRT 2.4) and 27 ms (TFLite 2.17) on one desktop CPU core; the app uses LiteRT 2.x for this reason. Phones are
  slower; expect roughly 50 to 150 ms per photo on one core, against about 360 ms per photo for the
  whole scan today. Each scan worker uses one thread, so 2 to 4 photos are matched side by side.
- Turning it on makes the next scan match every photo once (only the thumbnail, no labels or text
  again). New photos are matched during their normal analysis.

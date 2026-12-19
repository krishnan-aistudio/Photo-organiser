# Better photo sorting (optional picture model)

Settings → **Better photo sorting** downloads a small picture model (41 MB) and the scan then
matches every photo against short descriptions ("a photo of food", "a photo of a temple"). The
best match is one more piece of evidence for Smart Categories, next to ML Kit labels and the text
read from the photo. It runs on the phone, on the scan's 720 px thumbnail; no photo is sent anywhere.

## Model

- **TinyCLIP ViT-40M/32, Text-19M, LAION-400M** (Microsoft, MIT licence):
  https://huggingface.co/wkcn/TinyCLIP-ViT-40M-32-Text-19M-LAION400M
- Only the picture half runs on the phone. It was converted to TFLite with int8 weights
  (`tools/visual/make_model.py`) and is served from this repository's release `model-tinyclip-v1`.
  The app checks its size and SHA-256 (`domain/VisualSort.kt`) before using it.
- The text half ran once on a computer: the prompt embeddings are in
  `app/src/main/assets/visual/prompts-v2.bin` (164 KB). The prompts are in `tools/visual/prompts.py`.
- **Why not MobileCLIP:** Apple's MobileCLIP weights are under the Apple ML Research licence, which
  allows research only and rules out commercial products. This app shows ads, so it can't ship them.

## How it is used (`SmartClassifier.visualRules`)

- The model's best group (food, nature, sports, religious, events, travel, notes, bills, gadgets,
  memes, selfies, or "other") and its share (softmax over all 80 prompts, summed per group).
- Share 0.7 or more on a photo with little text: counts on its own (shown).
- Memes always carry text, so a meme match of 0.7 or more counts on its own on any picture but a
  screenshot.
- Share 0.5 to 0.7, any match on a screenshot or text-heavy picture, and always for notes,
  receipts and selfies: a hint that needs a second sign (a label, words in the text, the front camera).
- Never used for ID & Personal Documents, Medical or any other text-only category.
- Once the model has looked at a photo, ML Kit labels no longer decide food, nature, sports,
  religious, events or places (user rule 2026-12-19): the model does. Labels still count for what
  it doesn't decide (gadgets, memes, selfies, QR codes, boards, documents, maps).
- Settings → **Natural sorting** (off by default, like Better photo sorting) turns the ML Kit label rules off for every
  category; text, folders, file details and the picture model still count. Switching it re-sorts.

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

## Gadgets, memes and selfies (prompts v2, 2026-12-19)

Tested on 258 more labelled pictures: 56 phones, laptops, cameras and headphones and 14 watches
(Caltech-101), 48 everyday objects that must not be called gadgets (chairs, lamps, cups, tools),
100 memes (Hateful Memes set) and 40 selfies (public selfie sets). Only the Caltech-101 pictures
are in `visual-eval.tsv` (now 736 photos); the meme and selfie sets don't allow sharing derived
files, so their numbers below come from a one-off run.

| Group | Share 0.5 | Share 0.7 | Used as |
|---|---|---|---|
| Gadgets | 53/56 found, 0 wrong | 51/56 found, 0 wrong | Technology → Gadgets, counts alone |
| Memes | 72/100 found, 0 wrong | 64/100 found, 0 wrong | Memes & Entertainment, counts alone |
| Selfies | 31/40 found, 6 wrong | 16/40 found, 1 wrong | Selfies, hint only |

Selfies are mixed up with other photos of people (Flickr portraits), so the front camera or a
"selfie" label is still needed. Pets were not added: there is no Pets Smart Category. With the new
groups the old 618 photos still score the same (all 736 at 0.5: 95% right, 77% found; at 0.7: 99%
right, 67% found). Photos are matched again once after the update; the model file is not
downloaded again.

## Size and speed

- Download: 41 MB once, only when turned on. APK: the TFLite runtime (`com.google.ai.edge.litert`)
  adds a few MB; the model is not in the APK.
- Speed: 9 ms per photo (LiteRT 2.4) and 27 ms (TFLite 2.17) on one desktop CPU core. Phones are
  slower; expect roughly 50 to 150 ms per photo on one core, against about 360 ms per photo for the
  whole scan today. Each scan worker uses one thread, so 2 to 4 photos are matched side by side.
- Turning it on makes the next scan match every photo once (only the thumbnail, no labels or text
  again). New photos are matched during their normal analysis.

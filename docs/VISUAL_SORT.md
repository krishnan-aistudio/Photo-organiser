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
  `app/src/main/assets/visual/prompts-v1.bin` (136 KB). The prompts are in `tools/visual/prompts.py`.
- **Why not MobileCLIP:** Apple's MobileCLIP weights are under the Apple ML Research licence, which
  allows research only and rules out commercial products. This app shows ads, so it can't ship them.

## How it is used (`SmartClassifier.visualRules`)

- The model's best group (food, nature, sports, religious, events, travel, notes, bills, or "other")
  and its share (softmax over all 66 prompts, summed per group).
- Share 0.7 or more on a photo with little text: counts on its own (shown).
- Share 0.5 to 0.7, any match on a screenshot or text-heavy picture, and always for notes and
  receipts: a hint that needs a second sign (a label, words in the text).
- Never used for ID & Personal Documents, Medical or any other text-only category.
- Once the model has looked at a photo, ML Kit labels no longer decide food, nature, sports,
  religious, events or places (user rule 2026-12-19): the model does. Labels still count for what
  it doesn't cover (gadgets, QR codes, boards, documents, selfies, maps).
- Settings → **Old label sorting** (off by default, like Better photo sorting) turns the ML Kit label rules off for every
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

## Size and speed

- Download: 41 MB once, only when turned on. APK: the TFLite runtime (`com.google.ai.edge.litert`)
  adds a few MB; the model is not in the APK.
- Speed: 9 ms per photo (LiteRT 2.4) and 27 ms (TFLite 2.17) on one desktop CPU core. Phones are
  slower; expect roughly 50 to 150 ms per photo on one core, against about 360 ms per photo for the
  whole scan today. Each scan worker uses one thread, so 2 to 4 photos are matched side by side.
- Turning it on makes the next scan match every photo once (only the thumbnail, no labels or text
  again). New photos are matched during their normal analysis.

# Finding photos by how they look

Smart sorting's picture model ([VISUAL_SORT.md](VISUAL_SORT.md)) turns each photo into 512 numbers. The scan keeps them
(one byte each, table `photo_vector`, database version 5), and three features use them, all on the phone:

| Feature | How |
|---|---|
| **Search by description** ("red car", "kids on a beach") | The words are looked up in a list that ships in the app and compared with every photo |
| **More like this** (under an open photo) | Photos whose numbers are close to this photo's |
| **Same scene** groups in Similar photos | Shots within 5 minutes that are very close, whatever their angle, zoom, shape or light |

Photos scanned before this version need one more look: the next scan does only the picture model for them.
With Smart sorting off nothing is stored and search works by keywords as before.

## Search

- `assets/visual/search-v1.bin` (1.9 MB): about 3,000 words and phrases and 559 pairs ("dog" with "beach"), embedded once on a
  computer with the model's text half (`tools/visual/make_search.py`). Words come from `search_words.py` and everyday nouns in WordNet.
- The words of a search are split into the longest known phrases, and their vectors are added up. Words like "two" and "little" are
  skipped. If any other word is unknown ("ramesh beach"), the look isn't used, and keyword search answers alone.
- A photo is shown if the description beats 211 competing descriptions (Smart sorting's subjects): score -2 or more.
  Matches come first, best first, then what keyword search finds. Dates, "large" and the filter chips apply to both.
- Searches for videos, screenshots, documents, receipts and social media stay with keywords.
- Left out on purpose: words for people's ethnicity, religion, health or looks, names of people, nudity and drugs.
- **Free typing** would need the model's text half on the phone: 44.5 million weights, about 45 MB more. On Flickr8k's 1,000 test photos
  and 62 two- or three-word searches, the word list ranked photos about as well (average precision 0.41 for both).

## Accuracy

Measured on photos the model was not tuned on; none of them are in this repository. Unit tests repeat the checks on `visual-eval.tsv`.

- Search, 80 everyday things on 2,500 COCO photos: at -2, 69% of the photos shown really have the thing, and 41% of the photos in which it is
  large are found. COCO's scenes are crowded; clear photos of one thing do better (the unit tests' umbrella, laptop and x-ray searches find all).
- Photos are compared after taking away the average photo (`tools/visual/mean_picture.txt`), which separates them much better.
- More like this, likeness 0.45: at 0.4, 63%, and at 0.5, 75% of the photos shown share a main object with the photo.
- Same scene, likeness 0.85: finds 51% of HPatches' pairs (the same place from another angle or in other light); 6 to 12 in a million
  random pairs reach it. Different moments of one event reach 0.80 to 0.84, so the limit is above that.
- "Same scene" shots do differ, so the app lists them but never includes them in "Select all except best" or in its storage advice.
  Pages, chats, cards and screenshots are left out, because they all look alike to the model.
- Every two photos of a group must be alike, so a series isn't chained into one group. A group of near-copies takes part with its best photo.

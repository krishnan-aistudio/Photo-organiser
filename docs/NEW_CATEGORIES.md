# New categories made by the scan

Besides the built-in Smart Categories, the scan makes categories by itself for what the photos on the
phone show often: dogs, cars, jewellery and so on (user request, 26 December 2026).

## How it works

1. **Recognise.** Smart sorting's picture model already looks at every photo. The same look is also
   compared with the descriptions of 33 subjects (`tools/visual/subjects.py`). The best subject is stored
   with the photo if its share is 0.6 or more (`VisualSort.subject`, "@+dogs" in the labels column).
2. **Make the category.** When the scan ends, `SmartCategoryWorker` counts the photos per subject. A subject
   becomes a category when at least 8 photos show it at 0.7 or more, or 1 in 1,000 photos in a library of
   more than 8,000 (`NewCategories.plan`). In a large library a few odd matches would otherwise be enough.
3. **Fill it.** Every photo with that subject at 0.6 or more goes in, including photos sorted earlier.
   Later scans add new photos. Screenshots never count.

It needs Smart sorting. Without the picture model no new categories are made.

## Rules

- The names come from a fixed list. The app doesn't make up names, and photos of a subject that isn't on
  the list don't become a category.
- No people: no category for a person, babies or children, and faces are not recognised.
- A photo can be in a new category and a built-in one. ID & Personal Documents still shows only there.
- The user can rename or delete a new category (Smart Categories → Manage categories → Auto-created categories).
  A deleted one isn't made again until **Settings → New categories** is turned off and on.
- Turning **New categories** off keeps the categories already made, and scans still add photos to them.
- No category is made if the user already has one with the same name.
- **Clear scan data** removes them, except ones the user renamed, gave keywords or added photos to.

## Accuracy

Measured with the model file the app downloads.

| Photos | Share | In a subject | Right |
|---|---|---|---|
| COCO val2017, first half (2,476 everyday photos; 22 subjects it has labels for) | 0.6 | 767 | 98% |
| Same | 0.7 | 682 | 99% |
| ImageNet validation, 12 of each of its 1,000 classes | 0.6 | 4,461 | 90% |
| Same | 0.7 | 3,633 | 93% |

- ImageNet is the harder set: most of its classes are rare things, and many "wrong" answers are near misses
  (lynx as a cat, a sloth as a monkey, a scuba diver as sea life).
- On the 866 pictures in `visual-eval.tsv`, no receipt, dish, greeting card, x-ray or app screenshot gets a
  subject. 12 or more of the 14 watches are found. `VisualSortTest` checks this on every build.
- Least certain: jewellery, bags, and cows & goats. Dogs, cats, birds, vehicles and rooms are the surest.
- Not tested on photos taken in India or on a real phone gallery.
- COCO and ImageNet pictures and their embeddings are not in the repository, because their licences don't
  clearly allow it. The numbers come from a one-off run.

## Changing the list

Edit `tools/visual/subjects.py` and `SUBJECTS` in `domain/NewCategories.kt` (same keys), run
`tools/visual/make_subjects.py`, and raise `VisualSort.VERSION` so photos are matched again. Test a new
subject on labelled photos first.

## Cost

- APK: 0.4 MB for the table. No extra download.
- Scan: no extra picture reading; only a few hundred multiplications per photo after the model has run.
- After the update every photo is matched again once, because earlier scans didn't store subjects.

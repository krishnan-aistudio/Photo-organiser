# New categories made by the scan

Besides the built-in Smart Categories, the scan makes categories by itself for what the photos on the
phone show: dogs, cars, jewellery and so on (user request, 26 December 2026).

## How it works

1. **Recognise.** Smart sorting's picture model already looks at every photo. The same look is also
   compared with the descriptions of 33 subjects (`tools/visual/subjects.py`). The best subject is stored
   with the photo if its share is 0.6 or more (`VisualSort.subject`, "@+dogs" in the labels column).
2. **Make the category.** When the scan ends, `SmartCategoryWorker` makes a category for every subject that
   at least one photo shows at 0.7 or more (`NewCategories.plan`). One photo is enough: user rule, 26 December 2026.
3. **Fill it.** Every photo with that subject at 0.6 or more goes in, including photos sorted earlier.
   Later scans add new photos. Screenshots never count.

This part needs Smart sorting. Without the picture model no subject categories are made.

## A home for every other photo

Photos that still fit no category don't stay in Unclassified (user request, 26 December 2026). After
sorting, each one goes to the first home that applies (`domain/Homes.kt`):

1. **What it shows:** People, Animals, Vehicles, Home & rooms, Outdoors & buildings, or Things. This comes
   from the photo's subject (dog photos go to Animals if the user deleted "Dogs"), or from a
   broad match at a share of 0.4 or more. "People" doesn't say who is in the photo; faces are not recognised.
2. **Where it came from:** Camera photos, WhatsApp photos, Downloaded photos, or the folder's name
   ("Instagram photos").
3. **Photos from other folders** if the folder has no name.

- Step 1 needs Smart sorting; steps 2 and 3 work without it.
- A home is made the first time a photo needs it. Membership is worked out live and not stored
  (`SmartCategoryStore.effective(Photo)`), so a photo leaves its home once it fits a category.
- Homes are listed, renamed and deleted like the other auto-created categories. Photos of a deleted home go to
  their next one, and to Unclassified only if the user deleted them all.
- The phone's Screenshots folder is left out, because it already has its own album.
- Unclassified can still show photos for a moment during a scan, and when **New categories** is off.

## Rules

- The names come from a fixed list. The app doesn't make up names, and photos of a subject that isn't on
  the list don't become a category.
- No subject for people: no category for a person, babies or children, and faces are not recognised. The broad home "People" holds any photo of people that fits nowhere else.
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
- One wrong photo can now make a wrong category. In random galleries of 300 and 1,000 of these COCO photos, that
  happened about once in 10 and once in 7 galleries, with 18 and 22 categories made each. A stricter share
  (0.8) didn't make it rarer, and 0.9 lost up to 5 good categories per gallery, so it stays at 0.7.
- On the 866 pictures in `visual-eval.tsv`, no receipt, dish, greeting card, x-ray or app screenshot gets a
  subject. 12 or more of the 14 watches are found. `VisualSortTest` checks this on every build.
- Least certain: jewellery, bags, and cows & goats. Dogs, cats, birds, vehicles and rooms are the surest.
- Not tested on photos taken in India or on a real phone gallery.
- COCO and ImageNet pictures and their embeddings are not in the repository, because their licences don't
  clearly allow it. The numbers come from a one-off run.

Broad homes, on the 1,248 of those COCO photos that fit no built-in category and have no subject:

| Home (share 0.4 or more) | Photos | Right |
|---|---|---|
| People | 221 | 99% |
| Animals | 98 | 99% |
| Vehicles | 85 | 86% |
| Home & rooms | 70 | 97% |
| Outdoors & buildings | 108 | not measured: COCO has no labels for it (48 looked at by eye, nearly all fit) |

The other 666 (53%) go by where they came from. Food, sports, objects and text were tried as broad homes too and
left out: too few were right, or a built-in category with stricter rules covers them.

## Changing the list

The broad homes are `H` in `tools/visual/subjects.py` and `Homes.BROAD`. For subjects, edit `tools/visual/subjects.py` and `SUBJECTS` in `domain/NewCategories.kt` (same keys), run
`tools/visual/make_subjects.py`, and raise `VisualSort.VERSION` so photos are matched again. Test a new
subject on labelled photos first.

## Cost

- APK: 0.5 MB for the two tables. No extra download.
- Scan: no extra picture reading; only a few hundred multiplications per photo after the model has run.
- After the update every photo is matched again once, because earlier scans didn't store subjects and broad homes.

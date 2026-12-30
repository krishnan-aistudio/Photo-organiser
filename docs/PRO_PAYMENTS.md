# FrameSort Pro: payments through Google Play

The app is free to install. Pro features are locked until the user starts a subscription, which begins
with a 7-day free trial run by Google Play. Pro also removes the ads, during the trial too. All
payments go through Google Play; the app has no server.

## Names to enter in Play Console

Monetize with Play → Products → Subscriptions. The names can't be changed once used, and the product
ID must match exactly.

| Field | Enter |
|---|---|
| Product ID | `framesort_pro` |
| Name | `FrameSort Pro` |
| Base plan 1 | ID `yearly`, auto-renewing, billing period Yearly |
| Base plan 2 | ID `monthly`, auto-renewing, billing period Monthly |

1. **Create subscription** with the product ID and name.
2. **Add base plan** `yearly`: set the countries and the price, save, then **Activate**.
3. **Add base plan** `monthly` in the same subscription, the same way.

Proposed prices: ₹499 a year and ₹79 a month in India, $14.99 and $2.99 elsewhere. The app shows
whatever Play Console says, in the user's own currency, so changing a price needs no app update. A base
plan that is added or deactivated also appears or disappears by itself.

### The free trial

Do this once for `yearly` and once for `monthly`:

1. On the subscription, press **Add offer**, choose the base plan, and enter the offer ID `free-trial`.
2. Eligibility: **New customer acquisition**, then **Never had this subscription**.
3. Phases: **Add phase**, type **Free trial**, duration **7 days**.
4. Save, then **Activate**.

Google remembers which Google accounts had the trial, so uninstalling and reinstalling doesn't give a
second one, and neither does switching between the plans. Google Play sends the app the trial only
for accounts that can have it; everyone else sees the normal price. Google charges automatically when
the 7 days end unless the user cancels. A different Google account can still get its own trial.

## How it works in the app

- `pro/ProFeature.kt`: `PRO_FEATURES`, the list of Pro features.
- `pro/ProAccess.kt`: the last answer from Google Play, kept on the phone (also through *Clear storage*).
- `pro/PlayBilling.kt`: talks to Google Play. `pro/ProOffers.kt`: the rules, unit tested.
- `ui/components/ProBadge.kt`: PRO badge, the cover over locked screens, and the Upgrade dialog.

Each time the app comes to the front it asks Google Play whether the subscription is running, so
renewals, cancellations, refunds and reinstalls are handled there. Without internet the last answer
stays, so a paid user keeps Pro offline. A purchase is confirmed to Google at once; Google refunds
purchases an app doesn't confirm within three days. Payments that are still pending don't turn Pro on.

Known limits: there is no server checking purchases, so a modified copy of the app could unlock Pro,
and a phone that never goes online again keeps the last answer.

## Testing without paying

1. Play Console → Manage account → Play apps settings → Monetization settings → License testing: add the
   testers' Google accounts. The account that owns the Play Console is always a licence tester.
2. Upload a bundle with payments in it to the closed test and install the app from Google Play.
3. Settings → FrameSort Pro → Upgrade. Google's sheet offers "Test card, always approves".
   Test subscriptions renew every few minutes and end by themselves.

To try the free trial more than once with the same test account, use Google's **Play Billing Lab** app
from the Play Store.

Debug builds also have Settings → **Pro test switch** (act as subscribed). Release builds don't,
because it gives Pro away; `-PproTestMenu=true` adds it. The emulator tests run with Pro on
(`ProTestRunner`).

"Can't load the plans from Google Play" means the product isn't active yet, the app's package isn't
on a Play track for this account, or the phone has no internet or Play Store sign-in.

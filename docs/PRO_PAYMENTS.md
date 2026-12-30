# FrameSort Pro: payments through Google Play

The app is free to install. Everyone gets every Pro feature for 7 days from the first time they open
the app, without giving a payment method. After that, Pro features need a subscription. Pro also
removes the ads. All payments go through Google Play; the app has no server.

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

**Don't add a free-trial offer.** The app already gives 7 free days without asking for payment details.
A "Free trial" offer on a base plan would ask for a payment method and add its days on top.

## How it works in the app

- `pro/ProFeature.kt`: `PRO_FEATURES`, the list of Pro features.
- `pro/ProPlan.kt`: the trial, and the stored trial start and paid flag (kept through *Clear storage*).
- `pro/TrialMemory.kt`: helps a reinstalled app remember the trial (see below).
- `pro/PlayBilling.kt`: talks to Google Play. `pro/ProOffers.kt`: the rules, unit tested.
- `ui/components/ProBadge.kt`: PRO badge, the cover over locked screens, and the Upgrade dialog.

Each time the app comes to the front it asks Google Play whether the subscription is running, so
renewals, cancellations, refunds and reinstalls are handled there. Without internet the last answer
stays, so a paid user keeps Pro offline. A purchase is confirmed to Google at once; Google refunds
purchases an app doesn't confirm within three days. Payments that are still pending don't turn Pro on.

### Reinstalling and the free trial

The day the trial started is also kept in Google Play services' Block Store on the phone, so a
reinstalled app goes on with the old trial. Google keeps it across an uninstall only while Backup is on
(Settings → Google → Backup). A new trial is still possible with Backup off, after a factory reset, or
on another phone. Stopping every case needs a server, or a trial run by Google Play, which asks for a
payment method when it starts. That version is commit 6eec6ba, if it is wanted later.

Known limit: there is no server checking purchases, so a modified copy of the app could unlock Pro.

## Testing without paying

1. Play Console → Manage account → Play apps settings → Monetization settings → License testing: add the
   testers' Google accounts. The account that owns the Play Console is always a licence tester.
2. Upload a bundle with payments in it to the closed test and install the app from Google Play.
3. Settings → FrameSort Pro → Upgrade. Google's sheet offers "Test card, always approves".
   Test subscriptions renew every few minutes and end by themselves.

Debug builds also have Settings → **Pro test switches** (start the trial, end it, act as paid).
Release builds don't, because the switches give Pro away; `-PproTestMenu=true` adds them.

"Can't load the plans from Google Play" means the product isn't active yet, the app's package isn't
on a Play track for this account, or the phone has no internet or Play Store sign-in.

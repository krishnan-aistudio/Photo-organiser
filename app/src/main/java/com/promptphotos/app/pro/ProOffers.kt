/*
  FILE OVERVIEW
  The plain rules of selling Pro, with no Google Play code so they are easy to unit test: the product
  id, how the plans Play returns become the choices in the Upgrade dialog, and when a phone counts
  as paid. PlayBilling.kt talks to Google Play and uses these.
*/

package com.promptphotos.app.pro

/** One subscription in Play Console; its base plans (monthly, yearly) are the choices. Prices live only in Play Console. */
const val PRO_PRODUCT_ID = "framesort_pro"

/** One step of a plan's price: [micros] is the price x 1,000,000 (0 = free), [forever] = repeats until cancelled. */
data class PricePhase(val price: String, val micros: Long, val currency: String, val period: String, val cycles: Int, val forever: Boolean)

/** One way to buy a base plan, as Google Play returns it. [offerId] is null for the plan at its normal price. */
data class PlayOffer(val basePlanId: String, val offerId: String?, val token: String, val phases: List<PricePhase>)

/** One choice in the Upgrade dialog. */
data class ProOffer(
    val basePlanId: String,
    val token: String,
    /** Price with its currency sign, written by Google Play for the user's country. */
    val price: String,
    val micros: Long,
    val currency: String,
    /** ISO 8601 length of one billing period, such as P1M or P1Y. */
    val period: String,
    /** Days free before the first payment, 0 for none. */
    val freeDays: Int = 0,
) {
    /** "Monthly", "Yearly" or "Every 3 months". */
    val title: String get() = when (ProOffers.months(period)) {
        1 -> "Monthly"
        12 -> "Yearly"
        0 -> "Weekly"
        else -> "Every ${ProOffers.months(period)} months"
    }
    /** What follows the price: "a month", "a year", "every 3 months". */
    val per: String get() = when (val m = ProOffers.months(period)) {
        1 -> "a month"
        12 -> "a year"
        0 -> "a week"
        else -> "every $m months"
    }
}

/** A purchase as far as access is concerned. */
data class ProPurchase(val products: List<String>, val purchased: Boolean, val pending: Boolean)

object ProOffers {
    /** Whole months in an ISO period (P1M, P3M, P1Y); 0 for periods counted in weeks or days. */
    fun months(period: String): Int {
        val n = period.filter { it.isDigit() }.toIntOrNull() ?: return 0
        return when { period.endsWith("Y") -> n * 12; period.endsWith("M") -> n; else -> 0 }
    }

    /** Days in an ISO period (P7D, P1W, P1M). */
    fun days(period: String): Int {
        val n = period.filter { it.isDigit() }.toIntOrNull() ?: return 0
        return when (period.last()) { 'D' -> n; 'W' -> n * 7; 'M' -> n * 30; 'Y' -> n * 365; else -> 0 }
    }

    /**
     * One choice per renewing base plan, longest period first. Play lists only offers this user can
     * have, so a free-trial offer (if one is set up) is used when present, else the normal price.
     */
    fun choices(offers: List<PlayOffer>): List<ProOffer> = offers
        .filter { it.phases.lastOrNull()?.forever == true }
        .groupBy { it.basePlanId }
        .mapNotNull { (_, group) ->
            fun freeDays(o: PlayOffer) = o.phases.firstOrNull()?.takeIf { it.micros == 0L }?.let { days(it.period) * it.cycles.coerceAtLeast(1) } ?: 0
            // Only a trial straight into the normal price; an offer with other discounted steps isn't described by the dialog.
            val trial = group.filter { it.phases.size == 2 && freeDays(it) > 0 }.maxByOrNull(::freeDays)
            val pick = trial ?: group.firstOrNull { it.offerId == null } ?: return@mapNotNull null
            val p = pick.phases.last()
            ProOffer(pick.basePlanId, pick.token, p.price, p.micros, p.currency, p.period, freeDays(pick))
        }
        .sortedByDescending { months(it.period) }

    /** How much cheaper [offer] is than paying the monthly plan for as long, in whole percent; null when not cheaper. */
    fun savingPercent(offer: ProOffer, all: List<ProOffer>): Int? {
        val months = months(offer.period)
        val monthly = all.firstOrNull { months(it.period) == 1 && it.currency == offer.currency } ?: return null
        if (months <= 1 || monthly.micros <= 0) return null
        return (100 - offer.micros * 100.0 / (monthly.micros * months)).toInt().takeIf { it > 0 }
    }

    /**
     * Whether the phone counts as paid after Google Play answered with [purchases].
     * A finished purchase turns Pro on; a pending one does not. No purchase turns it off, but only when
     * [online]: without internet Play can answer "nothing", and a paid user must keep Pro offline.
     */
    fun paidAfter(wasPaid: Boolean, purchases: List<ProPurchase>, online: Boolean): Boolean = when {
        purchases.any { it.purchased && PRO_PRODUCT_ID in it.products } -> true
        online -> false
        else -> wasPaid
    }
}

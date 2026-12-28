package com.promptphotos.app

import com.promptphotos.app.pro.PRO_PRODUCT_ID
import com.promptphotos.app.pro.PlayOffer
import com.promptphotos.app.pro.PricePhase
import com.promptphotos.app.pro.ProOffers
import com.promptphotos.app.pro.ProPurchase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of selling Pro: plans shown, savings, and when a phone counts as paid. */
class ProOffersTest {
    private fun price(rupees: Int, period: String) = PricePhase("₹$rupees.00", rupees * 1_000_000L, "INR", period, 0, forever = true)
    private fun free(period: String) = PricePhase("Free", 0, "INR", period, 1, forever = false)
    private val monthly = PlayOffer("monthly", null, "m", listOf(price(79, "P1M")))
    private val yearly = PlayOffer("yearly", null, "y", listOf(price(499, "P1Y")))

    @Test fun yearlyComesFirstWithItsSaving() {
        val c = ProOffers.choices(listOf(monthly, yearly))
        assertEquals(listOf("yearly", "monthly"), c.map { it.basePlanId })
        assertEquals(listOf("Yearly", "Monthly"), c.map { it.title })
        assertEquals(listOf("a year", "a month"), c.map { it.per })
        assertEquals("₹499.00", c[0].price)
        assertEquals(47, ProOffers.savingPercent(c[0], c))
        assertNull(ProOffers.savingPercent(c[1], c))
    }

    @Test fun noSavingWithoutAMonthlyPlanOrWhenNotCheaper() {
        assertNull(ProOffers.choices(listOf(yearly)).let { ProOffers.savingPercent(it[0], it) })
        val dear = PlayOffer("yearly", null, "y", listOf(price(948, "P1Y")))
        assertNull(ProOffers.choices(listOf(monthly, dear)).let { ProOffers.savingPercent(it[0], it) })
    }

    @Test fun freeTrialOfferIsUsedWhenPlayListsOne() {
        val trial = PlayOffer("yearly", "trial", "t", listOf(free("P1W"), price(499, "P1Y")))
        val c = ProOffers.choices(listOf(yearly, trial, monthly))
        assertEquals("t", c[0].token); assertEquals(7, c[0].freeDays); assertEquals("₹499.00", c[0].price)
        assertEquals(0, c[1].freeDays)
    }

    @Test fun discountStepsAndPrepaidPlansAreNotShown() {
        val intro = PlayOffer("monthly", "intro", "i", listOf(PricePhase("₹9.00", 9_000_000, "INR", "P1M", 1, false), price(79, "P1M")))
        assertEquals("m", ProOffers.choices(listOf(intro, monthly)).single().token)
        val prepaid = PlayOffer("prepaid", null, "p", listOf(PricePhase("₹79.00", 79_000_000, "INR", "P1M", 1, false)))
        assertTrue(ProOffers.choices(listOf(prepaid)).isEmpty())
    }

    @Test fun otherPeriodsReadWell() {
        val quarter = ProOffers.choices(listOf(PlayOffer("q", null, "q", listOf(price(199, "P3M"))))).single()
        assertEquals("Every 3 months", quarter.title); assertEquals("every 3 months", quarter.per)
    }

    private val bought = ProPurchase(listOf(PRO_PRODUCT_ID), purchased = true, pending = false)

    @Test fun aFinishedPurchaseTurnsProOn() {
        assertTrue(ProOffers.paidAfter(false, listOf(bought), online = true))
        assertFalse("something else was bought", ProOffers.paidAfter(false, listOf(bought.copy(products = listOf("other"))), online = true))
    }

    @Test fun aPendingPaymentDoesNot() {
        assertFalse(ProOffers.paidAfter(false, listOf(bought.copy(purchased = false, pending = true)), online = true))
    }

    @Test fun proEndsOnlyWhenPlaySaysSoOnline() {
        assertFalse(ProOffers.paidAfter(true, emptyList(), online = true))
        assertTrue("offline keeps Pro", ProOffers.paidAfter(true, emptyList(), online = false))
        assertFalse(ProOffers.paidAfter(false, emptyList(), online = false))
    }
}

/*
  FILE OVERVIEW
  Selling Pro through Google Play. Connects to the Play Store app, loads the plans and prices for the
  Upgrade dialog, starts a purchase, confirms ("acknowledges") it so Google doesn't refund it, and on
  every return to the app checks whether the subscription is still running (this also restores Pro
  after a reinstall). The result is stored by ProAccess, so Pro keeps working offline.
  Product and plan names: docs/PRO_PAYMENTS.md. The rules without Play code: ProOffers.kt.
*/

package com.promptphotos.app.pro

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What the app should react to. */
enum class ShopEvent {
    /** The paid status was checked with Google Play (it may have changed). */
    CHECKED,
    /** Pro was just bought. */
    BOUGHT,
    /** Paid with a method that takes time (cash, some bank transfers); Pro starts when Google confirms it. */
    PENDING,
    /** The purchase didn't go through (not used when the user just closed Google's sheet). */
    FAILED,
    /** "Restore" found a subscription, or none. */
    RESTORED, NOTHING_TO_RESTORE,
    /** Google Play couldn't be reached for "Restore". */
    UNREACHABLE,
}

/** Whether the plans can be shown. */
enum class ShopState { LOADING, READY, UNAVAILABLE }

/** Google Play purchases, for the whole app. All calls are safe to repeat and return at once. */
object PlayBilling {
    private const val TAG = "PlayBilling"

    /** The choices for the Upgrade dialog, with prices from Google Play. */
    var plans by mutableStateOf<List<ProOffer>>(emptyList())
        internal set
    var state by mutableStateOf(ShopState.LOADING)
        private set
    /** A payment is waiting for Google's confirmation. */
    var pending by mutableStateOf(false)
        private set

    private val _events = MutableSharedFlow<ShopEvent>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events = _events.asSharedFlow()

    private var client: BillingClient? = null
    /** Work waiting for the connection: called with true once connected, false if that failed. */
    private val waiting = ArrayList<(Boolean) -> Unit>()
    /** The product as last loaded; Google Play needs it to start a purchase. */
    @Volatile private var product: ProductDetails? = null

    /** Checks with Google Play whether a subscription or its free trial is running. Called when the app starts and each time it comes back to the front. */
    fun refresh(ctx: Context) = checkPurchases(ctx.applicationContext, restoring = false)

    /** The "Restore" button: the same check, with an answer for the user. */
    fun restore(ctx: Context) = checkPurchases(ctx.applicationContext, restoring = true)

    /** Loads the plans and their current prices. */
    fun loadPlans(ctx: Context) {
        state = ShopState.LOADING
        connected(ctx.applicationContext) { ok ->
            val c = client
            if (!ok || c == null) { state = ShopState.UNAVAILABLE; return@connected }
            val params = QueryProductDetailsParams.newBuilder().setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRO_PRODUCT_ID).setProductType(BillingClient.ProductType.SUBS).build(),
                ),
            ).build()
            c.queryProductDetailsAsync(params) { result, found ->
                val details = found.productDetailsList.firstOrNull { it.productId == PRO_PRODUCT_ID }
                val choices = ProOffers.choices(details?.subscriptionOfferDetails.orEmpty().map(::playOffer))
                if (result.responseCode == BillingResponseCode.OK && details != null && choices.isNotEmpty()) {
                    product = details
                    plans = choices
                    state = ShopState.READY
                } else {
                    // Not set up in Play Console yet, or this copy of the app wasn't installed from Google Play.
                    Log.w(TAG, "No plans: ${result.responseCode} ${result.debugMessage} ${found.unfetchedProductList.map { it.statusCode }}")
                    state = ShopState.UNAVAILABLE
                }
            }
        }
    }

    /** Opens Google Play's payment sheet for [plan]; the outcome arrives as a [ShopEvent]. Call from the main thread. */
    fun buy(activity: Activity, plan: ProOffer) {
        val c = client
        val details = product
        if (c == null || details == null) { emit(ShopEvent.FAILED); return }
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(plan.token).build()),
        ).build()
        val result = c.launchBillingFlow(activity, params)
        if (result.responseCode != BillingResponseCode.OK) onFlowEnded(activity.applicationContext, result, null)
    }

    /** Google Play's page for changing the plan, the payment method or cancelling. */
    fun manageUri(ctx: Context): Uri =
        Uri.parse("https://play.google.com/store/account/subscriptions?sku=$PRO_PRODUCT_ID&package=${ctx.packageName}")

    // ---------------------------------------------------------------- inside

    private fun emit(e: ShopEvent) { _events.tryEmit(e) }

    /** Runs [then] once connected to the Play Store app, connecting first if needed. */
    private fun connected(ctx: Context, then: (Boolean) -> Unit) {
        val c = synchronized(waiting) {
            val c = client ?: BillingClient.newBuilder(ctx)
                .setListener { result, purchases -> onFlowEnded(ctx, result, purchases) }
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build().also { client = it }
            if (!c.isReady) {
                waiting += then
                // Someone else is already connecting: their answer serves this call too.
                if (waiting.size > 1) return
            }
            c
        }
        if (c.isReady) { then(true); return }
        c.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                val ok = result.responseCode == BillingResponseCode.OK
                if (!ok) Log.w(TAG, "Can't connect: ${result.responseCode} ${result.debugMessage}")
                answer(ok)
            }
            override fun onBillingServiceDisconnected() = answer(false)
        })
    }

    /** Tells everyone waiting how connecting went. */
    private fun answer(ok: Boolean) {
        val all = synchronized(waiting) { waiting.toList().also { waiting.clear() } }
        all.forEach { it(ok) }
    }

    /** Asks Google Play for the running subscriptions and stores the answer. */
    private fun checkPurchases(ctx: Context, restoring: Boolean) = connected(ctx) { ok ->
        val c = client
        // Play can't be asked (offline, no Play Store): what was last known stays.
        if (!ok || c == null) { if (restoring) emit(ShopEvent.UNREACHABLE); return@connected }
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        c.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode != BillingResponseCode.OK) {
                if (restoring) emit(ShopEvent.UNREACHABLE)
                return@queryPurchasesAsync
            }
            val online = isOnline(ctx)
            store(ctx, purchases, online)
            emit(
                when {
                    !restoring -> ShopEvent.CHECKED
                    ProAccess.subscribed(ctx) -> ShopEvent.RESTORED
                    online -> ShopEvent.NOTHING_TO_RESTORE
                    else -> ShopEvent.UNREACHABLE
                },
            )
        }
    }

    /** Google's payment sheet closed. */
    private fun onFlowEnded(ctx: Context, result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingResponseCode.OK -> {
                val mine = purchases.orEmpty().filter { PRO_PRODUCT_ID in it.productIds() }
                if (mine.isEmpty()) { refresh(ctx); return }
                // A new purchase only ever adds; dropping Pro is left to the full check.
                store(ctx, mine, online = false)
                emit(if (mine.any { it.purchaseState == Purchase.PurchaseState.PURCHASED }) ShopEvent.BOUGHT else ShopEvent.PENDING)
            }
            BillingResponseCode.USER_CANCELED -> {}
            // Bought before (another phone, a reinstall): just turn it on.
            BillingResponseCode.ITEM_ALREADY_OWNED -> restore(ctx)
            else -> {
                Log.w(TAG, "Purchase failed: ${result.responseCode} ${result.debugMessage}")
                emit(ShopEvent.FAILED)
            }
        }
    }

    /** Stores what [purchases] mean for Pro, and confirms new ones. */
    private fun store(ctx: Context, purchases: List<Purchase>, online: Boolean) {
        val seen = purchases.map {
            ProPurchase(it.productIds(), it.purchaseState == Purchase.PurchaseState.PURCHASED, it.purchaseState == Purchase.PurchaseState.PENDING)
        }
        ProAccess.setSubscribed(ctx, ProOffers.paidAfter(ProAccess.subscribed(ctx), seen, online))
        pending = seen.any { it.pending && PRO_PRODUCT_ID in it.products }
        // Google refunds a purchase the app doesn't confirm within three days. If this fails, the next check tries again.
        purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && !it.isAcknowledged }.forEach { p ->
            client?.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { r ->
                if (r.responseCode != BillingResponseCode.OK) Log.w(TAG, "Not confirmed yet: ${r.responseCode} ${r.debugMessage}")
            }
        }
    }

    private fun Purchase.productIds(): List<String> = productsList.map { it.productId }

    /** Google Play's own classes turned into the plain ones the rules use. */
    private fun playOffer(o: ProductDetails.SubscriptionOfferDetails) = PlayOffer(
        o.basePlanId, o.offerId, o.offerToken,
        o.pricingPhases.pricingPhaseList.map {
            PricePhase(
                it.formattedPrice, it.priceAmountMicros, it.priceCurrencyCode, it.billingPeriod, it.billingCycleCount,
                forever = it.recurrenceMode == ProductDetails.RecurrenceMode.INFINITE_RECURRING,
            )
        },
    )

    /** True when the phone has working internet right now. */
    private fun isOnline(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }
}

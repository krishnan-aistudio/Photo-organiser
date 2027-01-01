/*
  FILE OVERVIEW
  The ad watched to open a Pro feature: loads one rewarded ad when the user agrees to it, shows it,
  and tells the caller how it ended (AppViewModel.watchAd).
*/

package com.promptphotos.app.ads

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.promptphotos.app.BuildConfig

/** How "Watch ad" ended. */
enum class AdEnd { REWARDED, CLOSED_EARLY, NO_AD }

/** All calls are made on the main thread, as the ad SDK requires. */
object RewardedAds {
    /** An ad is being fetched; the button shows it. */
    var loading by mutableStateOf(false)
        private set

    /** Tests: answer like this instead of loading an ad. */
    internal var standIn: AdEnd? = null

    /** Tests: never ask for an ad. */
    internal var off = false

    private const val LOAD_TIMEOUT_MS = 10_000L

    /** Counts requests, so an ad that arrives after the user left isn't shown. */
    private var request = 0

    /** Offered only when consent allows ads and this build has a rewarded ad unit. */
    val available: Boolean
        get() = standIn != null || (!off && BuildConfig.ADS_ENABLED && BuildConfig.REWARDED_AD_UNIT_ID.isNotEmpty() && Ads.ready.value)

    /** Shows one ad. [onEnd] runs once the ad is closed, or when none can be shown. */
    fun watch(activity: Activity, onEnd: (AdEnd) -> Unit) {
        if (loading) return
        standIn?.let { end -> onEnd(end); return }
        loading = true
        val mine = ++request
        // A slow connection shouldn't keep the user waiting: after a while it counts as no ad.
        Handler(Looper.getMainLooper()).postDelayed({ if (loading && mine == request) { cancelLoading(); onEnd(AdEnd.NO_AD) } }, LOAD_TIMEOUT_MS)
        RewardedAd.load(activity, BuildConfig.REWARDED_AD_UNIT_ID, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
            override fun onAdFailedToLoad(error: LoadAdError) {
                Log.w("Ads", "Rewarded ad failed: ${error.code} ${error.message}")
                if (mine != request) return
                loading = false
                onEnd(AdEnd.NO_AD)
            }

            override fun onAdLoaded(ad: RewardedAd) {
                if (mine != request) return
                loading = false
                // The user went to another app meanwhile: don't play an ad over it.
                if ((activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) != true) return
                var earned = false
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdDismissedFullScreenContent() = onEnd(if (earned) AdEnd.REWARDED else AdEnd.CLOSED_EARLY)
                    override fun onAdFailedToShowFullScreenContent(error: AdError) {
                        Log.w("Ads", "Rewarded ad not shown: ${error.code} ${error.message}")
                        onEnd(AdEnd.NO_AD)
                    }
                }
                ad.show(activity) { earned = true }
            }
        })
    }

    /** The button went away while an ad was loading: forget that ad. */
    fun cancelLoading() { if (loading) { request++; loading = false } }
}

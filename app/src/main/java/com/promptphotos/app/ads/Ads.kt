/*
  FILE OVERVIEW
  All advertising (AdMob) and the consent form (Google UMP), kept away from the app's logic.
  Ad ids and the on/off switch come from build.gradle.kts. Banners appear only on Home, Albums and
  Insights, never on clean-up, deletion or photo screens.
*/

package com.promptphotos.app.ads

import android.app.Activity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.promptphotos.app.BuildConfig
import java.util.concurrent.atomic.AtomicBoolean

/**
 * All advertising lives here, away from the app's logic. Ad ids come from build.gradle.kts.
 *
 * Rules kept by the screens: banners only on Home, Albums and Insights; never on the
 * clean-up review, deletion or photo preview screens; no ad ever blocks a feature.
 */
object Ads {
    /** Makes sure the SDK is initialised only once. */
    private val started = AtomicBoolean(false)
    /** True once consent allows ads and the SDK is ready. Banners stay hidden until then. */
    val ready = mutableStateOf(false)
    /** True when the user is in a region where a privacy-options entry point is required. */
    val privacyOptionsRequired = mutableStateOf(false)

    /** Asks for consent where the law requires it (EEA/UK), then starts the ad SDK. */
    fun start(activity: Activity) {
        if (!BuildConfig.ADS_ENABLED) return
        /** Consent status for this device. */
        val info = UserMessagingPlatform.getConsentInformation(activity)
        // Refresh consent info, then show the consent form if the law requires it.
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { _ ->
                    afterConsent(activity, info)
                }
            },
            { _ -> afterConsent(activity, info) },
        )
        // Consent from an earlier session can be used straight away.
        if (info.canRequestAds()) initSdk(activity)
    }

    /** Called when consent is known: remember whether a privacy entry point is needed, then start ads if allowed. */
    private fun afterConsent(activity: Activity, info: ConsentInformation) {
        privacyOptionsRequired.value =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (info.canRequestAds()) initSdk(activity)
    }

    /** Initialises the Mobile Ads SDK once; banners appear when it is ready. */
    private fun initSdk(activity: Activity) {
        if (!started.compareAndSet(false, true)) return
        MobileAds.initialize(activity.applicationContext) { ready.value = true }
    }

    /** Lets the user change their ad consent (Settings → Privacy). */
    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { }
    }
}

/** A clearly labelled banner. Shows nothing until ads are allowed and ready. */
@Composable
fun BannerAd(modifier: Modifier = Modifier) {
    // Ads switched off at build time: nothing to show.
    if (!BuildConfig.ADS_ENABLED) return
    /** Re-composes when the SDK becomes ready. */
    val ready by Ads.ready
    if (!ready) return
    /** Banner width = screen width minus the screen's side padding. */
    val widthDp = LocalConfiguration.current.screenWidthDp - 32
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "Advertisement", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 2.dp),
        )
        // The AdMob view hosted inside Compose.
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx ->
                AdView(ctx).apply {
                    setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, widthDp))
                    adUnitId = BuildConfig.BANNER_AD_UNIT_ID
                    loadAd(AdRequest.Builder().build())
                }
            },
            // Free the ad view when it leaves the screen.
            onRelease = { it.destroy() },
        )
    }
}

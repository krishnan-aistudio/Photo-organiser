package com.promptphotos.app

import android.app.Application
import androidx.test.runner.AndroidJUnitRunner
import com.promptphotos.app.ads.RewardedAds

/** Runs the on-device tests without the "Watch an ad" question, so they reach Pro features directly; ProAdTest turns it on. */
class NoRewardedAdsRunner : AndroidJUnitRunner() {
    override fun callApplicationOnCreate(app: Application) {
        RewardedAds.off = true
        super.callApplicationOnCreate(app)
    }
}

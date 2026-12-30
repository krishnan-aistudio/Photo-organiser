package com.promptphotos.app

import android.app.Application
import androidx.test.runner.AndroidJUnitRunner
import com.promptphotos.app.pro.ProAccess

/** Runs the on-device tests with Pro on, so they can reach every feature; ProE2ETest switches it off itself. */
class ProTestRunner : AndroidJUnitRunner() {
    override fun callApplicationOnCreate(app: Application) {
        ProAccess.pretend(app, true)
        super.callApplicationOnCreate(app)
    }
}

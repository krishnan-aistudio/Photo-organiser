/*
  FILE OVERVIEW
  The threads the scan analyses photos on. While nobody waits for the scan (the app is away) and the
  phone isn't charging, they run at Android's background priority, which phones normally serve with
  their small, economical cores. In the app, or on a charger, they run at full speed.
*/

package com.promptphotos.app.work

import android.content.Context
import android.os.BatteryManager
import android.os.Process
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** One thread that sets its own pace before every task. It ends by itself after ten seconds without work (ML Kit still uses it while closing). */
class GentleThread(private val gentle: () -> Boolean) : Executor {
    /** The pace set last, so the system is only asked when it changes; null on a new thread, which starts at its maker's pace. */
    @Volatile private var slow: Boolean? = null
    private val pool = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { task -> slow = null; Thread(task, "scan") }
        .apply { allowCoreThreadTimeOut(true) }

    override fun execute(task: Runnable) = pool.execute { pace(); task.run() }

    /** Sets the calling thread's pace; call it only on this thread. */
    private fun pace() {
        val now = gentle()
        if (now == slow) return
        try {
            Process.setThreadPriority(if (now) Process.THREAD_PRIORITY_BACKGROUND else Process.THREAD_PRIORITY_DEFAULT)
            slow = now
        } catch (_: Exception) { /* not allowed: keep the old pace */ }
    }

    companion object {
        /** True while the app isn't on the screen and the phone runs on its battery. */
        fun gentleNow(ctx: Context): Boolean {
            if (AppOnScreen.state.value == true) return false
            val battery = ctx.applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            return battery?.isCharging != true
        }
    }
}

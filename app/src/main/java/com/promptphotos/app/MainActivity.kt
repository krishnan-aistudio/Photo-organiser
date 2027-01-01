/*
  FILE OVERVIEW
  The main Activity (screen host) of the app; ManageSpaceActivity is the only other one.
  Everything visible is Jetpack Compose UI drawn inside it.
*/

package com.promptphotos.app

import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.lifecycleScope
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.promptphotos.app.ui.AppRoot
import com.promptphotos.app.ui.theme.AppTheme
import com.promptphotos.app.work.AppOnScreen

/**
 * The main Activity. It hosts the Compose UI and owns the shared AppViewModel. A FragmentActivity
 * (a ComponentActivity) so the fingerprint / screen-lock prompt can be shown.
 */
class MainActivity : FragmentActivity() {
    /** The main view model; `by viewModels()` keeps the same instance across rotations. */
    private val vm: AppViewModel by viewModels()

    /** Called when the Activity is created (app opened, or recreated after rotation). */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Draw behind the status and navigation bars (modern Android look).
        enableEdgeToEdge()
        // Shortcuts on the app icon; the one tapped opens its screen (not again after a rotation).
        lifecycleScope.launch(Dispatchers.IO) { Shortcuts.publish(applicationContext) }
        if (savedInstanceState == null) intent?.getStringExtra(Shortcuts.EXTRA)?.let(vm::openShortcut)
        // Compose content: the app theme wrapping the root composable, which decides which screen to show.
        setContent {
            AppTheme(vm.theme) { AppRoot(vm) }
        }
        // Permissions can be changed in system settings while the app is away: check on every return.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                if (vm.phase != Phase.SPLASH) vm.recheckAccess()
            }
            override fun onStart(owner: LifecycleOwner) { AppOnScreen.state.value = true }
            // Leaving the app locks ID & Personal Documents again.
            override fun onStop(owner: LifecycleOwner) { vm.idUnlocked = false; AppOnScreen.state.value = false }
        })
    }

    /** A shortcut on the app icon was tapped while the app is already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Shortcuts.EXTRA)?.let(vm::openShortcut)
    }
}

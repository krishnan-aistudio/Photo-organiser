/*
  FILE OVERVIEW
  The top of the Compose UI: decides which phase is shown (splash, onboarding, permission, app),
  requests permissions, hosts Android's delete/trash consent dialog, handles the Back button, maps
  every Route to its screen, draws the bottom navigation (Home, Photos, Videos, Albums), and hosts
  the shared delete confirmation dialog and feedback snackbar used by every screen.
*/

package com.promptphotos.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.app.ActivityCompat
import com.promptphotos.app.AppViewModel
import com.promptphotos.app.Phase
import com.promptphotos.app.Route
import com.promptphotos.app.Tabs
import com.promptphotos.app.ads.Ads
import com.promptphotos.app.permissions.MediaAccess
import com.promptphotos.app.ui.screens.AddToAlbumScreen
import com.promptphotos.app.ui.screens.AlbumDetailScreen
import com.promptphotos.app.ui.screens.AlbumsTab
import com.promptphotos.app.ui.screens.BlurredScreen
import com.promptphotos.app.ui.screens.CleanUpTab
import com.promptphotos.app.ui.screens.CompareScreen
import com.promptphotos.app.ui.screens.DuplicatesScreen
import com.promptphotos.app.ui.screens.EditDocScreen
import com.promptphotos.app.ui.screens.FoldersScreen
import com.promptphotos.app.ui.screens.HomeTab
import com.promptphotos.app.ui.screens.InsightsTab
import com.promptphotos.app.ui.screens.LargeFilesScreen
import com.promptphotos.app.ui.screens.OnboardingScreen
import com.promptphotos.app.ui.screens.OrganisationScreen
import com.promptphotos.app.ui.screens.OrganiseAlbumScreen
import com.promptphotos.app.ui.screens.OrganiseScreen
import com.promptphotos.app.ui.screens.PermissionScreen
import com.promptphotos.app.ui.screens.PhotoScreen
import com.promptphotos.app.ui.screens.PickPhotosScreen
import com.promptphotos.app.ui.screens.PrivacyPolicyScreen
import com.promptphotos.app.ui.screens.ReceiptScreen
import com.promptphotos.app.ui.screens.RecycleBinScreen
import com.promptphotos.app.ui.screens.ReviewDeleteScreen
import com.promptphotos.app.ui.screens.ScreenshotsScreen
import com.promptphotos.app.ui.screens.SearchTab
import com.promptphotos.app.ui.screens.SettingsScreen
import com.promptphotos.app.ui.screens.SimilarScreen
import com.promptphotos.app.ui.screens.SmartCategoriesScreen
import com.promptphotos.app.ui.screens.SmartCategoryAssignScreen
import com.promptphotos.app.ui.screens.SmartCategoryDetailScreen
import com.promptphotos.app.ui.screens.SmartCategoryManageScreen
import com.promptphotos.app.ui.screens.GalleryScreen
import com.promptphotos.app.ui.screens.VideoPlayerScreen
import com.promptphotos.app.ui.screens.VideoReviewListScreen
import com.promptphotos.app.ui.screens.VideoReviewScreen
import com.promptphotos.app.ui.screens.SplashScreen
import com.promptphotos.app.ui.screens.PhotosTab
import com.promptphotos.app.ui.screens.VideosTab
import com.promptphotos.app.ui.components.DeleteMediaDialog
import com.promptphotos.app.ui.components.FeedbackSnackbar

/** Walks up the context wrappers to find the hosting Activity (needed for permission and ad APIs). */
fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Opens this app's page in system settings (the only way once a permission is permanently denied). */
fun Context.openAppSettings() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

/** Shared ways for any screen to ask for media access. */
/** Permission actions handed to screens: ask again, open settings, and whether Android stopped asking. */
class AccessActions(val request: () -> Unit, val openSettings: () -> Unit, val permanentlyDenied: Boolean)

/** Root composable: shows the screen for the current start-up phase. */
@Composable
fun AppRoot(vm: AppViewModel) {
    val ctx = LocalContext.current
    /** True once Android will no longer show the permission dialog. */
    var permanentlyDenied by remember { mutableStateOf(false) }
    /** Media permissions plus the optional notification permission. */
    val perms = remember { MediaAccess.mediaPermissions() + MediaAccess.optionalPermissions() }
    /** Launches Android's permission dialog and re-checks access afterwards. */
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.recheckAccess()
        val act = ctx.findActivity()
        // If Android won't show the dialog again, the only way is the system settings page.
        permanentlyDenied = vm.access == com.promptphotos.app.permissions.Access.NONE && act != null &&
            MediaAccess.mediaPermissions().none { p -> ActivityCompat.shouldShowRequestPermissionRationale(act, p) }
    }
    /** Bundles the permission actions for the screens. */
    val access = AccessActions(
        request = { permLauncher.launch(perms) },
        openSettings = { ctx.openAppSettings() },
        permanentlyDenied = permanentlyDenied,
    )

    // Start-up phases.
    when (vm.phase) {
        Phase.SPLASH -> SplashScreen(onDone = { vm.finishSplash() })
        Phase.ONBOARDING -> OnboardingScreen(onDone = { vm.finishOnboarding() })
        Phase.PERMISSION -> PermissionScreen(access, onSkip = { vm.continueWithoutAccess() })
        Phase.APP -> MainApp(vm, access)
    }
}

/** The app after start-up: ad consent, consent dialogs, Back handling and the route -> screen mapping. */
@Composable
private fun MainApp(vm: AppViewModel, access: AccessActions) {
    val ctx = LocalContext.current
    // Start the ad consent flow once.
    LaunchedEffect(Unit) { ctx.findActivity()?.let { Ads.start(it) } }

    // Android's own "Allow this app to move to bin / delete?" dialog.
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onConsentResult(it.resultCode == Activity.RESULT_OK)
    }
    // Whenever the view model asks for consent, show Android's dialog.
    LaunchedEffect(vm.consentRequest) {
        vm.consentRequest?.let { consentLauncher.launch(IntentSenderRequest.Builder(it).build()) }
    }

    // Back closes the top screen; on the main tabs it returns to Home first.
    // (Screens in selection mode register their own Back handler, which wins and leaves selection mode.)
    BackHandler(enabled = vm.stack.size > 1) { vm.pop() }
    BackHandler(enabled = vm.stack.size == 1 && vm.tab != Tabs.HOME) { vm.selectTab(Tabs.HOME) }

    Box(Modifier.fillMaxSize()) {
    // The screen for the route on top of the stack.
    when (val r = vm.stack.last()) {
        Route.Main -> MainTabs(vm, access)
        Route.Duplicates -> DuplicatesScreen(vm)
        Route.Similar -> SimilarScreen(vm)
        is Route.Compare -> CompareScreen(vm, r.groupId)
        Route.LargeFiles -> LargeFilesScreen(vm)
        Route.Blurred -> BlurredScreen(vm)
        Route.Screenshots -> ScreenshotsScreen(vm)
        Route.ReviewDelete -> ReviewDeleteScreen(vm)
        Route.Receipt -> ReceiptScreen(vm)
        Route.RecycleBin -> RecycleBinScreen(vm)
        is Route.AlbumDetail -> AlbumDetailScreen(vm, r.ref)
        is Route.PhotoDetail -> PhotoScreen(vm, r.uri)
        Route.Organise -> OrganiseScreen(vm)
        is Route.OrganiseAlbum -> OrganiseAlbumScreen(vm, r.album)
        is Route.PickPhotos -> PickPhotosScreen(vm, r.albumId)
        is Route.AddToAlbum -> AddToAlbumScreen(vm, r.uris)
        Route.Folders -> FoldersScreen(vm)
        Route.Settings -> SettingsScreen(vm)
        Route.Privacy -> PrivacyPolicyScreen(vm)
        Route.Insights -> InsightsTab(vm, asScreen = true)
        Route.Organisation -> OrganisationScreen(vm)
        is Route.EditDoc -> EditDocScreen(vm, r.uri)
        Route.SmartCategories -> SmartCategoriesScreen(vm)
        is Route.SmartCategoryDetail -> SmartCategoryDetailScreen(vm, r.key)
        is Route.SmartCategoryAssign -> SmartCategoryAssignScreen(vm, r.uris)
        Route.SmartCategoryManage -> SmartCategoryManageScreen(vm)
        is Route.VideoPlayer -> VideoPlayerScreen(vm, r.uri, r.playlist)
        Route.VideoReview -> VideoReviewScreen(vm)
        is Route.VideoReviewList -> VideoReviewListScreen(vm, r.kind)
        is Route.Gallery -> GalleryScreen(vm, r.section)
        Route.Search -> SearchTab(vm)
        Route.CleanUp -> CleanUpTab(vm, access)
    }
        // Shared by every screen: result messages above the bottom navigation.
        FeedbackSnackbar(
            vm,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(bottom = if (vm.stack.size == 1) 80.dp else 8.dp),
        )
    }
    // The one delete confirmation dialog (any screen).
    DeleteMediaDialog(vm)
}

/** Bottom navigation with Home, Photos, Videos and Albums. */
@Composable
private fun MainTabs(vm: AppViewModel, access: AccessActions) {
    /** Label, selected icon and unselected icon per tab. */
    val tabs = listOf(
        Triple("Home", Icons.Filled.Home, Icons.Outlined.Home),
        Triple("Photos", Icons.Filled.Image, Icons.Outlined.Image),
        Triple("Videos", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
        Triple("Albums", Icons.Filled.Collections, Icons.Outlined.Collections),
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEachIndexed { i, (label, on, off) ->
                    NavigationBarItem(
                        selected = vm.tab == i,
                        onClick = { vm.selectTab(i) },
                        icon = { Icon(if (vm.tab == i) on else off, contentDescription = null) },
                        label = { Text(label, maxLines = 1) },
                        modifier = Modifier.testTag("tab_$i"),
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                    )
                }
            }
        },
    ) { outer ->
        Box(Modifier.padding(bottom = outer.calculateBottomPadding()).consumeWindowInsets(outer)) {
            // The content of the selected tab.
            when (vm.tab) {
                Tabs.HOME -> HomeTab(vm, access)
                Tabs.PHOTOS -> PhotosTab(vm)
                Tabs.VIDEOS -> VideosTab(vm)
                else -> AlbumsTab(vm)
            }
        }
    }
}

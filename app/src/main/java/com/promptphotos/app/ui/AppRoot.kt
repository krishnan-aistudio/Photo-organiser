/*
  FILE OVERVIEW
  The top of the Compose UI: decides which phase is shown (splash, onboarding, permission, app),
  requests permissions, hosts Android's delete/trash consent dialog, handles the Back button, maps
  every Route to its screen, draws the floating bottom bar (Albums, Photos, Videos, Clean up, Docs, filters), and hosts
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Collections
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.promptphotos.app.ui.theme.Glass
import com.promptphotos.app.ui.theme.LocalGlass
import com.promptphotos.app.ui.components.FloatingBarSpace
import com.promptphotos.app.security.SecureWindow
import com.promptphotos.app.ui.screens.IdLock
import com.promptphotos.app.ui.screens.IdLockedScreen
import com.promptphotos.app.ui.screens.smartModel
import com.promptphotos.app.ui.components.RoundButton
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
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
import com.promptphotos.app.ui.screens.AlbumsScreen
import com.promptphotos.app.ui.components.FullscreenPhoto
import com.promptphotos.app.ui.screens.SettingsPageScreen
import com.promptphotos.app.ui.screens.BackupPickerScreen
import com.promptphotos.app.ui.screens.BlurredScreen
import com.promptphotos.app.ui.screens.CleanUpTab
import com.promptphotos.app.ui.screens.CompareScreen
import com.promptphotos.app.ui.screens.DuplicatesScreen
import com.promptphotos.app.ui.screens.FoldersScreen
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
import com.promptphotos.app.ui.screens.DocCategoryScreen
import com.promptphotos.app.ui.screens.DocFileScreen
import com.promptphotos.app.ui.screens.DocsTab
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.outlined.Description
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

    // Back closes the top screen; on the main tabs it returns to Photos first.
    // (Screens in selection mode register their own Back handler, which wins and leaves selection mode.)
    BackHandler(enabled = vm.stack.size > 1) { vm.pop() }
    BackHandler(enabled = vm.stack.size == 1 && vm.tab != Tabs.PHOTOS) { vm.selectTab(Tabs.PHOTOS) }

    // Locked categories: keep the list of their photos current, for the lock.
    val smart = smartModel(vm)
    LaunchedEffect(smart.groups, vm.lockedCategories) { vm.privateUris = IdLock.privateUris(smart, vm.lockedCategories) }

    // Saved state of every screen on the stack; a screen's state is dropped once it leaves the stack.
    val screenStates = rememberSaveableStateHolder()
    val stackKeys = vm.stack.mapIndexed { i, route -> screenKey(i, route) }
    val savedKeys = remember { mutableSetOf<String>() }
    DisposableEffect(stackKeys) {
        (savedKeys - stackKeys.toSet()).forEach { screenStates.removeState(it) }
        savedKeys.retainAll(stackKeys.toSet()); savedKeys.addAll(stackKeys)
        onDispose { }
    }

    Box(Modifier.fillMaxSize()) {
    // The screen for the route on top of the stack. Locked category screens ask for unlock first.
    val r = vm.stack.last()
    val privateRoute = IdLock.isPrivateRoute(vm, r)
    if (privateRoute && !vm.idUnlocked) IdLockedScreen(vm, IdLock.titleFor(vm, smart, r)) { vm.pop() }
    else {
    if (privateRoute) SecureWindow()
    // Each screen on the stack keeps its own saved UI state (grid scroll position, filters, search text),
    // so Back returns to the same spot instead of the top. Keyed by stack position + route.
    val key = screenKey(vm.stack.lastIndex, r)
    screenStates.SaveableStateProvider(key) {
    when (r) {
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
        Route.SmartCategories -> SmartCategoriesScreen(vm)
        is Route.SmartCategoryDetail -> SmartCategoryDetailScreen(vm, r.key)
        is Route.SmartCategoryAssign -> SmartCategoryAssignScreen(vm, r.uris)
        Route.SmartCategoryManage -> SmartCategoryManageScreen(vm)
        is Route.VideoPlayer -> VideoPlayerScreen(vm, r.uri, r.playlist)
        Route.VideoReview -> VideoReviewScreen(vm)
        is Route.VideoReviewList -> VideoReviewListScreen(vm, r.kind)
        is Route.Gallery -> GalleryScreen(vm, r.section)
        Route.Search -> SearchTab(vm)
        Route.Albums -> AlbumsScreen(vm)
        Route.Backup -> BackupPickerScreen(vm)
        is Route.SettingsPage -> SettingsPageScreen(vm, r.page)
        is Route.DocCategory -> DocCategoryScreen(vm, r.key)
        is Route.DocFile -> DocFileScreen(vm, r.path)
    }
    }
    }
        // The floating bar stays on the albums list and inside an album (hidden while selecting).
        val top = vm.stack.last()
        if ((top == Route.Albums || top is Route.AlbumDetail) && vm.selectionScope == null) {
            FloatingNavBar(vm, Modifier.align(Alignment.BottomCenter), inAlbums = true)
        }
        // A photo opened full screen from any screen.
        vm.viewing?.let { u ->
            val privatePhoto = IdLock.isPrivatePhoto(vm, u)
            if (privatePhoto && !vm.idUnlocked) {
                BackHandler { vm.viewing = null }
                Box(Modifier.fillMaxSize().background(if (LocalGlass.current) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.background)) { IdLockedScreen(vm) { vm.viewing = null } }
                return@let
            }
            if (privatePhoto) SecureWindow()
            FullscreenPhoto(android.net.Uri.parse(u), vm.photoByUri(u)?.media?.name ?: "Photo") { vm.viewing = null }
        }
        // Shared by every screen: result messages above the bottom navigation.
        FeedbackSnackbar(
            vm,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(bottom = if (vm.stack.size == 1) FloatingBarSpace + 8.dp else 8.dp),
        )
    }
    // The one delete confirmation dialog (any screen).
    DeleteMediaDialog(vm)
}

/**
 * The main tabs under a floating bottom bar: a pill with Photos, Videos, Clean up (and Docs when shown), a round
 * Albums button on the left and, on Photos and Videos, a round sort-and-filter button on the right.
 * The grid scrolls behind the bar. Settings is the round button at the top right of each tab.
 */
@Composable
private fun MainTabs(vm: AppViewModel, access: AccessActions) {
    // Each tab keeps its own scroll position when you switch tabs and come back.
    val tabStates = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // The content of the selected tab (each tab adds FloatingBarSpace below its last row).
        tabStates.SaveableStateProvider("tab_${vm.tab}") {
        when (vm.tab) {
            Tabs.PHOTOS -> PhotosTab(vm)
            Tabs.VIDEOS -> VideosTab(vm)
            Tabs.DOCS -> if (Tabs.SHOW_DOCS) DocsTab(vm, access) else PhotosTab(vm)
            else -> CleanUpTab(vm, access)
        }
        }
        // Hidden while selecting, when the selection bar's actions take over.
        if (vm.selectionScope == null) FloatingNavBar(vm, Modifier.align(Alignment.BottomCenter))
    }
}

/** Round Albums button, the tab pill, and the round filter button, floating above the content. */
@Composable
private fun FloatingNavBar(vm: AppViewModel, modifier: Modifier = Modifier, inAlbums: Boolean = false) {
    /** Label, selected (filled) icon and unselected (outlined) icon per tab: Android's standard Material icons. */
    val tabs = listOf(
        Triple("Photos", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
        Triple("Videos", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
        Triple("Clean up", Icons.Filled.CleaningServices, Icons.Outlined.CleaningServices),
        Triple("Docs", Icons.Filled.Description, Icons.Outlined.Description),
    )
    val side = 56.dp
    Row(
        modifier.navigationBarsPadding().widthIn(max = 520.dp).fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp).testTag("bottomBar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // In Albums the button is highlighted and returns to the albums list.
        RoundButton(
            Icons.Filled.Collections, "Albums", "albumsButton", size = side,
            tint = if (inAlbums) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        ) {
            if (!inAlbums) vm.push(Route.Albums)
            else while (vm.stack.last() != Route.Albums && vm.stack.size > 1) vm.pop()
        }
        val glass = LocalGlass.current
        Row(
            Modifier.weight(1f).height(side + 8.dp)
                .then(if (glass) Modifier else Modifier.shadow(10.dp, RoundedCornerShape(50), ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f)))
                .clip(RoundedCornerShape(50))
                .background(if (glass) Glass.FloatingFill else MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                .border(if (glass) 1.dp else 0.5.dp, if (glass) Glass.Edge else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(50))
                .selectableGroup()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { i, (label, filled, outlined) ->
                // Docs is hidden for now (Tabs.SHOW_DOCS); indexes stay the same.
                if (i == Tabs.DOCS && !Tabs.SHOW_DOCS) return@forEachIndexed
                val on = !inAlbums && vm.tab == i
                // Glass: the open tab is a solid blue pill with white icon and label, like a switched-on tile.
                val onColor = if (glass) Color.White else MaterialTheme.colorScheme.primary
                Column(
                    Modifier.weight(1f).fillMaxHeight().padding(vertical = if (glass) 5.dp else 0.dp).clip(RoundedCornerShape(50))
                        .then(if (glass && on) Modifier.background(Glass.Blue) else Modifier)
                        .selectable(selected = on, role = Role.Tab, onClick = { if (inAlbums) vm.home(i) else vm.selectTab(i) })
                        .testTag("tab_$i"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        if (on) filled else outlined, contentDescription = null,
                        tint = if (on) onColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        color = if (on) onColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        if (inAlbums || vm.tab == Tabs.CLEANUP || vm.tab == Tabs.DOCS) Spacer(Modifier.size(side))
        else RoundButton(Icons.AutoMirrored.Filled.Sort, "Sort and filter", "filterButton", size = side) { vm.filterSheet = true }
    }
}

/** Saved-state key for the screen at [index] in the back stack (the same route at another depth gets its own state). */
private fun screenKey(index: Int, route: Route): String = "$index:$route"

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.promptphotos.app.ui.theme.Glass
import com.promptphotos.app.ui.theme.LocalGlass
import com.promptphotos.app.ui.components.CleanUpIcon
import com.promptphotos.app.ui.components.FloatingBarSpace
import com.promptphotos.app.security.SecureWindow
import com.promptphotos.app.ui.screens.IdLock
import com.promptphotos.app.ui.screens.IdLockedScreen
import com.promptphotos.app.ui.screens.smartModel
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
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
import com.promptphotos.app.ui.screens.AlbumsTab
import com.promptphotos.app.ui.screens.MoreLikeThisScreen
import com.promptphotos.app.ui.screens.OrganiseTab
import com.promptphotos.app.ui.components.NavIcons
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.promptphotos.app.ui.screens.ScanSetupDialog
import com.promptphotos.app.ui.screens.DocCategoryScreen
import com.promptphotos.app.ui.screens.DocFileScreen
import com.promptphotos.app.ui.screens.DocsTab
import com.promptphotos.app.ads.BannerAd
import com.promptphotos.app.BuildConfig
import com.promptphotos.app.pro.ProFeature
import com.promptphotos.app.pro.ProState
import com.promptphotos.app.ui.screens.SettingsPages
import com.promptphotos.app.ui.components.ProGate
import com.promptphotos.app.ui.components.UpgradeDialog
import androidx.compose.material.icons.outlined.Description
import com.promptphotos.app.ui.components.DeleteMediaDialog
import com.promptphotos.app.ui.components.FeedbackSnackbar

/** The Pro feature a screen belongs to, so it gets the Upgrade overlay after the trial; null for free screens. */
private fun proFeatureOf(vm: AppViewModel, r: Route): ProFeature? = when (r) {
    Route.Similar, is Route.Compare -> ProFeature.SIMILAR_PHOTOS
    Route.Blurred -> ProFeature.BLURRED_PHOTOS
    is Route.MoreLikeThis -> ProFeature.MORE_LIKE_THIS
    Route.Organise -> ProFeature.PROMPT_ORGANISE
    Route.Insights -> ProFeature.STORAGE_INSIGHTS
    Route.SmartCategories, Route.SmartCategoryManage, is Route.SmartCategoryAssign -> ProFeature.SMART_CATEGORIES
    // Category pages too, except categories the user locked: those always stay reachable.
    is Route.SmartCategoryDetail ->
        if (vm.lockedCategories.any { r.key == it || r.key.startsWith("$it.") }) null else ProFeature.SMART_CATEGORIES
    Route.VideoReview, is Route.VideoReviewList -> ProFeature.VIDEO_REVIEW
    is Route.DocCategory, is Route.DocFile -> ProFeature.DOCS
    is Route.SettingsPage -> when (r.page) {
        SettingsPages.TEXT -> ProFeature.READ_TEXT
        SettingsPages.LOCK -> ProFeature.LOCKED_CATEGORIES
        else -> null
    }
    else -> null
}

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

    // Until Pro is bought, one ad banner sits under every screen; the screens above it lose the
    // navigation-bar space it takes. Paid: no banner anywhere.
    val showAds = BuildConfig.ADS_ENABLED && vm.proStatus.state != ProState.PAID
    Column(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxWidth().weight(1f).then(if (showAds) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)) {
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
    // Pro screens get the Upgrade overlay once the free trial is over.
    ProGate(vm, proFeatureOf(vm, r)) {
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
        is Route.PhotoDetail -> PhotoScreen(vm, r.uri, r.list)
        is Route.MoreLikeThis -> MoreLikeThisScreen(vm, r.uri)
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
        Route.Backup -> BackupPickerScreen(vm)
        is Route.SettingsPage -> SettingsPageScreen(vm, r.page)
        is Route.DocCategory -> DocCategoryScreen(vm, r.key)
        is Route.DocFile -> DocFileScreen(vm, r.path)
    }
    }
    }
    }
        // The floating bar stays inside an album, with Albums highlighted (hidden while selecting).
        if (vm.stack.last() is Route.AlbumDetail && vm.selectionScope == null) {
            FloatingNavBar(vm, Modifier.align(Alignment.BottomCenter), inAlbum = true)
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
            // Swipes skip locked private photos; the list is fixed while the viewer is open.
            val list = remember(vm.viewingList, vm.idUnlocked) { IdLock.swipeable(vm, vm.viewingList, u) }
            FullscreenPhoto(
                list, u,
                nameOf = { vm.photoByUri(it)?.media?.name ?: "Photo" },
                onPage = { shown ->
                    vm.viewing = shown
                    // Opened from a photo's page: that page follows, so closing shows the photo swiped to.
                    (vm.stack.last() as? Route.PhotoDetail)?.let { top -> if (top.uri != shown) vm.replaceTop(top.copy(uri = shown)) }
                },
                readWords = vm::wordsOn,
                selectPro = ProFeature.READ_TEXT.isPro, selectAllowed = { vm.proAllows(ProFeature.READ_TEXT) },
            ) { vm.viewing = null }
        }
        // Shared by every screen: result messages above the bottom navigation.
        FeedbackSnackbar(
            vm,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(bottom = if (vm.stack.size == 1 || r is Route.PhotoDetail) FloatingBarSpace + 8.dp else 8.dp),
        )
    }
    if (showAds) BannerAd(
        Modifier.background(if (LocalGlass.current) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.background)
            .navigationBarsPadding().padding(vertical = 4.dp).testTag("adBanner"),
    )
    }
    // The one delete confirmation dialog (any screen).
    DeleteMediaDialog(vm)
    // Shown instead of the first scan the user starts (any screen).
    ScanSetupDialog(vm)
    // The Upgrade dialog (Pro overlay or a Pro switch after the trial).
    UpgradeDialog(vm)
}

/**
 * The main tabs under the floating bottom bar: Photos, Videos, Albums, Organise and Clean up (and Docs when shown).
 * The content scrolls behind the bar. Settings (and, on Photos and Videos, sort and filter) are round buttons
 * at the top right of each tab.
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
            Tabs.ALBUMS -> AlbumsTab(vm)
            Tabs.ORGANISE -> OrganiseTab(vm, access)
            Tabs.DOCS -> if (Tabs.SHOW_DOCS) ProGate(vm, ProFeature.DOCS) { DocsTab(vm, access) } else PhotosTab(vm)
            else -> CleanUpTab(vm, access)
        }
        }
        // Hidden while selecting, when the selection bar's actions take over.
        if (vm.selectionScope == null) FloatingNavBar(vm, Modifier.align(Alignment.BottomCenter))
    }
}

/**
 * The floating bottom bar: one rounded card with Photos, Videos, Albums, Organise and Clean up, each an
 * outlined icon over a short label. The open tab's icon takes the accent colour and its label turns bold.
 * Over an album ([inAlbum]) Albums stays highlighted and every tab returns to the main tabs.
 */
@Composable
private fun FloatingNavBar(vm: AppViewModel, modifier: Modifier = Modifier, inAlbum: Boolean = false) {
    val glass = LocalGlass.current
    val shape = RoundedCornerShape(28.dp)
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier.navigationBarsPadding().widthIn(max = 560.dp).fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .height(72.dp)
            .then(if (glass) Modifier else Modifier.shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f)))
            .clip(shape)
            .background(if (glass) Glass.FloatingFill else MaterialTheme.colorScheme.surface.copy(alpha = 0.97f))
            .border(1.dp, if (glass) Glass.Edge else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), shape)
            .selectableGroup()
            .padding(horizontal = 4.dp)
            .testTag("bottomBar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tabs.ORDER.forEach { i ->
            val (label, icon) = navTab(i)
            val on = if (inAlbum) i == Tabs.ALBUMS else vm.tab == i
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                    .selectable(selected = on, role = Role.Tab, onClick = { if (inAlbum) vm.home(i) else vm.selectTab(i) })
                    .testTag("tab_$i"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (on) accent else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(26.dp))
                Text(
                    label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Label and icon of a bottom bar tab: Material outlines, plus our own Albums, Organise and Clean up icons. */
private fun navTab(i: Int): Pair<String, ImageVector> = when (i) {
    Tabs.PHOTOS -> "Photos" to Icons.Outlined.PhotoLibrary
    Tabs.VIDEOS -> "Videos" to Icons.Outlined.Videocam
    Tabs.ALBUMS -> "Albums" to NavIcons.Albums
    Tabs.ORGANISE -> "Organise" to NavIcons.Organise
    Tabs.DOCS -> "Docs" to Icons.Outlined.Description
    else -> "Clean-up" to CleanUpIcon.Outlined
}

/** Saved-state key for the screen at [index] in the back stack (the same route at another depth gets its own state). */
private fun screenKey(index: Int, route: Route): String = when (route) {
    // Keyed by the item alone: the list it came with can be long and doesn't change the screen's state.
    is Route.PhotoDetail -> "$index:photo:${route.uri}"
    is Route.VideoPlayer -> "$index:video:${route.uri}"
    else -> "$index:$route"
}

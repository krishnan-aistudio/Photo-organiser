/*
  FILE OVERVIEW
  The first screens a new user sees: the animated splash, three onboarding pages with illustrations,
  and the permission screen explaining what is read and why.
*/

package com.promptphotos.app.ui.screens

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.promptphotos.app.ui.AccessActions
import com.promptphotos.app.ui.components.AppLogo
import com.promptphotos.app.ui.components.IconBadge
import com.promptphotos.app.ui.theme.Brand
import com.promptphotos.app.ui.theme.LocalGlass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The app's tagline. */
const val TAGLINE = "Find, Clean, Organise Your Photos Easily"

// ------------------------------------------------------------------ Splash

/** Brand splash that fades in, waits briefly, then calls [onDone]. */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    /** Fade-in animation value. */
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        fade.animateTo(1f, tween(450))
        delay(650)
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Brand.splashGradient), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.alpha(fade.value)) {
            AppLogo(112.dp)
            Spacer(Modifier.height(20.dp))
            Text("FrameSort", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
            Text("Gallery Organizer", color = Color(0xFF8FE6FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            Text(TAGLINE, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
        }
    }
}

// ------------------------------------------------------------------ Onboarding

/** One onboarding page. */
private data class Page(val title: String, val body: String, val art: @Composable () -> Unit)

/** Three swipeable pages with Next / Skip / Get Started. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    /** Page texts and illustrations. */
    val pages = listOf(
        Page(
            "Organise your photos effortlessly",
            "Find duplicates, clear clutter and keep your memories organised — all on your phone.",
        ) { PhotoStackArt() },
        Page(
            "Remove duplicates & similar photos",
            "Spot identical copies and look-alike shots, see how much space they take, and choose what to remove.",
        ) { DuplicatesArt() },
        Page(
            "Organise photos automatically",
            "Smart albums group your photos into People, Food, Nature, Travel, Documents and more. Your files never move.",
        ) { SmartAlbumsArt() },
    )
    /** Which page is shown. */
    val state = rememberPagerState { pages.size }
    /** For animated page changes. */
    val scope = rememberCoroutineScope()
    /** True on the last page. */
    val last = state.currentPage == pages.lastIndex

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(if (LocalGlass.current) Color.Transparent else Color(0xFFE7F1FF), MaterialTheme.colorScheme.background)))
            .systemBarsPadding().padding(bottom = 16.dp),
    ) {
        HorizontalPager(state, modifier = Modifier.weight(1f).testTag("onboardingPager")) { i ->
            val p = pages[i]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(36.dp))
                Box(Modifier.height(280.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { p.art() }
                // The glass theme has a dark backdrop, where the brand blues and black are hard to read.
                val glass = LocalGlass.current
                val scheme = MaterialTheme.colorScheme
                if (i == 0) {
                    Text("FrameSort", color = if (glass) scheme.onBackground else Brand.BlueDeep, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Gallery Organizer", color = if (glass) scheme.primary else Brand.Blue, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                }
                Text(p.title, color = if (glass) scheme.onBackground else Color.Unspecified, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(p.body, fontSize = 16.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center) {
            repeat(pages.size) { i ->
                Box(
                    Modifier.padding(4.dp).height(8.dp).width(if (i == state.currentPage) 22.dp else 8.dp)
                        .clip(CircleShape)
                        .background(if (i == state.currentPage) Brand.Blue else MaterialTheme.colorScheme.outline),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!last) TextButton(onClick = onDone, modifier = Modifier.testTag("skip")) { Text("Skip", fontSize = 16.sp) }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { if (last) onDone() else scope.launch { state.animateScrollToPage(state.currentPage + 1) } },
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.height(52.dp).testTag("next"),
            ) {
                Text(if (last) "Get Started" else "Next", fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
            }
        }
    }
}

/** A stylised photo: gradient sky with a sun and hills. No real photos are used in onboarding. */
/** A rounded, tilted gradient square standing in for a photo in the illustrations. */
@Composable
private fun FakePhoto(colors: List<Color>, size: Dp, angle: Float, modifier: Modifier = Modifier) {
    Box(
        modifier.rotate(angle).shadow(10.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp))
            .background(Color.White).padding(6.dp),
    ) {
        Box(Modifier.size(size, size * 0.78f).clip(RoundedCornerShape(12.dp)).background(Brush.verticalGradient(colors))) {
            Box(Modifier.align(Alignment.TopEnd).padding(14.dp).size(size * 0.14f).clip(CircleShape).background(Color(0xFFFFE07A)))
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(size * 0.22f)
                    .background(Color(0x66000000)),
            )
        }
    }
}

/** Gradient colours for the illustrations. */
private val sunset = listOf(Color(0xFFFF9A5A), Color(0xFFFF5E7E), Color(0xFF7A4DFF))
private val meadow = listOf(Color(0xFF8ED6FF), Color(0xFF8FE3A8))
private val ocean = listOf(Color(0xFF6FC3FF), Color(0xFF1677F2))

/** Illustration: a stack of photos. */
@Composable
private fun PhotoStackArt() {
    Box(contentAlignment = Alignment.Center) {
        FakePhoto(ocean, 170.dp, -12f, Modifier.offset((-40).dp, (-20).dp))
        FakePhoto(meadow, 170.dp, 9f, Modifier.offset(40.dp, (-10).dp))
        FakePhoto(sunset, 190.dp, -2f, Modifier.offset(0.dp, 20.dp))
    }
}

/** Illustration: two identical photos with a "copy" badge. */
@Composable
private fun DuplicatesArt() {
    Box(contentAlignment = Alignment.Center) {
        FakePhoto(meadow, 150.dp, -8f, Modifier.offset((-50).dp, (-10).dp))
        FakePhoto(meadow, 150.dp, 6f, Modifier.offset(45.dp, 0.dp))
        Row(
            Modifier.offset(y = 95.dp).shadow(6.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp))
                .background(Brand.Red).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Delete, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("2 Duplicates", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

/** Illustration: album tiles. */
@Composable
private fun SmartAlbumsArt() {
    /** One labelled album tile. */
    @Composable
    fun tile(colors: List<Color>, label: String, angle: Float, modifier: Modifier) {
        Box(modifier.rotate(angle)) {
            FakePhoto(colors, 120.dp, 0f)
            Text(
                label, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomStart).offset(10.dp, (-10).dp)
                    .clip(RoundedCornerShape(10.dp)).background(Color.White).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
    Box(contentAlignment = Alignment.Center) {
        tile(sunset, "Family", -6f, Modifier.offset((-62).dp, (-62).dp))
        tile(meadow, "Travel", 5f, Modifier.offset(62.dp, (-56).dp))
        tile(listOf(Color(0xFFFFC36B), Color(0xFFE36A2E)), "Food", 4f, Modifier.offset((-58).dp, 62.dp))
        tile(listOf(Color(0xFFFFB5D8), Color(0xFF8FE3A8)), "Nature", -5f, Modifier.offset(60.dp, 66.dp))
    }
}

// ------------------------------------------------------------------ Permission

/** Explains why photo access is needed and asks for it; can be skipped. */
@Composable
fun PermissionScreen(access: AccessActions, onSkip: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        AppLogo(72.dp)
        Text("Allow access to your photos", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            "FrameSort needs to read your photos and videos to find duplicates, measure storage and build albums.",
            fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Reason(Icons.Filled.Visibility, "Read only", "The app reads your photos. It only deletes when you choose files and confirm in Android's own dialog.")
        Reason(Icons.Filled.CloudOff, "Stays on your phone", "Photos are analysed on the device. They are never uploaded.")
        Reason(Icons.Filled.PhotoLibrary, "What is used", "File name, size, date, dimensions, folder, video length, and small thumbnails for fingerprints and labels.")
        if (Build.VERSION.SDK_INT >= 34) {
            Reason(Icons.Filled.Lock, "Your choice", "You can allow all photos, or only selected ones. With selected photos, results cover just those.")
        }
        Spacer(Modifier.height(6.dp))
        if (access.permanentlyDenied) {
            Text(
                "Access was turned off. Open Settings → Permissions → Photos and videos to allow it.",
                color = MaterialTheme.colorScheme.error, fontSize = 14.sp,
            )
            Button(onClick = access.openSettings, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(26.dp)) {
                Text("Open Settings", fontSize = 16.sp)
            }
        } else {
            Button(onClick = access.request, modifier = Modifier.fillMaxWidth().height(52.dp).testTag("allow"), shape = RoundedCornerShape(26.dp)) {
                Text("Allow access", fontSize = 16.sp)
            }
        }
        TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Not now") }
    }
}

/** One reason row with icon, title and text. */
@Composable
private fun Reason(icon: ImageVector, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top) {
        IconBadge(icon, Brand.Blue, 40.dp)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(body, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

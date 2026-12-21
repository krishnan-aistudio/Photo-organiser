package com.promptphotos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Features that are special to this app. Only the ones in [PRO_FEATURES] show the "PRO" badge.
 * The badge is a label only: nothing is locked or paid for.
 */
enum class ProFeature {
    SMART_CATEGORIES, PROMPT_ORGANISE, VISUAL_SORT, LOCKED_CATEGORIES, READ_TEXT, DOCS,
    SIMILAR_PHOTOS, BLURRED_PHOTOS, VIDEO_REVIEW, STORAGE_INSIGHTS;

    /** True when this feature shows the badge. */
    val isPro: Boolean get() = this in PRO_FEATURES
}

/** The features that carry the badge. Add or remove one here to change it everywhere. */
val PRO_FEATURES: Set<ProFeature> = setOf(
    ProFeature.SMART_CATEGORIES,
    ProFeature.PROMPT_ORGANISE,
    ProFeature.VISUAL_SORT,
    ProFeature.LOCKED_CATEGORIES,
    ProFeature.READ_TEXT,
    ProFeature.DOCS,
    ProFeature.SIMILAR_PHOTOS,
    ProFeature.BLURRED_PHOTOS,
    ProFeature.VIDEO_REVIEW,
    ProFeature.STORAGE_INSIGHTS,
)

/** Small rounded "PRO" pill in the accent colour, shown next to a feature's title. */
@Composable
fun ProBadge(modifier: Modifier = Modifier) {
    Text(
        "PRO",
        fontSize = 10.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .semantics { contentDescription = "Pro feature" }
            .testTag("proBadge"),
    )
}

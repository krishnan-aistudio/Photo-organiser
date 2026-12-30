package com.promptphotos.app.pro

/**
 * Features that are special to this app. Only the ones in [PRO_FEATURES] show the "PRO" badge
 * and, once the free trial is over and Pro is not bought, the Upgrade overlay.
 */
enum class ProFeature(val title: String) {
    SMART_CATEGORIES("Smart Categories"), PROMPT_ORGANISE("Organise with a prompt"), VISUAL_SORT("Smart scan"),
    LOCKED_CATEGORIES("Locked categories"), READ_TEXT("Read text in photos"), DOCS("Docs"),
    SIMILAR_PHOTOS("Similar photos"), BLURRED_PHOTOS("Blurred photos"), VIDEO_REVIEW("Video Review Centre"),
    STORAGE_INSIGHTS("Storage insights"), MORE_LIKE_THIS("More like this");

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
    ProFeature.MORE_LIKE_THIS,
)

/*
  FILE OVERVIEW
  Smart Categories: the five Room tables added in database version 3 (categories, classifications,
  tags, origin analysis, processing status) and their DAO with all queries.
*/

package com.promptphotos.app.smartcat.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert

/*
 * Smart Categories tables, added in database version 3. Nothing here references or changes
 * the older tables. "mediaId" is the item's MediaStore content URI — the same key every other
 * table in this database uses — so rows can be matched without another lookup.
 */

/**
 * A category: the 16 built-in ones, their subcategories (parentCategoryId set), "Unclassified",
 * and categories the user creates. Categories are rows, so new ones need no schema change.
 */
@Entity(
    tableName = "image_category",
    indices = [Index(value = ["categoryKey"], unique = true), Index("parentCategoryId")],
)
/** Table image_category. */
data class ImageCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Stable key, e.g. "festivals.onam"; "custom_<n>" for the user's own. */
    val categoryKey: String,
    /** Display name. */
    val name: String,
    /** Description. */
    val description: String,
    /** Material icon name. */
    val icon: String,
    /** Parent category id for subcategories. */
    val parentCategoryId: Long? = null,
    /** true for built-in categories. */
    val isSystemCategory: Boolean,
    /** false = hidden by the user. */
    val isEnabled: Boolean = true,
    /** For the user's categories: comma-separated words matched against labels and text. */
    val keywords: String = "",
    /** Display order. */
    val sortOrder: Int = 0,
    /** Created (ms). */
    val createdAt: Long,
)

/** One image in one category, with how sure, how it was decided and by which version. One row per pair. */
@Entity(
    tableName = "image_classification",
    indices = [Index(value = ["mediaId", "categoryId"], unique = true), Index("categoryId")],
    foreignKeys = [ForeignKey(entity = ImageCategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.CASCADE)],
)
/** Table image_classification. */
data class ImageClassificationEntity(
    /** Image content URI. */
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    /** Category id. */
    val categoryId: Long,
    /** Confidence 0-1 (1 for manual). */
    val confidenceScore: Float,
    /** See smartcat.Source: on_device_rules, provenance_metadata, custom_keywords, manual, manual_removed. */
    val classificationSource: String,
    /** Classifier version (or "user"). */
    val modelVersion: String,
    /** Created (ms). */
    val createdAt: Long,
)

/** Extra facts about an image: content type, language, and the words or labels that matched. */
@Entity(
    tableName = "image_tag",
    indices = [Index(value = ["mediaId", "kind", "tag"], unique = true), Index("tag")],
)
/** Table image_tag. */
data class ImageTagEntity(
    /** Image content URI. */
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    /** content_type, language or evidence. */
    val kind: String,
    /** The value. */
    val tag: String,
    /** Confidence 0-1. */
    val confidenceScore: Float,
)

/** Where an image came from, according to its metadata (never its looks). */
@Entity(
    tableName = "image_origin_analysis",
    indices = [Index(value = ["mediaId"], unique = true), Index("provenanceStatus")],
)
/** Table image_origin_analysis. */
data class ImageOriginAnalysisEntity(
    /** Image content URI (one row per image). */
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    /** ai_generated, ai_edited, edited, camera, unknown */
    val originType: String,
    /** confirmed_ai, likely_ai, possibly_edited, unknown */
    val provenanceStatus: String,
    /** Confidence 0-1. */
    val confidenceScore: Float,
    /** OriginAnalyser.VERSION. */
    val analysisVersion: Int,
    /** Reasons, one per line, shown on the photo screen. */
    val evidence: String,
    /** AI tool or editor, if identified. */
    val generator: String? = null,
    /** When analysed (ms). */
    val analysedAt: Long,
)

/**
 * Smart-category processing status per image, so work resumes after an interruption and an
 * image is only processed again when its file, its scan results or the rules change.
 */
@Entity(tableName = "image_processing_state", indices = [Index("status")])
data class ImageProcessingStateEntity(
    @PrimaryKey val mediaId: String,
    /** size|dateModified of the file when processed. */
    val contentStamp: String,
    /** Changes when the scan's labels or text for the image change. */
    val inputStamp: String,
    /** Classifier version plus the user's category keywords. */
    val rulesStamp: String,
    /** OriginAnalyser.VERSION when processed. */
    val originVersion: Int,
    /** DONE or FAILED */
    val status: String,
    /** Failed attempts. */
    val attempts: Int,
    /** Last change (ms). */
    val updatedAt: Long,
)

/** Result row of [SmartCategoryDao.counts]. */
data class SmartCount(val categoryId: Long, val n: Int)

/** All Smart Categories queries. */
@Dao
interface SmartCategoryDao {
    // ---- categories
    @Query("SELECT * FROM image_category ORDER BY sortOrder, id")
    fun categories(): List<ImageCategoryEntity>

    /** Inserts a category; ignored if the key exists (returns -1). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertCategory(c: ImageCategoryEntity): Long

    /** Updates a category row. */
    @Update
    fun updateCategory(c: ImageCategoryEntity)

    /** Turns a category on or off. */
    @Query("UPDATE image_category SET isEnabled = :enabled WHERE id = :id")
    fun setEnabled(id: Long, enabled: Boolean)

    /** Only the user's own categories can be deleted. Run with [deleteClassificationsOf] in one transaction. */
    @Query("DELETE FROM image_category WHERE id = :id AND isSystemCategory = 0")
    fun deleteCustomCategory(id: Long)

    // ---- classifications
    @Query("SELECT * FROM image_classification")
    fun classifications(): List<ImageClassificationEntity>

    /** Inserts classifications; one row per image+category, so a new row replaces the old one. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putClassifications(rows: List<ImageClassificationEntity>)

    /** Call with at most ~500 ids (SQLite parameter limit). User choices are kept. */
    @Query("DELETE FROM image_classification WHERE mediaId IN (:mediaIds) AND classificationSource IN ('on_device_rules', 'provenance_metadata', 'custom_keywords')")
    fun deleteAutoFor(mediaIds: List<String>)

    /** Deletes all classifications of some images. */
    @Query("DELETE FROM image_classification WHERE mediaId IN (:mediaIds)")
    fun deleteClassificationsFor(mediaIds: List<String>)

    /** Deletes all classifications of one category. */
    @Query("DELETE FROM image_classification WHERE categoryId = :categoryId")
    fun deleteClassificationsOf(categoryId: Long)

    /** Deletes every automatic classification (keeps manual ones). */
    @Query("DELETE FROM image_classification WHERE classificationSource IN ('on_device_rules', 'provenance_metadata', 'custom_keywords')")
    fun clearAutoClassifications()

    /** One page of a category, best first (manual choices first). For paging and tests. */
    @Query(
        """SELECT mediaId FROM image_classification
           WHERE categoryId = :categoryId AND (classificationSource = 'manual' OR confidenceScore >= :minConfidence)
           AND classificationSource != 'manual_removed'
           ORDER BY (classificationSource = 'manual') DESC, confidenceScore DESC, mediaId LIMIT :limit OFFSET :offset"""
    )
    fun page(categoryId: Long, minConfidence: Float, limit: Int, offset: Int): List<String>

    @Query(
        """SELECT categoryId, COUNT(*) AS n FROM image_classification
           WHERE classificationSource = 'manual' OR (classificationSource != 'manual_removed' AND confidenceScore >= :minConfidence)
           GROUP BY categoryId"""
    )
    /** Images per category (manual, or automatic at/above a confidence). */
    fun counts(minConfidence: Float): List<SmartCount>

    // ---- tags
    @Query("SELECT * FROM image_tag WHERE mediaId = :mediaId")
    fun tagsFor(mediaId: String): List<ImageTagEntity>

    /** Content type and language for every image (small), used by the screens. */
    @Query("SELECT * FROM image_tag WHERE kind IN ('content_type', 'language')")
    fun summaryTags(): List<ImageTagEntity>

    /** Inserts tags (replacing duplicates). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putTags(rows: List<ImageTagEntity>)

    /** Deletes tags of some images. */
    @Query("DELETE FROM image_tag WHERE mediaId IN (:mediaIds)")
    fun deleteTagsFor(mediaIds: List<String>)

    /** Deletes all tags. */
    @Query("DELETE FROM image_tag")
    fun clearTags()

    // ---- origin
    @Query("SELECT * FROM image_origin_analysis")
    fun origins(): List<ImageOriginAnalysisEntity>

    /** Origin of one image. */
    @Query("SELECT * FROM image_origin_analysis WHERE mediaId = :mediaId")
    fun originFor(mediaId: String): ImageOriginAnalysisEntity?

    /** Inserts origins (one per image). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putOrigins(rows: List<ImageOriginAnalysisEntity>)

    /** Deletes origins of some images. */
    @Query("DELETE FROM image_origin_analysis WHERE mediaId IN (:mediaIds)")
    fun deleteOriginsFor(mediaIds: List<String>)

    /** Deletes all origins. */
    @Query("DELETE FROM image_origin_analysis")
    fun clearOrigins()

    // ---- processing status
    @Query("SELECT * FROM image_processing_state")
    fun states(): List<ImageProcessingStateEntity>

    /** Inserts or updates statuses. */
    @Upsert
    fun putStates(rows: List<ImageProcessingStateEntity>)

    /** Deletes statuses of some images. */
    @Query("DELETE FROM image_processing_state WHERE mediaId IN (:mediaIds)")
    fun deleteStatesFor(mediaIds: List<String>)

    /** Deletes all statuses. */
    @Query("DELETE FROM image_processing_state")
    fun clearStates()

    /** Makes the next run re-sort every image (the origin check is kept unless [origin] is true). */
    @Query("UPDATE image_processing_state SET rulesStamp = '', originVersion = CASE WHEN :origin THEN 0 ELSE originVersion END")
    fun resetStates(origin: Boolean)
}

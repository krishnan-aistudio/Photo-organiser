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
data class ImageCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Stable key, e.g. "festivals.onam"; "custom_<n>" for the user's own. */
    val categoryKey: String,
    val name: String,
    val description: String,
    /** Material icon name. */
    val icon: String,
    val parentCategoryId: Long? = null,
    val isSystemCategory: Boolean,
    val isEnabled: Boolean = true,
    /** For the user's categories: comma-separated words matched against labels and text. */
    val keywords: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long,
)

/** One image in one category, with how sure, how it was decided and by which version. One row per pair. */
@Entity(
    tableName = "image_classification",
    indices = [Index(value = ["mediaId", "categoryId"], unique = true), Index("categoryId")],
    foreignKeys = [ForeignKey(entity = ImageCategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.CASCADE)],
)
data class ImageClassificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    val categoryId: Long,
    val confidenceScore: Float,
    /** See smartcat.Source: on_device_rules, provenance_metadata, custom_keywords, manual, manual_removed. */
    val classificationSource: String,
    val modelVersion: String,
    val createdAt: Long,
)

/** Extra facts about an image: content type, language, and the words or labels that matched. */
@Entity(
    tableName = "image_tag",
    indices = [Index(value = ["mediaId", "kind", "tag"], unique = true), Index("tag")],
)
data class ImageTagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    val kind: String,
    val tag: String,
    val confidenceScore: Float,
)

/** Where an image came from, according to its metadata (never its looks). */
@Entity(
    tableName = "image_origin_analysis",
    indices = [Index(value = ["mediaId"], unique = true), Index("provenanceStatus")],
)
data class ImageOriginAnalysisEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    /** ai_generated, ai_edited, edited, camera, unknown */
    val originType: String,
    /** confirmed_ai, likely_ai, possibly_edited, unknown */
    val provenanceStatus: String,
    val confidenceScore: Float,
    val analysisVersion: Int,
    /** Reasons, one per line, shown on the photo screen. */
    val evidence: String,
    val generator: String? = null,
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
    val originVersion: Int,
    /** DONE or FAILED */
    val status: String,
    val attempts: Int,
    val updatedAt: Long,
)

data class SmartCount(val categoryId: Long, val n: Int)

@Dao
interface SmartCategoryDao {
    // ---- categories
    @Query("SELECT * FROM image_category ORDER BY sortOrder, id")
    fun categories(): List<ImageCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertCategory(c: ImageCategoryEntity): Long

    @Update
    fun updateCategory(c: ImageCategoryEntity)

    @Query("UPDATE image_category SET isEnabled = :enabled WHERE id = :id")
    fun setEnabled(id: Long, enabled: Boolean)

    /** Only the user's own categories can be deleted. Run with [deleteClassificationsOf] in one transaction. */
    @Query("DELETE FROM image_category WHERE id = :id AND isSystemCategory = 0")
    fun deleteCustomCategory(id: Long)

    // ---- classifications
    @Query("SELECT * FROM image_classification")
    fun classifications(): List<ImageClassificationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putClassifications(rows: List<ImageClassificationEntity>)

    /** Call with at most ~500 ids (SQLite parameter limit). User choices are kept. */
    @Query("DELETE FROM image_classification WHERE mediaId IN (:mediaIds) AND classificationSource IN ('on_device_rules', 'provenance_metadata', 'custom_keywords')")
    fun deleteAutoFor(mediaIds: List<String>)

    @Query("DELETE FROM image_classification WHERE mediaId IN (:mediaIds)")
    fun deleteClassificationsFor(mediaIds: List<String>)

    @Query("DELETE FROM image_classification WHERE categoryId = :categoryId")
    fun deleteClassificationsOf(categoryId: Long)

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
    fun counts(minConfidence: Float): List<SmartCount>

    // ---- tags
    @Query("SELECT * FROM image_tag WHERE mediaId = :mediaId")
    fun tagsFor(mediaId: String): List<ImageTagEntity>

    /** Content type and language for every image (small), used by the screens. */
    @Query("SELECT * FROM image_tag WHERE kind IN ('content_type', 'language')")
    fun summaryTags(): List<ImageTagEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putTags(rows: List<ImageTagEntity>)

    @Query("DELETE FROM image_tag WHERE mediaId IN (:mediaIds)")
    fun deleteTagsFor(mediaIds: List<String>)

    @Query("DELETE FROM image_tag")
    fun clearTags()

    // ---- origin
    @Query("SELECT * FROM image_origin_analysis")
    fun origins(): List<ImageOriginAnalysisEntity>

    @Query("SELECT * FROM image_origin_analysis WHERE mediaId = :mediaId")
    fun originFor(mediaId: String): ImageOriginAnalysisEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putOrigins(rows: List<ImageOriginAnalysisEntity>)

    @Query("DELETE FROM image_origin_analysis WHERE mediaId IN (:mediaIds)")
    fun deleteOriginsFor(mediaIds: List<String>)

    @Query("DELETE FROM image_origin_analysis")
    fun clearOrigins()

    // ---- processing status
    @Query("SELECT * FROM image_processing_state")
    fun states(): List<ImageProcessingStateEntity>

    @Upsert
    fun putStates(rows: List<ImageProcessingStateEntity>)

    @Query("DELETE FROM image_processing_state WHERE mediaId IN (:mediaIds)")
    fun deleteStatesFor(mediaIds: List<String>)

    @Query("DELETE FROM image_processing_state")
    fun clearStates()

    /** Makes the next run re-sort every image (the origin check is kept unless [origin] is true). */
    @Query("UPDATE image_processing_state SET rulesStamp = '', originVersion = CASE WHEN :origin THEN 0 ELSE originVersion END")
    fun resetStates(origin: Boolean)
}

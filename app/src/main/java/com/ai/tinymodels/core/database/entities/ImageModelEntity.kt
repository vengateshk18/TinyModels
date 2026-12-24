package com.ai.tinymodels.core.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** The manifest/path stay in the immutable catalog, not in user-editable metadata. */
@Entity(tableName = "image_models")
data class ImageModelEntity(
    @PrimaryKey val id: String,
    val addedAtMillis: Long,
    @ColumnInfo(defaultValue = "0") val isImported: Boolean = false,
)

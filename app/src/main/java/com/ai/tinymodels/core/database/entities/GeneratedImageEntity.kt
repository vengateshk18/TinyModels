package com.ai.tinymodels.core.database.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Only IDs and timestamps are queryable. Prompts and generation settings are sealed together. */
@Entity(tableName = "generated_images")
data class GeneratedImageEntity(
    @PrimaryKey val id: String,
    val metadata: String,
    val createdAt: Long,
)

@Entity(tableName = "image_benchmarks")
data class ImageBenchmarkEntity(
    @PrimaryKey val modelId: String,
    val loadMs: Long,
    val stepMs: Long,
    val totalMs: Long,
    val peakRamMb: Long,
    val createdAt: Long,
)

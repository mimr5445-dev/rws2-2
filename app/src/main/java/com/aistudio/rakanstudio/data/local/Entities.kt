package com.aistudio.rakanstudio.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "motion_projects")
data class MotionProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val environment: String,
    val studioId: String,
    val scenarioJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "chapter_notes")
data class ChapterNoteEntity(
    @PrimaryKey val id: String,
    val chapterSlug: String,
    val body: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "ledger_entries")
data class LedgerEntryEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,
    val body: String,
    val sortOrder: Int,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "check_states")
data class CheckStateEntity(
    @PrimaryKey val checkKey: String,
    val done: Boolean,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "custom_locations")
data class CustomLocationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val skyHex: String,
    val groundHex: String,
    val blocksJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "imported_audio")
data class ImportedAudioEntity(
    @PrimaryKey val id: String,
    val name: String,
    val filePath: String,
    val mimeType: String,
    val durationMs: Long,
    val createdAt: Long = System.currentTimeMillis(),
)

package com.aistudio.rakanstudio.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MotionProjectDao {
    @Query("SELECT * FROM motion_projects ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MotionProjectEntity>>

    @Query("SELECT * FROM motion_projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MotionProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(project: MotionProjectEntity)

    @Query("DELETE FROM motion_projects WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ChapterNoteDao {
    @Query("SELECT * FROM chapter_notes WHERE chapterSlug = :slug ORDER BY createdAt DESC")
    fun observeForChapter(slug: String): Flow<List<ChapterNoteEntity>>

    @Query("SELECT * FROM chapter_notes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ChapterNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: ChapterNoteEntity)

    @Query("DELETE FROM chapter_notes WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface LedgerEntryDao {
    @Query("SELECT * FROM ledger_entries ORDER BY sortOrder DESC, createdAt DESC")
    fun observeAll(): Flow<List<LedgerEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: LedgerEntryEntity)

    @Query("DELETE FROM ledger_entries WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CheckStateDao {
    @Query("SELECT * FROM check_states")
    fun observeAll(): Flow<List<CheckStateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: CheckStateEntity)
}

@Dao
interface CustomLocationDao {
    @Query("SELECT * FROM custom_locations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<CustomLocationEntity>>

    @Query("SELECT * FROM custom_locations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CustomLocationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(location: CustomLocationEntity)

    @Query("DELETE FROM custom_locations WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ImportedAudioDao {
    @Query("SELECT * FROM imported_audio ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ImportedAudioEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(audio: ImportedAudioEntity)

    @Query("DELETE FROM imported_audio WHERE id = :id")
    suspend fun deleteById(id: String)
}

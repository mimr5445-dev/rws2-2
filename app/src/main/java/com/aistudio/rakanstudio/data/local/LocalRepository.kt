package com.aistudio.rakanstudio.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class LocalRepository(private val db: RakanDatabase) {
    private val projectDao = db.motionProjectDao()
    private val noteDao = db.chapterNoteDao()
    private val ledgerDao = db.ledgerEntryDao()
    private val checkDao = db.checkStateDao()
    private val locationDao = db.customLocationDao()
    private val audioDao = db.importedAudioDao()

    val projects: Flow<List<MotionProjectEntity>> = projectDao.observeAll()
    val allNotes: Flow<List<ChapterNoteEntity>> = noteDao.observeAll()
    val ledgerEntries: Flow<List<LedgerEntryEntity>> = ledgerDao.observeAll()
    val customLocations: Flow<List<CustomLocationEntity>> = locationDao.observeAll()
    val importedAudio: Flow<List<ImportedAudioEntity>> = audioDao.observeAll()
    val checkStates: Flow<Map<String, Boolean>> = checkDao.observeAll().map { rows ->
        rows.associate { it.checkKey to it.done }
    }

    fun notesForChapter(slug: String): Flow<List<ChapterNoteEntity>> = noteDao.observeForChapter(slug)

    suspend fun getProjectById(id: String): MotionProjectEntity? = projectDao.getById(id)

    suspend fun saveProject(
        id: String?,
        title: String,
        environment: String,
        studioId: String,
        scenarioJson: String,
    ): String {
        val now = System.currentTimeMillis()
        val finalId = id ?: "proj_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val existing = projectDao.getById(finalId)
        projectDao.upsert(
            MotionProjectEntity(
                id = finalId,
                title = title.trim().ifBlank { "مشروع بلا عنوان" },
                environment = environment,
                studioId = studioId,
                scenarioJson = scenarioJson,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            ),
        )
        return finalId
    }

    suspend fun deleteProject(id: String) = projectDao.deleteById(id)

    suspend fun saveCustomLocation(
        id: String?,
        name: String,
        category: String,
        skyHex: String,
        groundHex: String,
        blocksJson: String,
    ): String {
        val now = System.currentTimeMillis()
        val finalId = id ?: "loc_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val existing = locationDao.getById(finalId)
        locationDao.upsert(
            CustomLocationEntity(
                id = finalId,
                name = name.trim().ifBlank { "موقع تصوير مخصص" },
                category = category,
                skyHex = skyHex,
                groundHex = groundHex,
                blocksJson = blocksJson,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            ),
        )
        return finalId
    }

    suspend fun deleteCustomLocation(id: String) = locationDao.deleteById(id)

    suspend fun saveImportedAudio(
        name: String,
        filePath: String,
        mimeType: String,
        durationMs: Long,
    ): ImportedAudioEntity {
        val entity = ImportedAudioEntity(
            id = "aud_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            name = name.trim().ifBlank { "مؤثر صوتي" },
            filePath = filePath,
            mimeType = mimeType,
            durationMs = durationMs.coerceAtLeast(500L),
        )
        audioDao.upsert(entity)
        return entity
    }

    suspend fun deleteImportedAudio(id: String) = audioDao.deleteById(id)

    suspend fun addNote(chapterSlug: String, body: String) {
        val trimmed = body.trim()
        if (trimmed.length < 2) return
        noteDao.insert(
            ChapterNoteEntity(
                id = "note_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                chapterSlug = chapterSlug,
                body = trimmed.take(4000),
            ),
        )
    }

    suspend fun deleteNote(id: String) = noteDao.deleteById(id)

    suspend fun addLedgerEntry(kind: String, title: String, body: String, sortOrder: Int) {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.length < 2 || cleanBody.length < 2) return
        ledgerDao.insert(
            LedgerEntryEntity(
                id = "led_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                kind = kind,
                title = cleanTitle.take(140),
                body = cleanBody.take(4000),
                sortOrder = sortOrder,
            ),
        )
    }

    suspend fun deleteLedgerEntry(id: String) = ledgerDao.deleteById(id)

    suspend fun setCheck(key: String, done: Boolean) {
        checkDao.upsert(CheckStateEntity(checkKey = key, done = done))
    }
}

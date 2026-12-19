package com.aistudio.rakanstudio.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudio.rakanstudio.data.ConstitutionRepository
import com.aistudio.rakanstudio.data.local.ChapterNoteEntity
import com.aistudio.rakanstudio.data.local.LedgerEntryEntity
import com.aistudio.rakanstudio.data.local.LocalRepository
import com.aistudio.rakanstudio.data.model.ConstitutionChapter
import com.aistudio.rakanstudio.data.model.ConstitutionRoomData
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class ConstitutionTab(val label: String) {
    CHAPTERS("الفصول"),
    CHECKS("علامات الفهم"),
    LEDGER("السجل"),
    MAP("البيوت"),
    SEARCH("بحث"),
    BRIEF("التكليف"),
}

class ConstitutionViewModel(
    val constitutionRepo: ConstitutionRepository,
    private val localRepo: LocalRepository,
) : ViewModel() {

    val room: ConstitutionRoomData = constitutionRepo.room

    private val _selectedTab = MutableStateFlow(ConstitutionTab.CHAPTERS)
    val selectedTab: StateFlow<ConstitutionTab> = _selectedTab.asStateFlow()

    private val _selectedChapterSlug = MutableStateFlow<String?>(null)
    val selectedChapterSlug: StateFlow<String?> = _selectedChapterSlug.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val searchHits: StateFlow<List<ConstitutionChapter>> = _searchQuery
        .map { constitutionRepo.search(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allNotes: StateFlow<List<ChapterNoteEntity>> = localRepo.allNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ledgerEntries: StateFlow<List<LedgerEntryEntity>> = localRepo.ledgerEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val checkStates: StateFlow<Map<String, Boolean>> = localRepo.checkStates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun selectTab(tab: ConstitutionTab) {
        _selectedTab.value = tab
    }

    fun openChapter(slug: String?) {
        _selectedChapterSlug.value = slug
        if (slug != null) _selectedTab.value = ConstitutionTab.CHAPTERS
    }

    fun updateSearch(query: String) {
        _searchQuery.value = query
    }

    fun addNote(chapterSlug: String, body: String) {
        viewModelScope.launch { localRepo.addNote(chapterSlug, body) }
    }

    fun deleteNote(id: String) {
        viewModelScope.launch { localRepo.deleteNote(id) }
    }

    fun toggleCheck(key: String, current: Boolean) {
        viewModelScope.launch { localRepo.setCheck(key, !current) }
    }

    fun addLedgerEntry(kind: String, title: String, body: String) {
        viewModelScope.launch {
            val nextOrder = (ledgerEntries.value.maxOfOrNull { it.sortOrder } ?: 100) + 1
            localRepo.addLedgerEntry(kind, title, body, nextOrder)
        }
    }

    fun deleteLedgerEntry(id: String) {
        viewModelScope.launch { localRepo.deleteLedgerEntry(id) }
    }
}

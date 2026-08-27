package com.clipvault.manager

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clipvault.manager.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ClipViewModel(context: Context) : ViewModel() {
    private val db = ClipDatabase.getInstance(context)
    private val repository = ClipRepository(db.clipDao())
    private val prefs = PreferencesManager(context)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _selectedCategory = MutableStateFlow(ClipCategory.ALL)
    val selectedCategory: StateFlow<ClipCategory> = _selectedCategory

    private val _editingItem = MutableStateFlow<ClipItem?>(null)
    val editingItem: StateFlow<ClipItem?> = _editingItem

    val autoDeleteOption: StateFlow<AutoDeleteOption> = prefs.autoDeleteFlow.stateIn(viewModelScope, SharingStarted.Eagerly, AutoDeleteOption.NEVER)
    val monitorEnabled: StateFlow<Boolean> = prefs.monitorEnabledFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _allClips = repository.getAllClips().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val clips: StateFlow<List<ClipItem>> = combine(_allClips, _searchQuery, _selectedCategory) { all, query, category ->
        var list = all
        if (query.isNotBlank()) {
            list = list.filter { it.content.contains(query, ignoreCase = true) }
        }
        list = when (category) {
            ClipCategory.ALL -> list
            ClipCategory.PINNED -> list.filter { it.isPinned }
            else -> list.filter { it.category == category.name }
        }
        list
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val totalCount: StateFlow<Int> = repository.getCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun setSearch(query: String) { _searchQuery.value = query }
    fun setCategory(cat: ClipCategory) { _selectedCategory.value = cat }

    fun insertClip(text: String) {
        viewModelScope.launch { repository.insert(text) }
    }

    fun deleteClip(item: ClipItem) {
        viewModelScope.launch { repository.delete(item) }
    }

    fun deleteById(id: Long) {
        viewModelScope.launch { repository.deleteById(id) }
    }

    fun togglePin(item: ClipItem) {
        viewModelScope.launch { repository.setPinned(item.id, !item.isPinned) }
    }

    fun updateContent(item: ClipItem, newContent: String) {
        viewModelScope.launch {
            val updated = item.copy(content = newContent.trim(), category = ClipCategory.detect(newContent).name, charCount = newContent.length, wordCount = newContent.trim().split("\\s+".toRegex()).size)
            repository.update(updated)
        }
    }

    fun setEditing(item: ClipItem?) { _editingItem.value = item }

    fun clearAllUnpinned() {
        viewModelScope.launch { repository.deleteAllUnpinned() }
    }

    fun clearAll() {
        viewModelScope.launch { repository.deleteAll() }
    }

    fun setAutoDelete(option: AutoDeleteOption) {
        viewModelScope.launch { prefs.setAutoDelete(option) }
    }

    fun setMonitorEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setMonitorEnabled(enabled) }
    }

    fun performCleanupIfNeeded() {
        viewModelScope.launch {
            val option = autoDeleteOption.value
            val millis = option.millis ?: return@launch
            val cutoff = System.currentTimeMillis() - millis
            repository.deleteOlderThan(cutoff)
        }
    }
}

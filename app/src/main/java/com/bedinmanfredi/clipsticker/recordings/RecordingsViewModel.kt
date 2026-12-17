package com.bedinmanfredi.clipsticker.recordings

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bedinmanfredi.clipsticker.R
import com.bedinmanfredi.clipsticker.data.RecordingRepository
import com.bedinmanfredi.clipsticker.home.RecordingItem
import com.bedinmanfredi.clipsticker.ui.UiText
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RecordingsUiState(val recordings: List<RecordingItem> = emptyList(), val message: UiText? = null)

class RecordingsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = RecordingRepository(application)

    private val _uiState = MutableStateFlow(RecordingsUiState())
    val uiState: StateFlow<RecordingsUiState> = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                repository.list().map { file ->
                    RecordingItem(file, file.lastModified(), file.length(), repository.durationMs(file))
                }
            }
            _uiState.update { it.copy(recordings = items) }
        }
    }

    fun hasGalleryCopy(files: Collection<File>): Boolean = files.any { repository.hasGalleryCopy(it) }

    fun delete(files: Collection<File>, alsoFromGallery: Boolean) {
        viewModelScope.launch {
            val galleryDeleted = withContext(Dispatchers.IO) {
                files.map { repository.delete(it, alsoFromGallery) }.all { it }
            }
            _uiState.update {
                it.copy(message = if (galleryDeleted) null else UiText(R.string.recording_gallery_failed))
            }
            refresh()
        }
    }

    fun thumbnail(file: File): Bitmap? = repository.thumbnail(file)
}

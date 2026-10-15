package org.foyue.lotus.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.corpus.Article
import org.foyue.lotus.data.ReaderSettings
import org.foyue.lotus.data.ReadingMode
import org.foyue.lotus.data.ReadingPosition

sealed interface ReaderState {
    data object Loading : ReaderState
    data object Missing : ReaderState

    /**
     * [startParagraph]/[startOffset] are where to open; [highlight] marks a paragraph
     * the user jumped to (from search or a citation) so it can be shown briefly.
     */
    data class Ready(
        val article: Article,
        val startParagraph: Int,
        val startOffset: Int,
        val highlight: Int?,
    ) : ReaderState
}

class ReaderViewModel(
    private val c: AppContainer,
    private val articleId: String,
    private val jumpTo: Int?,
) : ViewModel() {
    private val _state = MutableStateFlow<ReaderState>(ReaderState.Loading)
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    val settings: StateFlow<ReaderSettings> =
        c.settings.reader.stateIn(viewModelScope, SharingStarted.Eagerly, ReaderSettings())

    init {
        viewModelScope.launch {
            val article = c.corpus.article(articleId)
            if (article == null) {
                _state.value = ReaderState.Missing
                return@launch
            }
            val last = article.paragraphs.lastIndex.coerceAtLeast(0)
            _state.value = if (jumpTo != null) {
                ReaderState.Ready(article, jumpTo.coerceIn(0, last), 0, jumpTo)
            } else {
                val saved = c.database.reading().get(articleId)
                when {
                    saved == null -> ReaderState.Ready(article, 0, 0, null)
                    // Same text as when the position was saved: restore exactly.
                    saved.contentHash == article.contentHash ->
                        ReaderState.Ready(article, saved.paragraph.coerceIn(0, last), saved.offset, null)
                    // The text changed underneath: the paragraph start is the honest fallback.
                    else -> ReaderState.Ready(article, saved.paragraph.coerceIn(0, last), 0, null)
                }
            }
        }
    }

    /** Saved in the app scope so the last position survives leaving the screen. */
    fun savePosition(paragraph: Int, offset: Int) {
        val ready = _state.value as? ReaderState.Ready ?: return
        val position = ReadingPosition(
            articleId = articleId,
            paragraph = paragraph,
            offset = offset,
            contentHash = ready.article.contentHash,
            updatedAt = System.currentTimeMillis(),
        )
        c.appScope.launch { c.database.reading().save(position) }
    }

    fun setMode(mode: ReadingMode) {
        viewModelScope.launch { c.settings.setReadingMode(mode) }
    }

    fun setFontSize(size: Int) {
        viewModelScope.launch { c.settings.setFontSize(size) }
    }

    fun setLineSpacing(spacing: Float) {
        viewModelScope.launch { c.settings.setLineSpacing(spacing) }
    }
}

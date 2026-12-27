package app.podiumpodcasts.podium.ui.vm.discover

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.podiumpodcasts.podium.api.apple.ApplePodcastClient
import app.podiumpodcasts.podium.api.db.AppDatabase
import app.podiumpodcasts.podium.api.model.PodcastPreviewModel
import app.podiumpodcasts.podium.api.youtube.YouTubePodcastClient
import app.podiumpodcasts.podium.ui.dialog.bottomsheet.PodcastPreviewBottomSheetState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class PodcastSearchSource {
    APPLE,
    YOUTUBE
}

interface DiscoverSearchState {
    class Idle() : DiscoverSearchState
    class Loading() : DiscoverSearchState
    class Empty() : DiscoverSearchState
    data class Done(
        val result: List<PodcastPreviewModel>
    ) : DiscoverSearchState

    data class Error(val error: String) : DiscoverSearchState
}

class DiscoverSearchViewModel(
    val countryCode: String,
    val db: AppDatabase
) : ViewModel() {

    private val applePodcastClient = ApplePodcastClient()
    private val youtubePodcastClient = YouTubePodcastClient()
    private var searchJob: Job? = null
    private var lastQuery: String = ""

    val state = mutableStateOf<DiscoverSearchState>(DiscoverSearchState.Idle())
    val source = mutableStateOf(PodcastSearchSource.APPLE)
    val gridState = LazyGridState(0, 0)
    val podcastPreviewBottomSheetState = PodcastPreviewBottomSheetState()

    fun selectSource(newSource: PodcastSearchSource) {
        if (source.value == newSource) return
        source.value = newSource
        searchJob?.cancel()
        state.value = DiscoverSearchState.Idle()
        if (lastQuery.isNotBlank()) search(lastQuery)
    }

    override fun onCleared() {
        searchJob?.cancel()
        youtubePodcastClient.close()
        applePodcastClient.httpClient.close()
        super.onCleared()
    }

    fun search(query: String) {
        lastQuery = query.trim()
        if (lastQuery.isBlank()) {
            searchJob?.cancel()
            state.value = DiscoverSearchState.Idle()
            return
        }

        val requestedSource = source.value
        val requestedQuery = lastQuery
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            state.value = DiscoverSearchState.Loading()
            try {
                val result = when (requestedSource) {
                    PodcastSearchSource.APPLE -> applePodcastClient.search.search(
                        query = requestedQuery,
                        countryCode = countryCode
                    )
                    PodcastSearchSource.YOUTUBE -> youtubePodcastClient.search(
                        query = requestedQuery,
                        countryCode = countryCode
                    )
                }

                // A cancelled or superseded request must never overwrite newer results.
                if (requestedSource != source.value || requestedQuery != lastQuery) return@launch
                state.value = if (result.isEmpty()) {
                    DiscoverSearchState.Empty()
                } else {
                    DiscoverSearchState.Done(result)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (requestedSource == source.value && requestedQuery == lastQuery) {
                    e.printStackTrace()
                    state.value = DiscoverSearchState.Error(e.localizedMessage ?: e.toString())
                }
            }
        }
    }

}

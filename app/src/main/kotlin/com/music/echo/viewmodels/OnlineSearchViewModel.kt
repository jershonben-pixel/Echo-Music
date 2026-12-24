package echo.music.iad1tya.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.pages.SearchRanking
import com.music.innertube.pages.SearchSummaryPage
import com.music.innertube.pages.SearchSummary
import com.music.innertube.models.YTItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.constants.HideExplicitKey
import echo.music.iad1tya.constants.HideVideoSongsKey
import echo.music.iad1tya.constants.HideYoutubeShortsKey
import echo.music.iad1tya.models.ItemsPage
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.get
import echo.music.iad1tya.utils.reportException
import java.net.URLDecoder
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

const val CAPUCHINERAS_SEARCH_TOKEN = "capuchineras_combined_search"
const val CAPUCHINERAS_SEARCH_LABEL = "Éxitos Capuchineras"

private val CAPUCHINERAS_SEARCH_QUERIES =
  listOf("Jershon Zablov", "DJ Capuchino", "Moka Nenja")

@HiltViewModel
class OnlineSearchViewModel
@Inject
constructor(
  @ApplicationContext val context: Context,
  savedStateHandle: SavedStateHandle,
  val extensionManager: com.music.echo.extensions.ExtensionManager,
) : ViewModel() {
  val query =
    try {
      URLDecoder.decode(savedStateHandle.get<String>("query")!!, "UTF-8")
    } catch (e: IllegalArgumentException) {
      savedStateHandle.get<String>("query")!!
    }
  val filter = MutableStateFlow<YouTube.SearchFilter?>(null)
  var summaryPage by mutableStateOf<SearchSummaryPage?>(null)
  /** The page shown is only what was suggested while typing, the results are still coming. */
  var summaryLoading by mutableStateOf(false)
  /** Whether [summaryPage] holds the results: after a failure, coming back to All asks again. */
  private var summaryComplete = false
  val viewStateMap = mutableStateMapOf<String, ItemsPage?>()
  private val isCapuchinerasSearch = query == CAPUCHINERAS_SEARCH_TOKEN
  private val searchQueries =
    if (isCapuchinerasSearch) CAPUCHINERAS_SEARCH_QUERIES else listOf(query)

  init {
    viewModelScope.launch {
      filter.collect { filter ->
        if (filter == null) {
          if (!summaryComplete) {
            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
            val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
            val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)

            // No separate Addons section: a YouTube song plays from the addon when it has it,
            // so a second list of the same songs only made it look like the addon had to be
            // picked by hand.
            val searchResults =
              searchQueries.map { searchQuery ->
                async { YouTube.searchSummary(searchQuery) }
              }.awaitAll()
            val successfulPages =
              searchResults.mapNotNull { result ->
                result.onFailure { reportException(it) }.getOrNull()
              }
            if (successfulPages.isNotEmpty()) {
              val combinedPage =
                if (isCapuchinerasSearch) combineSearchSummaryPages(successfulPages)
                else successfulPages.single()
              summaryPage =
                combinedPage.filterExplicit(hideExplicit)
                  .filterVideoSongs(hideVideoSongs)
                  .filterYoutubeShorts(hideYoutubeShorts)
            }
          }
        } else {
          if (viewStateMap[filter.value] == null) {
            val selectedFilter = filter
            val searchResults =
              searchQueries.map { searchQuery ->
                async { YouTube.search(searchQuery, selectedFilter) }
              }.awaitAll()
            val successfulResults =
              searchResults.mapNotNull { result ->
                result.onFailure { reportException(it) }.getOrNull()
              }
            if (successfulResults.isNotEmpty()) {
              val hideExplicit = context.dataStore.get(HideExplicitKey, false)
              val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
              val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
              viewStateMap[selectedFilter.value] =
                ItemsPage(
                  successfulResults
                    .flatMap { it.items }
                    .distinctBy { it.id }
                    .filterExplicit(hideExplicit)
                    .let { items ->
                      if (selectedFilter.value == YouTube.SearchFilter.FILTER_VIDEO.value) items
                      else items.filterVideoSongs(hideVideoSongs)
                    }
                    .filterYoutubeShorts(hideYoutubeShorts),
                  if (isCapuchinerasSearch) null else successfulResults.single().continuation,
                )
            }
          }
        }
      }
    }
  }

  private fun combineSearchSummaryPages(pages: List<SearchSummaryPage>): SearchSummaryPage {
    val seenItemIds = mutableSetOf<String>()
    val summariesByTitle = linkedMapOf<String, MutableList<YTItem>>()

    pages.forEach { page ->
      page.summaries.forEach { summary ->
        val uniqueItems = summary.items.filter { seenItemIds.add(it.id) }
        if (uniqueItems.isNotEmpty()) {
          summariesByTitle.getOrPut(summary.title) { mutableListOf() }.addAll(uniqueItems)
        }
      }
    }

    return SearchSummaryPage(
      summaries =
        summariesByTitle.map { (title, items) -> SearchSummary(title = title, items = items) },
      ranked = pages.flatMap { it.ranked }.distinctBy { it.id },
    )
  }

  fun loadMore() {
    val filter = filter.value?.value
    viewModelScope.launch {
      if (filter == null) return@launch
      val viewState = viewStateMap[filter] ?: return@launch
      val continuation = viewState.continuation
      if (continuation != null) {
        val searchResult = YouTube.searchContinuation(continuation).getOrNull() ?: return@launch
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
        val newItems =
          searchResult.items
            .filterExplicit(hideExplicit)
            .let { items ->
              if (filter == YouTube.SearchFilter.FILTER_VIDEO.value) items
              else items.filterVideoSongs(hideVideoSongs)
            }
            .filterYoutubeShorts(hideYoutubeShorts)
        viewStateMap[filter] =
          ItemsPage((viewState.items + newItems).distinctBy { it.id }, searchResult.continuation)
      }
    }
  }
}

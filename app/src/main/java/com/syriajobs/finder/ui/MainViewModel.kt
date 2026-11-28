package com.syriajobs.finder.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.syriajobs.finder.SyriaJobsApp
import com.syriajobs.finder.data.AppSettings
import com.syriajobs.finder.data.FeedSource
import com.syriajobs.finder.data.JobDetail
import com.syriajobs.finder.data.SyncResult
import com.syriajobs.finder.domain.Filters
import com.syriajobs.finder.domain.Job
import com.syriajobs.finder.domain.SearchEngine
import com.syriajobs.finder.domain.SortMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SearchState(val query: String = "", val filters: Filters = Filters(), val sort: SortMode = SortMode.RELEVANCE)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val sj = app as SyriaJobsApp
    val repo = sj.repo
    val taxonomy = sj.taxonomy
    private val engine = SearchEngine(taxonomy)

    val jobs: StateFlow<List<Job>> = repo.jobs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val loaded = MutableStateFlow(false)
    val sources: StateFlow<List<FeedSource>> = repo.sources.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings: StateFlow<AppSettings?> = repo.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val syncing = MutableStateFlow(false)
    val syncError = MutableStateFlow<String?>(null)

    val search = MutableStateFlow(SearchState())

    @OptIn(FlowPreview::class)
    val results: StateFlow<List<Job>?> = combine(jobs, search.debounce(150)) { all, s ->
        engine.search(all, s.query, s.filters, s.sort)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Organizations present in the feed, most frequent first (for the filter screen). */
    val topOrgs: StateFlow<List<Pair<String, Int>>> = jobs.map { all ->
        all.mapNotNull { it.f.org }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(40).map { it.key to it.value }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            repo.allJobs() // warm the DB so the first frame knows whether we have data
            loaded.value = true
            val st = repo.settings.current()
            if (System.currentTimeMillis() - st.lastSync > 15 * 60_000) refresh()
        }
    }

    /** Called whenever the app comes to the foreground. */
    fun refreshIfStale() = viewModelScope.launch {
        if (System.currentTimeMillis() - repo.settings.current().lastSync > 10 * 60_000) refresh()
    }

    fun refresh(force: Boolean = false) {
        if (syncing.value) return
        viewModelScope.launch {
            syncing.value = true
            when (val r = repo.sync(force)) {
                is SyncResult.Failed -> syncError.value = r.message
                else -> syncError.value = null
            }
            syncing.value = false
        }
    }

    fun setQuery(q: String) { search.value = search.value.copy(query = q) }
    fun setFilters(f: Filters) { search.value = search.value.copy(filters = f) }
    fun setSort(s: SortMode) { search.value = search.value.copy(sort = s) }
    fun searchWith(query: String = "", filters: Filters = Filters(), sort: SortMode = SortMode.RELEVANCE) {
        search.value = SearchState(query, filters, sort)
    }

    suspend fun detail(id: String): JobDetail? = repo.detail(id)
    fun job(id: String): Job? = jobs.value.firstOrNull { it.id == id }

    fun setLang(v: String) = viewModelScope.launch { repo.settings.setLang(v) }
    fun setTheme(v: String) = viewModelScope.launch { repo.settings.setTheme(v) }
    fun setNotify(v: Boolean) = viewModelScope.launch { repo.settings.setNotify(v) }
    fun toggleTopic(t: String) = viewModelScope.launch {
        val cur = settings.value?.topics ?: emptySet()
        repo.settings.setTopics(if (t in cur) cur - t else cur + t)
    }
}

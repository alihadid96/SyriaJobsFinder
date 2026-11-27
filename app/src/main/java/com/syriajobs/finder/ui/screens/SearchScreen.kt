package com.syriajobs.finder.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.syriajobs.finder.domain.SortMode
import com.syriajobs.finder.ui.LocalStr
import com.syriajobs.finder.ui.MainViewModel
import com.syriajobs.finder.ui.components.EmptyState
import com.syriajobs.finder.ui.components.JobCard
import com.syriajobs.finder.ui.components.SearchField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(vm: MainViewModel, autoFocus: Boolean, openFilters: () -> Unit, openJob: (String) -> Unit) {
    val s = LocalStr.current
    val state by vm.search.collectAsState()
    val results by vm.results.collectAsState()
    val syncing by vm.syncing.collectAsState()
    val focus = remember { FocusRequester() }
    val fm = LocalFocusManager.current
    var sortOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(autoFocus) { if (autoFocus && state.query.isEmpty() && state.filters.count == 0) runCatching { focus.requestFocus() } }
    LaunchedEffect(results) { if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) listState.scrollToItem(0) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp)) {
            SearchField(
                state.query, vm::setQuery,
                s.t("Search: MEAL, محاسب, IT Damascus…", "ابحث: محاسب، MEAL، تقنية دمشق…"),
                focusRequester = focus, onSubmit = { fm.clearFocus() }
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BadgedBox(badge = { if (state.filters.count > 0) Badge { Text("${state.filters.count}") } }) {
                    OutlinedButton(onClick = openFilters, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp)) {
                        Icon(Icons.Filled.Menu, null); Text("  " + s.t("Filters", "الفلاتر"))
                    }
                }
                Box {
                    OutlinedButton(onClick = { sortOpen = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp)) {
                        Icon(Icons.Filled.List, null); Text("  " + s.sort(state.sort), maxLines = 1)
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        SortMode.entries.forEach { m ->
                            DropdownMenuItem(text = { Text(s.sort(m)) }, onClick = { vm.setSort(m); sortOpen = false })
                        }
                    }
                }
            }
            ActiveFilters(vm)
            results?.let {
                Text(
                    s.t("${it.size} results", "${it.size} نتيجة"),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                )
            }
        }
        PullToRefreshBox(isRefreshing = syncing, onRefresh = { vm.refresh(force = true) }, modifier = Modifier.fillMaxSize()) {
            val list = results
            when {
                list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                list.isEmpty() -> LazyColumn(Modifier.fillMaxSize()) { item {
                    EmptyState(
                        s.t("No matching jobs", "لا توجد وظائف مطابقة"),
                        s.t("Try other words or remove some filters.", "جرّب كلمات أخرى أو احذف بعض الفلاتر."),
                        if (state.filters.count > 0) s.t("Reset filters", "إعادة ضبط الفلاتر") else null
                    ) { vm.setFilters(com.syriajobs.finder.domain.Filters()) }
                } }
                else -> LazyColumn(
                    state = listState, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list, key = { it.id }) { j -> JobCard(j, vm.taxonomy) { openJob(j.id) } }
                }
            }
        }
    }
}

/** Removable chips for each active filter group. */
@Composable
private fun ActiveFilters(vm: MainViewModel) {
    val s = LocalStr.current
    val st by vm.search.collectAsState()
    val f = st.filters
    val chips = buildList<Pair<String, () -> Unit>> {
        f.cats.forEach { c -> add(vm.taxonomy.catName(c, s.ar) to { vm.setFilters(f.copy(cats = f.cats - c)) }) }
        f.locations.forEach { l -> add((if (l in setOf("all_syria", "remote", "neighboring", "international")) s.location(l) else vm.taxonomy.placeName(l, s.ar)) to { vm.setFilters(f.copy(locations = f.locations - l)) }) }
        f.orgTypes.forEach { o -> add(s.orgType(o) to { vm.setFilters(f.copy(orgTypes = f.orgTypes - o)) }) }
        f.orgs.forEach { o -> add(o to { vm.setFilters(f.copy(orgs = f.orgs - o)) }) }
        f.empTypes.forEach { e -> add(s.empType(e) to { vm.setFilters(f.copy(empTypes = f.empTypes - e)) }) }
        f.exp.forEach { e -> add(s.exp(e) to { vm.setFilters(f.copy(exp = f.exp - e)) }) }
        f.langs.forEach { l -> add(s.lang(l) to { vm.setFilters(f.copy(langs = f.langs - l)) }) }
        f.sources.forEach { x -> add(x to { vm.setFilters(f.copy(sources = f.sources - x)) }) }
        f.sourceKinds.forEach { x -> add(s.sourceKind(x) to { vm.setFilters(f.copy(sourceKinds = f.sourceKinds - x)) }) }
        f.posted?.let { add(s.posted(it) to { vm.setFilters(f.copy(posted = null)) }) }
        f.deadline?.let { add(s.deadline(it) to { vm.setFilters(f.copy(deadline = null)) }) }
        if (f.remoteOnly) add(s.t("Remote", "عن بُعد") to { vm.setFilters(f.copy(remoteOnly = false)) })
        if (f.noExperience) add(s.t("No experience", "بدون خبرة") to { vm.setFilters(f.copy(noExperience = false)) })
        if (f.verifiedOnly) add(s.t("Verified sources", "مصادر موثّقة") to { vm.setFilters(f.copy(verifiedOnly = false)) })
    }
    if (chips.isEmpty()) return
    LazyRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(chips) { (label, remove) ->
            InputChip(selected = true, onClick = remove, label = { Text("$label  ✕") })
        }
    }
}

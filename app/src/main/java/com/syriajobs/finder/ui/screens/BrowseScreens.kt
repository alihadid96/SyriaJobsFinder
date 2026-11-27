package com.syriajobs.finder.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syriajobs.finder.domain.DeadlineFilter
import com.syriajobs.finder.domain.Filters
import com.syriajobs.finder.domain.Job
import com.syriajobs.finder.domain.SearchEngine
import com.syriajobs.finder.domain.SortMode
import com.syriajobs.finder.domain.Taxonomy
import com.syriajobs.finder.ui.LocalStr
import com.syriajobs.finder.ui.MainViewModel
import com.syriajobs.finder.ui.components.Pill

@Composable
fun CategoriesScreen(vm: MainViewModel, openSearch: () -> Unit) {
    val s = LocalStr.current
    val jobs by vm.jobs.collectAsState()
    val counts = remember(jobs) { jobs.filter(Job::isOpen).flatMap { it.f.cats }.groupingBy { it }.eachCount() }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(140.dp), modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(s.t("Specializations", "التخصصات"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        items(vm.taxonomy.categories, key = { it.id }) { c ->
            val n = counts[c.id] ?: 0
            Card(
                Modifier.fillMaxWidth().clickable { vm.searchWith(filters = Filters(cats = setOf(c.id), deadline = DeadlineFilter.OPEN), sort = SortMode.NEWEST); openSearch() },
                shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(Taxonomy.emoji[c.id] ?: "•", fontSize = 26.sp)
                    Text(if (s.ar) c.ar else c.en, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Text(s.t("$n open", "$n متاحة"), style = MaterialTheme.typography.labelMedium,
                        color = if (n > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@Composable
fun SourcesScreen(vm: MainViewModel, openSearch: () -> Unit) {
    val s = LocalStr.current
    val sources by vm.sources.collectAsState()
    val jobs by vm.jobs.collectAsState()
    val kindCounts = remember(jobs) { jobs.filter(Job::isOpen).groupingBy { SearchEngine.kindOf(it.f.sourceKind) }.eachCount() }
    val groups = listOf("telegram", "facebook", "linkedin", "websites", "un_ngo")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(s.t("Sources", "المصادر"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        item {
            Text(s.t("Browse by platform", "تصفح حسب المنصة"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
        }
        items(groups) { g ->
            val n = kindCounts[g] ?: 0
            val disabled = sources.filter { SearchEngine.kindOf(it.type) == g }.let { it.isNotEmpty() && it.none { s2 -> s2.enabled } }
            SourceRow(
                emoji = when (g) { "telegram" -> "✈️"; "facebook" -> "📘"; "linkedin" -> "💼"; "un_ngo" -> "🇺🇳"; else -> "🌐" },
                title = s.sourceKind(g),
                subtitle = if (disabled) (if (g == "websites") s.t("Coming soon — waiting for each site's permission", "قريباً — بانتظار إذن كل موقع")
                    else s.t("Not connected — no authorized public API yet", "غير مفعّل — لا توجد واجهة رسمية مسموحة بعد"))
                else s.t("$n open jobs", "$n وظيفة متاحة"),
                enabled = n > 0
            ) { vm.searchWith(filters = Filters(sourceKinds = setOf(g), deadline = DeadlineFilter.OPEN), sort = SortMode.NEWEST); openSearch() }
        }
        item { Text(s.t("All sources", "كل المصادر"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp)) }
        items(sources, key = { it.id }) { src ->
            SourceRow(
                emoji = if (!src.enabled) "⏸️" else if (src.ok) "🟢" else "🟠",
                title = src.name,
                subtitle = buildString {
                    append(s.reliability(src.reliability))
                    if (src.enabled) append(" · " + s.t("${src.count} listings", "${src.count} إعلان"))
                    else append(" · " + s.t("disabled", "متوقف"))
                    if (src.enabled && !src.ok) append(" · " + s.t("temporarily unreachable", "متعذر الوصول مؤقتاً"))
                },
                enabled = src.enabled && src.count > 0
            ) { vm.searchWith(filters = Filters(sources = setOf(src.id)), sort = SortMode.NEWEST); openSearch() }
        }
        if (sources.isEmpty()) item {
            Text(s.t("Source list will appear after the first update.", "ستظهر قائمة المصادر بعد أول تحديث."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SourceRow(emoji: String, title: String, subtitle: String, enabled: Boolean, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().let { if (enabled) it.clickable(onClick = onClick) else it },
        shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 22.sp, modifier = Modifier.padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (enabled) Pill("›")
        }
    }
}

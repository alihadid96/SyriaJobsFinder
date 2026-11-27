package com.syriajobs.finder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syriajobs.finder.domain.DeadlineFilter
import com.syriajobs.finder.domain.Filters
import com.syriajobs.finder.domain.JobStatus
import com.syriajobs.finder.domain.Posted
import com.syriajobs.finder.domain.SortMode
import com.syriajobs.finder.domain.Taxonomy
import com.syriajobs.finder.ui.LocalStr
import com.syriajobs.finder.ui.MainViewModel
import com.syriajobs.finder.ui.components.EmptyState
import com.syriajobs.finder.ui.components.JobCard
import com.syriajobs.finder.ui.components.SearchField
import com.syriajobs.finder.ui.components.SectionHeader
import com.syriajobs.finder.ui.theme.Green
import com.syriajobs.finder.ui.theme.Navy
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel, openSearch: () -> Unit, openJob: (String) -> Unit) {
    val s = LocalStr.current
    val jobs by vm.jobs.collectAsState()
    val loaded by vm.loaded.collectAsState()
    val syncing by vm.syncing.collectAsState()
    val error by vm.syncError.collectAsState()
    val today = LocalDate.now()

    val open = remember(jobs) { jobs.filter { it.isOpen } }
    val todayJobs = remember(open) { open.filter { System.currentTimeMillis() - it.publishedAt <= 24L * 3600_000 } }
    val closing = remember(open) {
        open.filter { it.status() in setOf(JobStatus.CLOSING_SOON, JobStatus.CLOSING_TODAY) }.sortedBy { it.deadline }
    }
    val catCounts = remember(open) { open.flatMap { it.f.cats }.groupingBy { it }.eachCount() }
    val unCount = remember(open) { open.count { it.f.orgType == "un" } }
    val ngoCount = remember(open) { open.count { it.f.orgType == "ingo" || it.f.orgType == "local_ngo" } }
    val remoteCount = remember(open) { open.count { it.f.workMode == "remote" || it.f.scope == "remote" } }

    fun go(f: Filters, sort: SortMode = SortMode.NEWEST) { vm.searchWith(filters = f, sort = sort); openSearch() }

    PullToRefreshBox(isRefreshing = syncing, onRefresh = { vm.refresh(force = true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
            item {
                Box(
                    Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(listOf(Green, Navy)))
                        .padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 20.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("💼", fontSize = 26.sp)
                            Text(
                                s.t("  SyriaJobs Finder", "  باحث وظائف سوريا"), color = Color.White,
                                fontSize = 22.sp, fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            s.t("Latest vacancies for Syrians, from UN, NGOs, Telegram and job sites",
                                "أحدث الشواغر للسوريين من الأمم المتحدة والمنظمات وتلغرام ومواقع التوظيف"),
                            color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
                        )
                        Box(Modifier.clickable { vm.searchWith(); openSearch() }) {
                            SearchField("", {}, s.t("Job title, organization, city…", "مسمى وظيفي، منظمة، مدينة…"), readOnly = true)
                            Box(Modifier.matchParentSize().clickable { vm.searchWith(); openSearch() })
                        }
                        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Stat("${open.size}", s.t("open jobs", "وظيفة متاحة"), Modifier.weight(1f)) { go(Filters(deadline = DeadlineFilter.OPEN)) }
                            Stat("${todayJobs.size}", s.t("today", "اليوم"), Modifier.weight(1f)) { go(Filters(posted = Posted.H24)) }
                            Stat("${closing.size}", s.t("closing soon", "تغلق قريباً"), Modifier.weight(1f)) { go(Filters(deadline = DeadlineFilter.D3), SortMode.DEADLINE) }
                        }
                    }
                }
            }
            if (error != null && jobs.isNotEmpty()) item {
                Text(
                    s.t("Offline — showing saved jobs", "دون اتصال — تُعرض الوظائف المحفوظة"),
                    color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(8.dp)
                )
            }
            if (jobs.isEmpty()) {
                item {
                    if (!loaded || syncing) Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else EmptyState(
                        s.t("No jobs loaded yet", "لا توجد وظائف بعد"),
                        if (error != null) s.t("Check your internet connection and try again.", "تحقق من الاتصال بالإنترنت وحاول مجدداً.") else null,
                        s.t("Try again", "إعادة المحاولة")
                    ) { vm.refresh(force = true) }
                }
                return@LazyColumn
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionHeader(s.t("Popular specializations", "التخصصات الأكثر طلباً"))
                }
                val top = catCounts.entries.filter { it.key != "other" }.sortedByDescending { it.value }.take(10)
                LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(top, key = { it.key }) { (id, n) ->
                        AssistChip(onClick = { go(Filters(cats = setOf(id), deadline = DeadlineFilter.OPEN)) },
                            label = { Text("${Taxonomy.emoji[id] ?: ""} ${vm.taxonomy.catName(id, s.ar)} · $n") })
                    }
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickTile("🇺🇳", s.t("UN jobs", "وظائف الأمم المتحدة"), unCount, Modifier.weight(1f)) { go(Filters(orgTypes = setOf("un"), deadline = DeadlineFilter.OPEN)) }
                    QuickTile("🤝", s.t("NGO jobs", "وظائف المنظمات"), ngoCount, Modifier.weight(1f)) { go(Filters(orgTypes = setOf("ngo"), deadline = DeadlineFilter.OPEN)) }
                    QuickTile("🌍", s.t("Remote", "عن بُعد"), remoteCount, Modifier.weight(1f)) { go(Filters(remoteOnly = true, deadline = DeadlineFilter.OPEN)) }
                }
            }
            item { Column(Modifier.padding(horizontal = 16.dp)) {
                SectionHeader(s.t("Latest jobs", "أحدث الوظائف"), s.t("See all", "عرض الكل")) { go(Filters(deadline = DeadlineFilter.OPEN)) }
            } }
            items(open.take(6), key = { "l" + it.id }) { j ->
                Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { JobCard(j, vm.taxonomy) { openJob(j.id) } }
            }
            if (closing.isNotEmpty()) {
                item { Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionHeader(s.t("Closing soon", "تغلق قريباً"), s.t("See all", "عرض الكل")) { go(Filters(deadline = DeadlineFilter.D3), SortMode.DEADLINE) }
                } }
                items(closing.take(3), key = { "c" + it.id }) { j ->
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { JobCard(j, vm.taxonomy) { openJob(j.id) } }
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.13f)).clickable(onClick = onClick).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun QuickTile(emoji: String, label: String, count: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(emoji, fontSize = 20.sp)
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Text("$count", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
    }
}

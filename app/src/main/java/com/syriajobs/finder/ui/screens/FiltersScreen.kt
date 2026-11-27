package com.syriajobs.finder.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.syriajobs.finder.domain.DeadlineFilter
import com.syriajobs.finder.domain.Filters
import com.syriajobs.finder.domain.Posted
import com.syriajobs.finder.domain.Taxonomy
import com.syriajobs.finder.ui.LocalStr
import com.syriajobs.finder.ui.MainViewModel
import com.syriajobs.finder.ui.components.ChoiceChips
import java.time.Instant
import java.time.ZoneOffset

private fun <T> Set<T>.toggle(v: T) = if (v in this) this - v else this + v

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FiltersScreen(vm: MainViewModel, back: () -> Unit) {
    val s = LocalStr.current
    val tx = vm.taxonomy
    var f by remember { mutableStateOf(vm.search.value.filters) }
    val orgs by vm.topOrgs.collectAsState()
    val sources by vm.sources.collectAsState()
    var showRange by remember { mutableStateOf(false) }
    var showAllOrgs by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = { Text(s.t("Filters", "الفلاتر")) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
                actions = { TextButton(onClick = { f = Filters() }) { Text(s.t("Reset", "إعادة ضبط")) } }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { f = Filters(); vm.setFilters(Filters()); back() }, modifier = Modifier.weight(1f)) {
                        Text(s.t("Reset Filters", "إعادة ضبط الفلاتر"))
                    }
                    Button(onClick = { vm.setFilters(f); back() }, modifier = Modifier.weight(1f)) {
                        Text(s.t("Apply Filters", "تطبيق الفلاتر"))
                    }
                }
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Section(s.t("Specialization", "التخصص"))
            ChoiceChips(tx.categories.map { it.id }, f.cats, { "${Taxonomy.emoji[it] ?: ""} ${tx.catName(it, s.ar)}" }) { f = f.copy(cats = f.cats.toggle(it)) }

            Section(s.t("Location", "الموقع"))
            ChoiceChips(listOf("all_syria") + tx.governorates.map { it.id } + listOf("neighboring", "international", "remote"), f.locations,
                { if (it in setOf("all_syria", "neighboring", "international", "remote")) s.location(it) else tx.placeName(it, s.ar) }
            ) { f = f.copy(locations = f.locations.toggle(it)) }

            Section(s.t("Organization type", "نوع الجهة"))
            ChoiceChips(listOf("un", "ingo", "local_ngo", "government", "private", "intl_org", "agency", "other"), f.orgTypes, s::orgType) {
                f = f.copy(orgTypes = f.orgTypes.toggle(it))
            }

            if (orgs.isNotEmpty()) {
                Section(s.t("Organization", "الجهة"))
                val shown = if (showAllOrgs) orgs else orgs.take(12)
                ChoiceChips(shown.map { it.first }, f.orgs, { o -> "$o · ${orgs.firstOrNull { it.first == o }?.second ?: 0}" }) {
                    f = f.copy(orgs = f.orgs.toggle(it))
                }
                if (orgs.size > 12) TextButton(onClick = { showAllOrgs = !showAllOrgs }) {
                    Text(if (showAllOrgs) s.t("Show less", "عرض أقل") else s.t("Show all", "عرض الكل"))
                }
            }

            Section(s.t("Employment type", "نوع التوظيف"))
            ChoiceChips(listOf("full_time", "part_time", "temporary", "contract", "consultancy", "internship", "volunteer"), f.empTypes, { s.empType(it) }) {
                f = f.copy(empTypes = f.empTypes.toggle(it))
            }

            Section(s.t("Experience", "الخبرة"))
            ChoiceChips(listOf("none", "fresh", "0-1", "1-3", "3-5", "5-10", "10+"), f.exp, { s.exp(it) }) { f = f.copy(exp = f.exp.toggle(it)) }

            Section(s.t("Publication date", "تاريخ النشر"))
            ChoiceChips(Posted.entries, setOfNotNull(f.posted), s::posted) {
                if (it == Posted.CUSTOM) showRange = true
                f = f.copy(posted = if (f.posted == it) null else it)
            }
            if (f.posted == Posted.CUSTOM && (f.customFrom != null || f.customTo != null)) {
                Text("${s.date(f.customFrom)} → ${s.date(f.customTo)}", style = MaterialTheme.typography.bodySmall)
            }

            Section(s.t("Deadline", "آخر موعد"))
            ChoiceChips(DeadlineFilter.entries, setOfNotNull(f.deadline), s::deadline) { f = f.copy(deadline = if (f.deadline == it) null else it) }

            Section(s.t("Languages required", "اللغات المطلوبة"))
            ChoiceChips(listOf("ar", "en", "fr"), f.langs, s::lang) { f = f.copy(langs = f.langs.toggle(it)) }

            Section(s.t("Source", "المصدر"))
            ChoiceChips(listOf("telegram", "un_ngo", "websites"), f.sourceKinds, s::sourceKind) { f = f.copy(sourceKinds = f.sourceKinds.toggle(it)) }
            val active = sources.filter { it.enabled && it.count > 0 }
            if (active.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                ChoiceChips(active.map { it.id }, f.sources, { id -> active.firstOrNull { it.id == id }?.name ?: id }) {
                    f = f.copy(sources = f.sources.toggle(it))
                }
            }

            Section(s.t("More", "المزيد"))
            Toggle(s.t("Remote jobs only", "وظائف عن بُعد فقط"), f.remoteOnly) { f = f.copy(remoteOnly = it) }
            Toggle(s.t("Jobs without experience requirements", "وظائف لا تتطلب خبرة"), f.noExperience) { f = f.copy(noExperience = it) }
            Toggle(s.t("Verified organization sources", "مصادر جهات موثّقة"), f.verifiedOnly) { f = f.copy(verifiedOnly = it) }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showRange) {
        val st = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showRange = false },
            confirmButton = {
                TextButton(onClick = {
                    fun d(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    f = f.copy(posted = Posted.CUSTOM, customFrom = d(st.selectedStartDateMillis), customTo = d(st.selectedEndDateMillis))
                    showRange = false
                }) { Text(s.t("OK", "موافق")) }
            },
            dismissButton = { TextButton(onClick = { showRange = false }) { Text(s.t("Cancel", "إلغاء")) } }
        ) {
            DateRangePicker(state = st, modifier = Modifier.height(480.dp))
        }
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

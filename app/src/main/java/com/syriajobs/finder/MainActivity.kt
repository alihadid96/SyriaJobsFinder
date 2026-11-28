package com.syriajobs.finder

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.syriajobs.finder.ui.LocalStr
import com.syriajobs.finder.ui.MainViewModel
import com.syriajobs.finder.ui.Str
import com.syriajobs.finder.ui.screens.CategoriesScreen
import com.syriajobs.finder.ui.screens.DetailScreen
import com.syriajobs.finder.ui.screens.FiltersScreen
import com.syriajobs.finder.ui.screens.HomeScreen
import com.syriajobs.finder.ui.screens.SearchScreen
import com.syriajobs.finder.ui.screens.SettingsScreen
import com.syriajobs.finder.ui.screens.SourcesScreen
import com.syriajobs.finder.ui.theme.SyriaJobsTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val pendingJob = mutableStateOf<String?>(null)
    private val pendingTab = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            val settings by vm.settings.collectAsState()
            val lang = settings?.lang ?: "system"
            val ar = lang == "ar" || (lang == "system" && Locale.getDefault().language == "ar")
            SyriaJobsTheme(settings?.theme ?: "system") {
                CompositionLocalProvider(
                    LocalStr provides Str(ar),
                    LocalLayoutDirection provides if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    AppRoot(vm, pendingJob, pendingTab)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.refreshIfStale()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i?.getStringExtra(EXTRA_JOB)?.let { pendingJob.value = it }
        i?.getStringExtra(EXTRA_TAB)?.let { pendingTab.value = it }
        if (i?.getBooleanExtra(EXTRA_FIRST_JOB, false) == true) pendingJob.value = FIRST
    }

    companion object {
        const val EXTRA_JOB = "job_id"
        const val EXTRA_TAB = "tab"              // home | search | categories | sources | settings (also used by CI screenshots)
        const val EXTRA_FIRST_JOB = "first_job"
        const val FIRST = "__first__"
    }
}

private data class Tab(val route: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val en: String, val ar: String)

private val tabs = listOf(
    Tab("home", Icons.Filled.Home, "Home", "الرئيسية"),
    Tab("search", Icons.Filled.Search, "Search", "بحث"),
    Tab("categories", Icons.Filled.Star, "Categories", "التخصصات"),
    Tab("sources", Icons.Filled.Info, "Sources", "المصادر"),
    Tab("settings", Icons.Filled.Settings, "Settings", "الإعدادات"),
)

private fun NavHostController.switchTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = route != "search"
}

@Composable
private fun AppRoot(
    vm: MainViewModel,
    pendingJob: androidx.compose.runtime.MutableState<String?>,
    pendingTab: androidx.compose.runtime.MutableState<String?>,
) {
    val s = LocalStr.current
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val jobs by vm.jobs.collectAsState()

    LaunchedEffect(pendingJob.value, jobs.isNotEmpty()) {
        val id = pendingJob.value ?: return@LaunchedEffect
        val target = if (id == MainActivity.FIRST) jobs.firstOrNull()?.id else id
        if (target != null) { nav.navigate("job/$target"); pendingJob.value = null }
    }
    LaunchedEffect(pendingTab.value) {
        pendingTab.value?.let { if (tabs.any { t -> t.route == it }) nav.switchTab(it); pendingTab.value = null }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (route in tabs.map { it.route }) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = route == t.route,
                        onClick = { if (route != t.route) nav.switchTab(t.route) },
                        icon = { Icon(t.icon, null) },
                        label = { Text(s.t(t.en, t.ar), maxLines = 1) }
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            NavHost(nav, startDestination = "home") {
                composable("home") { HomeScreen(vm, openSearch = { nav.switchTab("search") }, openJob = { nav.navigate("job/$it") }) }
                composable("search") {
                    SearchScreen(vm, autoFocus = true, openFilters = { nav.navigate("filters") }, openJob = { nav.navigate("job/$it") })
                }
                composable("filters") { FiltersScreen(vm, back = { nav.popBackStack() }) }
                composable("categories") { CategoriesScreen(vm, openSearch = { nav.switchTab("search") }) }
                composable("sources") { SourcesScreen(vm, openSearch = { nav.switchTab("search") }) }
                composable("settings") { SettingsScreen(vm) }
                composable("job/{id}") { e -> DetailScreen(vm, e.arguments?.getString("id") ?: "", back = { nav.popBackStack() }) }
            }
        }
    }
}

package com.syriajobs.finder.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.syriajobs.finder.BuildConfig
import com.syriajobs.finder.ui.LocalStr
import com.syriajobs.finder.ui.MainViewModel
import com.syriajobs.finder.ui.components.ChoiceChips

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s = LocalStr.current
    val ctx = LocalContext.current
    val st by vm.settings.collectAsState()
    val settings = st ?: return
    val sources by vm.sources.collectAsState()
    val jobs by vm.jobs.collectAsState()
    var dialog by remember { mutableStateOf<String?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setNotify(granted)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(s.t("Settings", "الإعدادات"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Group(s.t("Language", "اللغة")) {
            Segmented(listOf("system" to s.t("System", "النظام"), "ar" to "العربية", "en" to "English"), settings.lang, vm::setLang)
        }
        Group(s.t("Appearance", "المظهر")) {
            Segmented(listOf("system" to s.t("System", "النظام"), "light" to s.t("Light", "فاتح"), "dark" to s.t("Dark", "داكن")), settings.theme, vm::setTheme)
        }
        Group(s.t("Notifications", "الإشعارات")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.t("Notify me about new jobs", "أعلمني بالوظائف الجديدة"), modifier = Modifier.weight(1f))
                Switch(checked = settings.notify, onCheckedChange = { on ->
                    if (on && Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else vm.setNotify(on)
                })
            }
            Text(s.t("Your choices stay on this phone. No account or personal data is sent.",
                "تبقى اختياراتك على هذا الهاتف فقط. لا يُرسل أي حساب أو بيانات شخصية."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (settings.notify) {
                Spacer(Modifier.height(8.dp))
                val topics = listOf("cat:meal", "cat:finance", "cat:it", "cat:project", "cat:health", "cat:protection", "cat:education",
                    "cat:logistics", "cat:hr", "cat:engineering", "org:un", "org:ngo", "gov:damascus", "gov:rural_damascus", "gov:aleppo",
                    "gov:homs", "gov:hama", "gov:latakia", "gov:tartus", "gov:idlib", "gov:daraa", "gov:deir_ez_zor", "gov:raqqa", "gov:hasakah", "remote")
                ChoiceChips(topics, settings.topics, { t ->
                    when {
                        t.startsWith("cat:") -> vm.taxonomy.catName(t.removePrefix("cat:"), s.ar)
                        t.startsWith("gov:") -> vm.taxonomy.placeName(t.removePrefix("gov:"), s.ar)
                        t == "org:un" -> s.t("UN vacancies", "وظائف الأمم المتحدة")
                        t == "org:ngo" -> s.t("NGO vacancies", "وظائف المنظمات")
                        else -> s.t("Remote jobs", "وظائف عن بُعد")
                    }
                }) { vm.toggleTopic(it) }
            }
        }
        Group(s.t("Data", "البيانات")) {
            Text(s.t("${jobs.size} jobs saved for offline use", "${jobs.size} وظيفة محفوظة للاستخدام دون اتصال"))
            Text(s.t("Last check: ", "آخر فحص: ") + s.relative(settings.lastSync), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(s.t("Job list published: ", "تاريخ نشر قائمة الوظائف: ") + s.relative(com.syriajobs.finder.domain.Job.parseTime(settings.feedTime) ?: 0L),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val srcCounts = sources.filter { it.enabled }.joinToString(" · ") { "${it.name.substringBefore(" (")}: ${it.count}" }
            if (srcCounts.isNotEmpty()) Text(srcCounts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { vm.refresh(force = true) }) { Text(s.t("Update now", "تحديث الآن")) }
        }
        Group(s.t("About", "حول التطبيق")) {
            Link(s.t("About the application", "حول التطبيق")) { dialog = "about" }
            Link(s.t("Privacy policy", "سياسة الخصوصية")) { dialog = "privacy" }
            Link(s.t("Contact and report a problem", "التواصل والإبلاغ عن مشكلة")) { openUrl(ctx, "${BuildConfig.REPO_URL}/issues/new?labels=feedback") }
            Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        }
    }

    dialog?.let { d ->
        AlertDialog(
            onDismissRequest = { dialog = null },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(s.t("Close", "إغلاق")) } },
            title = { Text(if (d == "about") s.t("About SyriaJobs Finder", "حول باحث وظائف سوريا") else s.t("Privacy policy", "سياسة الخصوصية")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (d == "about") {
                        Text(s.t(
                            "SyriaJobs Finder gathers the latest public job advertisements relevant to Syrians — from ReliefWeb (UN agencies and NGOs), public Telegram channels and job websites — and makes them searchable in Arabic and English. It is search-only: no registration, no accounts. Always apply through the original advertisement.",
                            "يجمع باحث وظائف سوريا أحدث إعلانات التوظيف العامة التي تهم السوريين — من ريليف ويب (وكالات الأمم المتحدة والمنظمات) وقنوات تلغرام العامة ومواقع التوظيف — ويتيح البحث فيها بالعربية والإنجليزية. التطبيق للبحث فقط: بلا تسجيل وبلا حسابات. قدّم دائماً عبر الإعلان الأصلي."))
                        Spacer(Modifier.height(8.dp))
                        Text(s.t("Active sources: ", "المصادر الفعّالة: ") + sources.count { it.enabled })
                    } else {
                        Text(s.t(
                            "• No account, login or profile exists.\n• The app downloads a public job list; it sends no personal data.\n• Settings and notification topics are stored only on your phone.\n• Notifications are matched on the phone; no push token is registered.\n• Reports open GitHub in your browser; you decide what to send.\n• Job ads belong to their publishers; the app shows them with a link to the original.",
                            "• لا يوجد حساب أو تسجيل دخول أو ملف شخصي.\n• يقوم التطبيق بتنزيل قائمة وظائف عامة ولا يرسل أي بيانات شخصية.\n• تُحفظ الإعدادات ومواضيع الإشعارات على هاتفك فقط.\n• تتم مطابقة الإشعارات على الهاتف دون تسجيل أي معرّف.\n• البلاغات تفتح GitHub في المتصفح وأنت من يقرر ما يُرسل.\n• الإعلانات ملك ناشريها ويعرضها التطبيق مع رابط للأصل."))
                    }
                }
            }
        )
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(top = 14.dp), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Segmented(options: List<Pair<String, String>>, value: String, onPick: (String) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (k, label) ->
            SegmentedButton(selected = value == k, onClick = { onPick(k) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) { Text(label) }
        }
    }
}

@Composable
private fun Link(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label, modifier = Modifier.fillMaxWidth()) }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

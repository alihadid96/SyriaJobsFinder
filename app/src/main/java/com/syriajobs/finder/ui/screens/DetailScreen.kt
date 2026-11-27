package com.syriajobs.finder.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.syriajobs.finder.BuildConfig
import com.syriajobs.finder.data.JobDetail
import com.syriajobs.finder.domain.Job
import com.syriajobs.finder.domain.Taxonomy
import com.syriajobs.finder.ui.LocalStr
import com.syriajobs.finder.ui.MainViewModel
import com.syriajobs.finder.ui.Str
import com.syriajobs.finder.ui.components.EmptyState
import com.syriajobs.finder.ui.components.Pill
import com.syriajobs.finder.ui.components.StatusBadge
import com.syriajobs.finder.ui.components.placeText

fun openUrl(ctx: Context, url: String?) {
    if (url.isNullOrBlank()) return
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(ctx, url, Toast.LENGTH_LONG).show() }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(vm: MainViewModel, id: String, back: () -> Unit) {
    val s = LocalStr.current
    val ctx = LocalContext.current
    val jobs by vm.jobs.collectAsState()
    val job: Job? = remember(jobs, id) { jobs.firstOrNull { it.id == id } }
    var detail by remember(id) { mutableStateOf<JobDetail?>(null) }
    var loading by remember(id) { mutableStateOf(true) }
    var report by remember { mutableStateOf(false) }
    LaunchedEffect(id) { detail = vm.detail(id); loading = false }

    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), topBar = {
        TopAppBar(
            windowInsets = WindowInsets(0, 0, 0, 0),
            title = { Text(s.t("Job details", "تفاصيل الوظيفة")) },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
            actions = { if (job != null) IconButton(onClick = { share(ctx, job, s) }) { Icon(Icons.Filled.Share, s.t("Share", "مشاركة")) } }
        )
    }) { pad ->
        if (job == null) {
            Column(Modifier.padding(pad)) { EmptyState(s.t("This job is no longer in the list", "لم تعد هذه الوظيفة في القائمة")) }
            return@Scaffold
        }
        val f = job.f
        val tx = vm.taxonomy
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(job.status())
                Spacer(Modifier.width(8.dp))
                s.daysLeft(job.deadline)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            SelectionContainer {
                Text(f.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }
            Text(f.org ?: s.notSpecified, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                f.cats.forEach { Pill("${Taxonomy.emoji[it] ?: ""} ${tx.catName(it, s.ar)}") }
            }

            Button(
                onClick = { openUrl(ctx, f.url ?: f.applyUrl) },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) { Text(s.t("OPEN ORIGINAL JOB ADVERTISEMENT", "فتح الإعلان الأصلي"), fontWeight = FontWeight.Bold) }
            if (f.applyUrl != null && f.applyUrl != f.url) {
                OutlinedButton(onClick = { openUrl(ctx, f.applyUrl) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(s.t("Open application link", "فتح رابط التقديم"))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { copy(ctx, f.url ?: f.applyUrl ?: "", s) }, modifier = Modifier.weight(1f)) { Text(s.t("Copy link", "نسخ الرابط")) }
                OutlinedButton(onClick = { share(ctx, job, s) }, modifier = Modifier.weight(1f)) { Text(s.t("Share", "مشاركة")) }
            }

            InfoCard {
                Field(s.t("Location", "الموقع"), placeText(job, tx, s.ar, s.notSpecified))
                Field(s.t("Work mode", "طريقة العمل"), s.workMode(f.workMode))
                Field(s.t("Employment type", "نوع التوظيف"), s.empType(f.empType))
                Field(s.t("Experience", "الخبرة"), detail?.experience ?: s.exp(f.expLevel))
                Field(s.t("Education", "المؤهل العلمي"), detail?.education ?: s.notSpecified)
                Field(s.t("Languages", "اللغات"), f.langs.takeIf { it.isNotEmpty() }?.joinToString("، ".takeIf { s.ar } ?: ", ") { s.lang(it) } ?: s.notSpecified)
                if (detail?.skills?.isNotEmpty() == true) Field(s.t("Skills", "المهارات"), detail!!.skills.joinToString(", "))
                Field(s.t("Salary", "الراتب"), f.salary ?: s.notSpecified)
                Field(s.t("Deadline", "آخر موعد للتقديم"), s.date(job.deadline))
                Field(s.t("Published", "تاريخ النشر"), s.relative(job.publishedAt))
                Field(s.t("Organization type", "نوع الجهة"), s.orgType(f.orgType))
            }

            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp))
            val d = detail
            if (d != null) {
                TextSection(s.t("Description", "الوصف"), d.description)
                TextSection(s.t("Responsibilities", "المهام والمسؤوليات"), d.responsibilities)
                TextSection(s.t("Requirements & qualifications", "المتطلبات والمؤهلات"), d.qualifications)
                TextSection(s.t("How to apply", "طريقة التقديم"), d.howToApply)
                if (!d.fullTextAllowed) Text(
                    s.t("This source does not allow republishing the full text. Open the original advertisement to read it.",
                        "لا يسمح هذا المصدر بإعادة نشر النص الكامل. افتح الإعلان الأصلي لقراءته."),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp)
                )
            } else if (!loading) {
                f.snippet?.let { TextSection(s.t("Summary", "ملخص"), it) }
                Text(s.t("Full details are not saved offline yet. Connect to the internet or open the original advertisement.",
                    "التفاصيل الكاملة غير محفوظة بعد. اتصل بالإنترنت أو افتح الإعلان الأصلي."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }

            InfoCard {
                Field(s.t("Source", "المصدر"), f.sourceName ?: f.source)
                Field(s.t("Source type", "نوع المصدر"), s.reliability(f.reliability))
                f.forwarded?.let { Field(s.t("Forwarded from", "معاد توجيهه من"), it) }
                if (f.ai == true) Field(s.t("Extraction", "الاستخراج"), s.t("Fields read automatically — check the original", "حقول مستخرجة آلياً — راجع الإعلان الأصلي"))
                Text(
                    s.t("The source type describes where the ad was published; it does not verify this vacancy.",
                        "نوع المصدر يصف مكان نشر الإعلان ولا يعني التحقق من هذه الوظيفة."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (f.links.isNotEmpty()) {
                Text(s.t("Also published on", "منشور أيضاً في"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                f.links.forEach { l ->
                    TextButton(onClick = { openUrl(ctx, l.url) }) { Text("↗ " + l.sourceName.ifBlank { l.source }) }
                }
            }
            if (f.possibleDup != null) {
                Text(s.t("A similar ad was found from another source; it is listed separately until reviewed.",
                    "وُجد إعلان مشابه من مصدر آخر، ويُعرض منفصلاً حتى تتم مراجعته."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
            OutlinedButton(onClick = { report = true }, modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
                Icon(Icons.Filled.Warning, null); Text("  " + s.t("Report incorrect information", "الإبلاغ عن معلومات خاطئة"))
            }
            Text("ID: ${f.id}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(24.dp))
        }
    }

    if (report && job != null) ReportDialog(job, onDismiss = { report = false })
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(top = 16.dp), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) { Column(Modifier.padding(14.dp)) { content() } }
}

@Composable
private fun Field(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.58f))
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun TextSection(title: String, body: String?) {
    if (body.isNullOrBlank()) return
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
    SelectionContainer { Text(body, style = MaterialTheme.typography.bodyMedium) }
}

private fun copy(ctx: Context, text: String, s: Str) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("link", text))
    Toast.makeText(ctx, s.t("Link copied", "تم نسخ الرابط"), Toast.LENGTH_SHORT).show()
}

private fun share(ctx: Context, job: Job, s: Str) {
    val f = job.f
    val text = buildString {
        appendLine(f.title)
        f.org?.let { appendLine(it) }
        job.deadline?.let { appendLine(s.t("Deadline: ", "آخر موعد: ") + s.date(it)) }
        appendLine(f.url ?: f.applyUrl ?: "")
        append(s.t("— via SyriaJobs Finder", "— عبر تطبيق باحث وظائف سوريا"))
    }
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun ReportDialog(job: Job, onDismiss: () -> Unit) {
    val s = LocalStr.current
    val ctx = LocalContext.current
    val reasons = listOf(
        "expired" to s.t("Vacancy has expired", "انتهت الوظيفة"),
        "incorrect" to s.t("Incorrect details", "تفاصيل خاطئة"),
        "broken_link" to s.t("Broken link", "رابط لا يعمل"),
        "suspicious" to s.t("Suspicious advertisement", "إعلان مشبوه"),
        "duplicate" to s.t("Duplicate vacancy", "وظيفة مكررة"),
    )
    var pick by remember { mutableStateOf(reasons[1].first) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.t("Report a problem", "الإبلاغ عن مشكلة")) },
        text = {
            Column {
                reasons.forEach { (k, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = pick == k, onClick = { pick = k }); Text(label)
                    }
                }
                Text(s.t("Opens a pre-filled report on GitHub. No account in this app is needed.",
                    "سيُفتح بلاغ جاهز على GitHub. لا يلزم أي حساب في هذا التطبيق."),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val f = job.f
                val title = Uri.encode("[$pick] ${f.title}".take(120))
                val body = Uri.encode("Job id: ${f.id}\nReason: $pick\nTitle: ${f.title}\nOrganization: ${f.org ?: "-"}\nSource: ${f.sourceName ?: f.source}\nLink: ${f.url ?: "-"}\n\nDetails:\n")
                openUrl(ctx, "${BuildConfig.REPO_URL}/issues/new?labels=report&title=$title&body=$body")
                onDismiss()
            }) { Text(s.t("Send report", "إرسال البلاغ")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.t("Cancel", "إلغاء")) } }
    )
}

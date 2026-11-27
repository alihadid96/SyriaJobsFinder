package com.syriajobs.finder.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import com.syriajobs.finder.domain.Job
import com.syriajobs.finder.domain.JobStatus
import com.syriajobs.finder.domain.Taxonomy
import com.syriajobs.finder.ui.LocalStr
import com.syriajobs.finder.ui.theme.StatusGray
import com.syriajobs.finder.ui.theme.StatusGreen
import com.syriajobs.finder.ui.theme.StatusOrange
import com.syriajobs.finder.ui.theme.StatusRed

@Composable
fun statusColor(s: JobStatus): Color = when (s) {
    JobStatus.NEW -> MaterialTheme.colorScheme.tertiary
    JobStatus.ACTIVE -> StatusGreen
    JobStatus.CLOSING_SOON, JobStatus.CLOSING_TODAY -> StatusOrange
    JobStatus.EXPIRED -> StatusRed
    JobStatus.DEADLINE_UNKNOWN, JobStatus.SOURCE_UNAVAILABLE -> StatusGray
}

@Composable
fun StatusBadge(s: JobStatus) {
    val c = statusColor(s)
    Text(
        LocalStr.current.status(s),
        color = c, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.secondary) {
    Text(
        text, color = color, fontSize = 11.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.10f)).padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

fun placeText(j: Job, tx: Taxonomy, ar: Boolean, notSpecified: String): String {
    val gov = j.f.gov?.let { tx.placeName(it, ar) }
    val country = j.f.country?.let { if (it == "syria") (if (ar) "سوريا" else "Syria") else tx.placeName(it, ar) }
    val parts = listOfNotNull(j.f.city?.takeIf { c -> gov == null || !c.equals(gov, true) }, gov, country).distinct()
    return when {
        parts.isNotEmpty() -> parts.joinToString(ar.let { if (it) "، " else ", " })
        j.f.location != null -> j.f.location
        j.f.workMode == "remote" || j.f.scope == "remote" -> if (ar) "عن بُعد" else "Remote"
        else -> notSpecified
    }
}

/** Lightweight job card used in every list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JobCard(job: Job, tx: Taxonomy, onClick: () -> Unit) {
    val s = LocalStr.current
    val st = job.status()
    val f = job.f
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    f.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                StatusBadge(st)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                f.org ?: s.notSpecified, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocationOn, null, Modifier.padding(end = 3.dp).height(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    placeText(job, tx, s.ar, s.notSpecified), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Icon(Icons.Filled.DateRange, null, Modifier.padding(end = 3.dp).height(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                val dl = if (job.deadline != null) s.t("Deadline ", "آخر موعد ") + s.date(job.deadline) else s.t("Deadline: not specified", "آخر موعد: غير محدد")
                Text(
                    s.relative(job.publishedAt) + "  ·  " + dl, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                f.cats.take(2).forEach { Pill((Taxonomy.emoji[it] ?: "") + " " + tx.catName(it, s.ar)) }
                if (f.empType != null) Pill(s.empType(f.empType), MaterialTheme.colorScheme.primary)
                if (f.workMode == "remote") Pill(s.workMode("remote"), MaterialTheme.colorScheme.primary)
                Pill(sourceLabel(f.sourceName ?: f.source, f.links.size, s.ar), MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

fun sourceLabel(name: String, extra: Int, ar: Boolean): String =
    if (extra > 0) (if (ar) "$name +$extra" else "$name +$extra") else name

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun SearchField(
    value: String, onChange: (String) -> Unit, placeholder: String,
    modifier: Modifier = Modifier, focusRequester: FocusRequester? = null, readOnly: Boolean = false, onSubmit: () -> Unit = {},
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, readOnly = readOnly,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (value.isNotEmpty() && !readOnly) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, null) } },
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        ),
        modifier = modifier.fillMaxWidth().let { m -> if (focusRequester != null) m.focusRequester(focusRequester) else m },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(options: List<T>, selected: Set<T>, label: (T) -> String, onToggle: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        options.forEach { o -> FilterChip(selected = o in selected, onClick = { onToggle(o) }, label = { Text(label(o)) }) }
    }
}

@Composable
fun EmptyState(title: String, body: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🔍", fontSize = 40.sp)
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
            if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

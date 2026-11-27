package com.syriajobs.finder.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.syriajobs.finder.domain.DeadlineFilter
import com.syriajobs.finder.domain.JobStatus
import com.syriajobs.finder.domain.Posted
import com.syriajobs.finder.domain.SortMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Arabic / English text kept side by side so both languages stay in sync. */
class Str(val ar: Boolean) {
    fun t(en: String, ar: String) = if (this.ar) ar else en

    val notSpecified get() = t("Not specified", "غير محدد")

    fun empType(k: String?) = when (k) {
        "full_time" -> t("Full-time", "دوام كامل")
        "part_time" -> t("Part-time", "دوام جزئي")
        "temporary" -> t("Temporary", "مؤقت")
        "contract" -> t("Contract", "عقد")
        "consultancy" -> t("Consultancy", "استشارة")
        "internship" -> t("Internship", "تدريب")
        "volunteer" -> t("Volunteer", "تطوع")
        null -> notSpecified
        else -> k
    }

    fun exp(k: String?) = when (k) {
        "none" -> t("No experience", "بدون خبرة")
        "fresh" -> t("Fresh graduate", "حديث التخرج")
        "0-1" -> t("0–1 year", "0–1 سنة")
        "1-3" -> t("1–3 years", "1–3 سنوات")
        "3-5" -> t("3–5 years", "3–5 سنوات")
        "5-10" -> t("5–10 years", "5–10 سنوات")
        "10+" -> t("More than 10 years", "أكثر من 10 سنوات")
        null -> notSpecified
        else -> k
    }

    fun orgType(k: String?) = when (k) {
        "un" -> t("United Nations", "الأمم المتحدة")
        "ingo" -> t("International NGO", "منظمة دولية غير حكومية")
        "local_ngo" -> t("Local NGO", "منظمة محلية")
        "ngo" -> t("NGOs", "المنظمات")
        "government" -> t("Government", "جهة حكومية")
        "private" -> t("Private company", "شركة خاصة")
        "intl_org" -> t("International organization", "منظمة دولية")
        "agency" -> t("Recruitment agency", "مكتب توظيف")
        else -> t("Other", "أخرى")
    }

    fun workMode(k: String?) = when (k) {
        "remote" -> t("Remote", "عن بُعد")
        "hybrid" -> t("Hybrid", "هجين")
        "onsite" -> t("On-site", "حضوري")
        else -> notSpecified
    }

    fun lang(k: String) = when (k) {
        "ar" -> t("Arabic", "العربية")
        "en" -> t("English", "الإنجليزية")
        "fr" -> t("French", "الفرنسية")
        "tr" -> t("Turkish", "التركية")
        "ku" -> t("Kurdish", "الكردية")
        else -> k
    }

    fun status(s: JobStatus) = when (s) {
        JobStatus.NEW -> t("New", "جديد")
        JobStatus.ACTIVE -> t("Open", "متاح")
        JobStatus.CLOSING_SOON -> t("Closing soon", "يغلق قريباً")
        JobStatus.CLOSING_TODAY -> t("Closing today", "يغلق اليوم")
        JobStatus.EXPIRED -> t("Expired", "منتهي")
        JobStatus.DEADLINE_UNKNOWN -> t("Deadline unknown", "الموعد غير معروف")
        JobStatus.SOURCE_UNAVAILABLE -> t("Source unavailable", "المصدر غير متاح")
    }

    fun reliability(k: String?) = when (k) {
        "official" -> t("Official organization website", "موقع رسمي للجهة")
        "verified_channel" -> t("Verified public channel", "قناة عامة موثّقة")
        "public_page" -> t("Public recruitment page", "صفحة توظيف عامة")
        else -> t("Unverified source", "مصدر غير موثّق")
    }

    fun location(k: String) = when (k) {
        "all_syria" -> t("All Syria", "كل سوريا")
        "neighboring" -> t("Neighboring countries", "دول الجوار")
        "international" -> t("International", "دولي")
        "remote" -> t("Remote worldwide", "عن بُعد من أي مكان")
        else -> k
    }

    fun sort(m: SortMode) = when (m) {
        SortMode.RELEVANCE -> t("Most relevant", "الأكثر صلة")
        SortMode.NEWEST -> t("Newest", "الأحدث")
        SortMode.DEADLINE -> t("Deadline soonest", "الأقرب إغلاقاً")
    }

    fun posted(p: Posted) = when (p) {
        Posted.TODAY -> t("Today", "اليوم")
        Posted.H24 -> t("Last 24 hours", "آخر 24 ساعة")
        Posted.D3 -> t("Last 3 days", "آخر 3 أيام")
        Posted.D7 -> t("Last 7 days", "آخر 7 أيام")
        Posted.D30 -> t("Last 30 days", "آخر 30 يوماً")
        Posted.CUSTOM -> t("Custom range", "فترة مخصصة")
    }

    fun deadline(d: DeadlineFilter) = when (d) {
        DeadlineFilter.OPEN -> t("Open applications only", "المتاحة فقط")
        DeadlineFilter.TODAY -> t("Closing today", "تغلق اليوم")
        DeadlineFilter.D3 -> t("Closing within 3 days", "تغلق خلال 3 أيام")
        DeadlineFilter.D7 -> t("Closing within 7 days", "تغلق خلال 7 أيام")
        DeadlineFilter.D30 -> t("Closing within 30 days", "تغلق خلال 30 يوماً")
        DeadlineFilter.EXPIRED -> t("Expired", "منتهية")
    }

    fun sourceKind(k: String) = when (k) {
        "telegram" -> "Telegram"
        "facebook" -> "Facebook"
        "linkedin" -> "LinkedIn"
        "un_ngo" -> t("UN & NGO websites", "مواقع الأمم المتحدة والمنظمات")
        "websites" -> t("Job websites", "مواقع التوظيف")
        else -> k
    }

    private val locale get() = if (ar) Locale("ar") else Locale.ENGLISH
    private val dateFmt get() = DateTimeFormatter.ofPattern("d MMM yyyy", locale)

    fun date(d: LocalDate?) = d?.format(dateFmt) ?: notSpecified

    fun relative(epochMs: Long): String {
        if (epochMs <= 0) return notSpecified
        val mins = (System.currentTimeMillis() - epochMs) / 60_000
        return when {
            mins < 1 -> t("just now", "الآن")
            mins < 60 -> t("$mins min ago", "منذ $mins د")
            mins < 24 * 60 -> t("${mins / 60} h ago", "منذ ${mins / 60} س")
            mins < 7 * 24 * 60 -> t("${mins / 1440} d ago", "منذ ${mins / 1440} يوم")
            else -> Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate().format(dateFmt)
        }
    }

    fun daysLeft(d: LocalDate?): String? {
        d ?: return null
        val n = ChronoUnit.DAYS.between(LocalDate.now(), d)
        return when {
            n < 0 -> null
            n == 0L -> t("closes today", "يغلق اليوم")
            n == 1L -> t("1 day left", "بقي يوم")
            else -> t("$n days left", "بقي $n أيام")
        }
    }
}

val LocalStr = staticCompositionLocalOf { Str(false) }

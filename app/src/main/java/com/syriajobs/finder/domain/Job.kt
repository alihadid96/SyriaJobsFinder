package com.syriajobs.finder.domain

import com.syriajobs.finder.data.FeedJob
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

enum class JobStatus { NEW, ACTIVE, CLOSING_SOON, CLOSING_TODAY, EXPIRED, DEADLINE_UNKNOWN, SOURCE_UNAVAILABLE }

/** A feed job plus the pre-computed values search and filters need. */
class Job(
    val f: FeedJob,
    val titleNorm: String,
    val searchText: String,
    val titleTokens: List<String>,
    val sortTime: Long,
    val publishedAt: Long,
    val deadline: LocalDate?,
) {
    val id get() = f.id

    fun status(today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()): JobStatus {
        deadline?.let {
            if (it.isBefore(today)) return JobStatus.EXPIRED
            if (it == today) return JobStatus.CLOSING_TODAY
            if (!it.isAfter(today.plusDays(3))) return JobStatus.CLOSING_SOON
        }
        if (f.sourceUnavailable == true && deadline == null) return JobStatus.SOURCE_UNAVAILABLE
        if (now - publishedAt <= 24L * 3600_000) return JobStatus.NEW
        return if (deadline != null) JobStatus.ACTIVE else JobStatus.DEADLINE_UNKNOWN
    }

    val isOpen get() = status() != JobStatus.EXPIRED

    companion object {
        fun parseTime(s: String?): Long? {
            if (s.isNullOrBlank()) return null
            return runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
                ?: runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
                ?: runCatching { LocalDate.parse(s.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
        }

        fun sortTimeOf(j: FeedJob): Long = parseTime(j.published) ?: parseTime(j.firstSeen) ?: 0L

        fun from(f: FeedJob, tx: Taxonomy): Job {
            val placeNames = listOfNotNull(f.gov, f.country).flatMap { id ->
                tx.place(id)?.let { listOf(it.en, it.ar) } ?: emptyList()
            }
            val catNames = f.cats.flatMap { id -> tx.category(id)?.let { listOf(it.en, it.ar) } ?: emptyList() }
            val search = TextNorm.normalize(
                listOfNotNull(f.title, f.org, f.location, f.city, f.snippet, f.sourceName, f.salary)
                    .plus(placeNames).plus(catNames).joinToString(" ")
            )
            val tn = TextNorm.normalize(f.title)
            val pub = parseTime(f.published) ?: parseTime(f.firstSeen) ?: 0L
            val firstSeen = parseTime(f.firstSeen) ?: pub
            return Job(
                f = f,
                titleNorm = tn,
                searchText = " $search ",
                titleTokens = (tn + " " + TextNorm.normalize(f.org)).split(' ').filter { it.length >= 3 },
                sortTime = pub,
                publishedAt = maxOf(pub, firstSeen).takeIf { f.published == null } ?: pub,
                deadline = f.deadline?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() },
            )
        }
    }
}

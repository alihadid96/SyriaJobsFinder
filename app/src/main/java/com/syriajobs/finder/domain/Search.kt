package com.syriajobs.finder.domain

import java.time.LocalDate
import java.time.ZoneId

enum class SortMode { RELEVANCE, NEWEST, DEADLINE }
enum class Posted { TODAY, H24, D3, D7, D30, CUSTOM }
enum class DeadlineFilter { OPEN, TODAY, D3, D7, D30, EXPIRED }

/** Location keys: governorate ids, plus all_syria | neighboring | international | remote. */
data class Filters(
    val cats: Set<String> = emptySet(),
    val locations: Set<String> = emptySet(),
    val orgTypes: Set<String> = emptySet(),
    val orgs: Set<String> = emptySet(),
    val empTypes: Set<String> = emptySet(),
    val exp: Set<String> = emptySet(),
    val posted: Posted? = null,
    val customFrom: LocalDate? = null,
    val customTo: LocalDate? = null,
    val deadline: DeadlineFilter? = null,
    val langs: Set<String> = emptySet(),
    val remoteOnly: Boolean = false,
    val noExperience: Boolean = false,
    val verifiedOnly: Boolean = false,
    val sources: Set<String> = emptySet(),
    val sourceKinds: Set<String> = emptySet(),
) {
    val count: Int
        get() = listOf(cats, locations, orgTypes, orgs, empTypes, exp, langs, sources, sourceKinds).count { it.isNotEmpty() } +
            listOf(posted != null, deadline != null, remoteOnly, noExperience, verifiedOnly).count { it }
}

class SearchEngine(private val tx: Taxonomy) {

    private data class Term(val raw: String, val variants: Set<String>, val cats: Set<String>)

    private fun expand(token: String): Term {
        val variants = HashSet<String>()
        variants.add(token)
        tx.synonyms[token]?.let { variants.addAll(it) }
        val cats = HashSet<String>()
        tx.keywordCats[token]?.let { cats.addAll(it) }
        for (v in variants) tx.keywordCats[v]?.let { cats.addAll(it) }
        return Term(token, variants, cats)
    }

    /** Splits a query into terms; multi-word synonyms / keywords ("case worker",
     *  "ريف دمشق", "monitoring and evaluation") are kept together. */
    private fun terms(query: String): List<Term> {
        val words = TextNorm.normalize(query).split(' ').filter { it.isNotBlank() }
        val out = ArrayList<Term>()
        var i = 0
        while (i < words.size) {
            var taken = 1
            for (n in minOf(4, words.size - i) downTo 2) {
                val phrase = words.subList(i, i + n).joinToString(" ")
                if (tx.synonyms.containsKey(phrase) || tx.keywordCats.containsKey(phrase)) {
                    out.add(expand(phrase)); taken = n; break
                }
            }
            if (taken == 1) {
                val w = words[i]
                if (w.length >= 2 || TextNorm.hasArabic(w)) out.add(expand(w))
            }
            i += taken
        }
        return out
    }

    private fun fuzzyHit(job: Job, token: String): Boolean {
        if (token.length < 4 || TextNorm.hasArabic(token) && token.length < 4) return false
        val max = if (token.length >= 8) 2 else 1
        return job.titleTokens.any { w ->
            val cand = if (w.length > token.length + 2) w.take(token.length) else w
            TextNorm.levenshtein(cand, token, max) <= max
        }
    }

    /** Score of a job for the query (0 = no match). Every term must match. */
    private fun score(job: Job, terms: List<Term>, fuzzy: Boolean): Int {
        var total = 0
        for (t in terms) {
            var s = 0
            if (t.variants.any { TextNorm.containsTerm(job.titleNorm, it) }) s = 10
            else if (t.variants.any { TextNorm.containsTerm(job.searchText, it) }) s = 4
            if (t.cats.isNotEmpty() && job.f.cats.any { it in t.cats }) s = maxOf(s, 6)
            if (s == 0 && fuzzy && fuzzyHit(job, t.raw)) s = 3
            if (s == 0) return 0
            total += s
        }
        return total
    }

    fun search(all: List<Job>, query: String, filters: Filters, sort: SortMode, today: LocalDate = LocalDate.now()): List<Job> {
        val pool = all.filter { matches(it, filters, today) }
        val ts = terms(query)
        if (ts.isEmpty()) return sorted(pool.map { it to 0 }, if (sort == SortMode.RELEVANCE) SortMode.NEWEST else sort)
        var scored = pool.map { it to score(it, ts, false) }.filter { it.second > 0 }
        if (scored.size < 5) {
            // tolerate misspellings when exact matching finds little
            val seen = scored.map { it.first.id }.toSet()
            scored = scored + pool.filter { it.id !in seen }.map { it to score(it, ts, true) }.filter { it.second > 0 }
        }
        return sorted(scored, sort)
    }

    private fun sorted(items: List<Pair<Job, Int>>, sort: SortMode): List<Job> = when (sort) {
        SortMode.RELEVANCE -> items.sortedWith(compareByDescending<Pair<Job, Int>> { it.second }
            .thenBy { if (it.first.isOpen) 0 else 1 }.thenByDescending { it.first.sortTime })
        SortMode.NEWEST -> items.sortedByDescending { it.first.sortTime }
        SortMode.DEADLINE -> items.sortedWith(compareBy<Pair<Job, Int>> { if (it.first.isOpen) 0 else 1 }
            .thenBy { it.first.deadline ?: LocalDate.MAX })
    }.map { it.first }

    fun matches(j: Job, f: Filters, today: LocalDate): Boolean {
        val x = j.f
        if (f.cats.isNotEmpty() && x.cats.none { it in f.cats }) return false
        if (f.locations.isNotEmpty() && f.locations.none { locMatch(j, it) }) return false
        if (f.orgTypes.isNotEmpty()) {
            val t = x.orgType ?: "other"
            val ok = f.orgTypes.any { it == t || (it == "ngo" && (t == "ingo" || t == "local_ngo")) }
            if (!ok) return false
        }
        if (f.orgs.isNotEmpty() && (x.org == null || x.org !in f.orgs)) return false
        if (f.empTypes.isNotEmpty() && (x.empType == null || x.empType !in f.empTypes)) return false
        if (f.exp.isNotEmpty() && (x.expLevel == null || x.expLevel !in f.exp)) return false
        if (f.langs.isNotEmpty() && !f.langs.all { it in x.langs }) return false
        if (f.remoteOnly && x.workMode != "remote" && x.scope != "remote") return false
        if (f.noExperience && x.expLevel !in setOf("none", "fresh", "0-1")) return false
        if (f.verifiedOnly && x.reliability !in setOf("official", "verified_channel")) return false
        if (f.sources.isNotEmpty() && x.source !in f.sources && x.links.none { it.source in f.sources }) return false
        if (f.sourceKinds.isNotEmpty() && kindOf(x.sourceKind) !in f.sourceKinds) return false
        f.posted?.let { p ->
            val pub = java.time.Instant.ofEpochMilli(j.publishedAt).atZone(ZoneId.systemDefault()).toLocalDate()
            val now = System.currentTimeMillis()
            val ok = when (p) {
                Posted.TODAY -> pub == today
                Posted.H24 -> now - j.publishedAt <= 24L * 3600_000
                Posted.D3 -> now - j.publishedAt <= 3L * 24 * 3600_000
                Posted.D7 -> now - j.publishedAt <= 7L * 24 * 3600_000
                Posted.D30 -> now - j.publishedAt <= 30L * 24 * 3600_000
                Posted.CUSTOM -> (f.customFrom == null || !pub.isBefore(f.customFrom)) && (f.customTo == null || !pub.isAfter(f.customTo))
            }
            if (!ok) return false
        }
        f.deadline?.let { d ->
            val dl = j.deadline
            val ok = when (d) {
                DeadlineFilter.OPEN -> dl == null || !dl.isBefore(today)
                DeadlineFilter.TODAY -> dl == today
                DeadlineFilter.D3 -> dl != null && !dl.isBefore(today) && !dl.isAfter(today.plusDays(3))
                DeadlineFilter.D7 -> dl != null && !dl.isBefore(today) && !dl.isAfter(today.plusDays(7))
                DeadlineFilter.D30 -> dl != null && !dl.isBefore(today) && !dl.isAfter(today.plusDays(30))
                DeadlineFilter.EXPIRED -> dl != null && dl.isBefore(today)
            }
            if (!ok) return false
        }
        return true
    }

    private fun locMatch(j: Job, key: String): Boolean = when (key) {
        "all_syria" -> j.f.country == "syria" || j.f.scope == "syria"
        "neighboring" -> j.f.scope == "neighboring"
        "international" -> j.f.scope == "international" || (j.f.country != null && j.f.country != "syria" && j.f.scope != "neighboring")
        "remote" -> j.f.scope == "remote" || j.f.workMode == "remote"
        else -> j.f.gov == key
    }

    companion object {
        /** Groups source types for the Sources screen. */
        fun kindOf(kind: String?): String = when (kind) {
            "telegram" -> "telegram"
            "facebook" -> "facebook"
            "linkedin" -> "linkedin"
            "reliefweb" -> "un_ngo"
            else -> "websites"
        }
    }
}

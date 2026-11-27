package com.syriajobs.finder

import com.syriajobs.finder.data.FeedJob
import com.syriajobs.finder.domain.DeadlineFilter
import com.syriajobs.finder.domain.Filters
import com.syriajobs.finder.domain.Job
import com.syriajobs.finder.domain.JobStatus
import com.syriajobs.finder.domain.SearchEngine
import com.syriajobs.finder.domain.SortMode
import com.syriajobs.finder.domain.Taxonomy
import com.syriajobs.finder.domain.TextNorm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class SearchTest {
    private val tx = Taxonomy.parse(File("../shared/taxonomy.json").readText())
    private val engine = SearchEngine(tx)
    private val today = LocalDate.now()

    private fun job(id: String, title: String, cats: List<String>, org: String? = null, gov: String? = null,
                    deadline: LocalDate? = today.plusDays(10), orgType: String? = null, workMode: String? = null) =
        Job.from(FeedJob(id = id, title = title, cats = cats, org = org, gov = gov, country = if (gov != null) "syria" else null,
            deadline = deadline?.toString(), orgType = orgType, workMode = workMode, firstSeen = "2026-11-01T00:00:00+00:00",
            source = "test"), tx)

    private val jobs = listOf(
        job("1", "Monitoring and Evaluation Officer", listOf("meal"), "NRC", "damascus", orgType = "ingo"),
        job("2", "Accountability Officer", listOf("meal"), "DRC", "aleppo", orgType = "ingo"),
        job("3", "MEAL Assistant", listOf("meal"), "UNICEF", "homs", orgType = "un"),
        job("4", "Accountant", listOf("finance"), "Shafak", "idlib", orgType = "local_ngo"),
        job("5", "Senior Accountant", listOf("finance"), "WFP", "damascus", orgType = "un"),
        job("6", "Finance Assistant", listOf("finance"), "UNDP", "damascus", deadline = today.minusDays(2), orgType = "un"),
        job("7", "محاسب", listOf("finance"), "شركة تجارية", "damascus", orgType = "private"),
        job("8", "Software Developer", listOf("it"), "Remote Co", null, workMode = "remote"),
        job("9", "مطور تطبيقات أندرويد", listOf("it"), null, "latakia"),
        job("10", "Nurse", listOf("health"), "MSF", "idlib", deadline = today, orgType = "ingo"),
    )

    private fun ids(q: String, f: Filters = Filters()) = engine.search(jobs, q, f, SortMode.RELEVANCE, today).map { it.id }.toSet()

    @Test fun normalizeArabic() {
        assertEquals("الانكليزيه", TextNorm.normalize("الإنكليزيَّة"))
        assertEquals("25-12-2026", TextNorm.normalize("٢٥-١٢-٢٠٢٦"))
    }

    @Test fun mealFindsRelatedTitles() {
        assertTrue(ids("MEAL").containsAll(setOf("1", "2", "3")))
    }

    @Test fun arabicAccountantFindsEnglish() {
        val r = ids("محاسب")
        assertTrue(r.containsAll(setOf("4", "5", "6", "7")))
        assertFalse("1" in r)
    }

    @Test fun englishFindsArabic() {
        assertTrue("9" in ids("developer"))
        assertTrue("7" in ids("accountant damascus"))
    }

    @Test fun placeSynonyms() {
        assertTrue(ids("حلب").contains("2"))
        assertTrue(ids("Damascus").containsAll(setOf("1", "5", "7")))
    }

    @Test fun misspellingTolerated() {
        assertTrue("4" in ids("accountnt"))
        assertTrue("10" in ids("nurce"))
    }

    @Test fun filtersCombine() {
        val f = Filters(cats = setOf("finance"), locations = setOf("damascus"), deadline = DeadlineFilter.OPEN)
        assertEquals(setOf("5", "7"), ids("", f))
        assertEquals(setOf("3", "5", "6"), ids("", Filters(orgTypes = setOf("un"), cats = setOf("finance", "meal"))))
        assertEquals(setOf("1", "2", "4", "10"), ids("", Filters(orgTypes = setOf("ngo"))))
        assertEquals(setOf("8"), ids("", Filters(remoteOnly = true)))
    }

    @Test fun titleMatchRanksFirst() {
        val newer = Job.from(FeedJob(id = "n", title = "قائد فريق المسح غير الفني (NTS/EORE)", cats = listOf("meal", "protection"),
            published = "2026-11-27T20:00:00Z", source = "t"), tx)
        val older = Job.from(FeedJob(id = "o", title = "Readvertisement - MEAL Officer", cats = listOf("meal"),
            published = "2026-11-20T08:00:00Z", deadline = today.plusDays(5).toString(), source = "r"), tx)
        val r = engine.search(listOf(newer, older), "MEAL", Filters(), SortMode.RELEVANCE, today)
        assertEquals(listOf("o", "n"), r.map { it.id })
    }

    @Test fun status() {
        assertEquals(JobStatus.EXPIRED, jobs[5].status(today))
        assertEquals(JobStatus.CLOSING_TODAY, jobs[9].status(today))
    }
}

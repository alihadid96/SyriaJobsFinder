package com.syriajobs.finder.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class CategoryDef(
    val id: String,
    val en: String,
    val ar: String,
    val icon: String = "",
    val keywords: List<String> = emptyList(),
)

@Serializable
data class PlaceDef(val id: String, val en: String, val ar: String, val aliases: List<String> = emptyList())

@Serializable
data class TaxonomyFile(
    val version: Int,
    val categories: List<CategoryDef>,
    val synonyms: List<List<String>>,
    val governorates: List<PlaceDef>,
    val neighbors: List<PlaceDef>,
)

/** Shared/taxonomy.json, bundled as an asset (same file the collector uses). */
class Taxonomy(file: TaxonomyFile) {
    val categories = file.categories
    val governorates = file.governorates
    val neighbors = file.neighbors
    private val catById = categories.associateBy { it.id }
    private val govById = (governorates + neighbors).associateBy { it.id }

    /** normalized term -> all normalized variants in its synonym groups */
    val synonyms: Map<String, Set<String>>
    /** normalized keyword -> category ids */
    val keywordCats: Map<String, Set<String>>

    init {
        val syn = HashMap<String, MutableSet<String>>()
        for (group in file.synonyms) {
            val g = group.map { TextNorm.normalize(it) }.filter { it.isNotEmpty() }.toSet()
            for (t in g) syn.getOrPut(t) { HashSet() }.addAll(g)
        }
        // place aliases act as synonyms too ("حلب" finds "Aleppo")
        for (p in governorates + neighbors) {
            val g = (p.aliases + p.en + p.ar).map { TextNorm.normalize(it) }.filter { it.isNotEmpty() }.toSet()
            val core = setOf(TextNorm.normalize(p.en), TextNorm.normalize(p.ar))
            for (t in core) syn.getOrPut(t) { HashSet() }.addAll(g)
        }
        synonyms = syn
        val kc = HashMap<String, MutableSet<String>>()
        for (c in categories) {
            for (k in c.keywords + c.en + c.ar) {
                val n = TextNorm.normalize(k)
                if (n.isNotEmpty()) kc.getOrPut(n) { HashSet() }.add(c.id)
            }
        }
        keywordCats = kc
    }

    fun category(id: String) = catById[id]
    fun place(id: String) = govById[id]
    fun catName(id: String, ar: Boolean) = catById[id]?.let { if (ar) it.ar else it.en } ?: id
    fun placeName(id: String, ar: Boolean) = govById[id]?.let { if (ar) it.ar else it.en } ?: id

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String) = Taxonomy(json.decodeFromString(TaxonomyFile.serializer(), text))

        val emoji = mapOf(
            "it" to "💻", "finance" to "💰", "meal" to "📊", "project" to "📋", "hr" to "👥", "logistics" to "🚚",
            "admin" to "🗂️", "engineering" to "🏗️", "health" to "🩺", "protection" to "🛡️", "education" to "🎓",
            "communication" to "📣", "legal" to "⚖️", "research" to "🔬", "policy" to "🏛️", "sales" to "🛒",
            "marketing" to "📈", "customer_service" to "🎧", "environment" to "🌿", "agriculture" to "🌾",
            "security" to "🔐", "consultancy" to "🤝", "freelance" to "🧑‍💻", "internship" to "🎒",
            "driver_services" to "🚗", "other" to "➕",
        )
    }
}

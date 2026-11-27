package com.syriajobs.finder.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** JSON contract of the public feed published by the collector (data branch). */

@Serializable
data class FeedLink(val source: String = "", @SerialName("source_name") val sourceName: String = "", val url: String = "")

@Serializable
data class FeedJob(
    val id: String,
    val title: String,
    val org: String? = null,
    @SerialName("org_type") val orgType: String? = null,
    val cats: List<String> = emptyList(),
    val location: String? = null,
    val gov: String? = null,
    val city: String? = null,
    val country: String? = null,
    val scope: String? = null,
    @SerialName("work_mode") val workMode: String? = null,
    @SerialName("emp_type") val empType: String? = null,
    @SerialName("exp_level") val expLevel: String? = null,
    @SerialName("exp_years") val expYears: Int? = null,
    val langs: List<String> = emptyList(),
    val salary: String? = null,
    val published: String? = null,
    @SerialName("first_seen") val firstSeen: String? = null,
    val deadline: String? = null,
    val source: String = "",
    @SerialName("source_name") val sourceName: String? = null,
    @SerialName("source_kind") val sourceKind: String? = null,
    val reliability: String? = null,
    val url: String? = null,
    @SerialName("apply_url") val applyUrl: String? = null,
    val snippet: String? = null,
    val links: List<FeedLink> = emptyList(),
    val forwarded: String? = null,
    @SerialName("possible_dup") val possibleDup: String? = null,
    @SerialName("source_unavailable") val sourceUnavailable: Boolean? = null,
    val ai: Boolean? = null,
)

@Serializable
data class JobsFeed(val schema: Int = 1, @SerialName("generated_at") val generatedAt: String = "", val jobs: List<FeedJob> = emptyList())

@Serializable
data class FeedSource(
    val id: String,
    val name: String,
    val type: String,
    val reliability: String = "unverified",
    val url: String? = null,
    val enabled: Boolean = true,
    val note: String? = null,
    val count: Int = 0,
    @SerialName("last_ok") val lastOk: String? = null,
    val ok: Boolean = true,
)

@Serializable
data class FeedMeta(
    val schema: Int = 1,
    @SerialName("generated_at") val generatedAt: String = "",
    val count: Int = 0,
    val sources: List<FeedSource> = emptyList(),
)

@Serializable
data class JobDetail(
    val id: String,
    val description: String? = null,
    val responsibilities: String? = null,
    val qualifications: String? = null,
    val education: String? = null,
    val experience: String? = null,
    val skills: List<String> = emptyList(),
    val langs: List<String> = emptyList(),
    val salary: String? = null,
    @SerialName("how_to_apply") val howToApply: String? = null,
    @SerialName("full_text_allowed") val fullTextAllowed: Boolean = true,
)

package com.syriajobs.finder.domain

/** Notification topics, stored only on the device.
 *  cat:<category id> · org:un · org:ngo · gov:<governorate id> · remote */
object Topics {
    fun matches(j: Job, topic: String): Boolean {
        val f = j.f
        return when {
            topic.startsWith("cat:") -> topic.removePrefix("cat:") in f.cats
            topic == "org:un" -> f.orgType == "un"
            topic == "org:ngo" -> f.orgType == "ingo" || f.orgType == "local_ngo"
            topic.startsWith("gov:") -> f.gov == topic.removePrefix("gov:")
            topic == "remote" -> f.workMode == "remote" || f.scope == "remote"
            else -> false
        }
    }

    fun matchesAny(j: Job, topics: Set<String>) = topics.any { matches(j, it) }
}

package com.syriajobs.finder.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class AppSettings(
    val lang: String = "system",          // system | ar | en
    val theme: String = "system",         // system | light | dark
    val notify: Boolean = false,
    val topics: Set<String> = emptySet(), // cat:meal, org:un, org:ngo, gov:damascus, remote
    val lastSync: Long = 0,
    val feedTime: String = "",
)

/** Everything is stored on the phone only. No account, no server-side profile. */
class SettingsRepo(private val ctx: Context) {
    private object K {
        val lang = stringPreferencesKey("lang")
        val theme = stringPreferencesKey("theme")
        val notify = booleanPreferencesKey("notify")
        val topics = stringSetPreferencesKey("topics")
        val lastSync = longPreferencesKey("last_sync")
        val feedTime = stringPreferencesKey("feed_time")
        val known = stringSetPreferencesKey("known_ids")
    }

    val flow: Flow<AppSettings> = ctx.store.data.map {
        AppSettings(
            lang = it[K.lang] ?: "system",
            theme = it[K.theme] ?: "system",
            notify = it[K.notify] ?: false,
            topics = it[K.topics] ?: emptySet(),
            lastSync = it[K.lastSync] ?: 0,
            feedTime = it[K.feedTime] ?: "",
        )
    }

    suspend fun current() = flow.first()
    suspend fun setLang(v: String) = ctx.store.edit { it[K.lang] = v }
    suspend fun setTheme(v: String) = ctx.store.edit { it[K.theme] = v }
    suspend fun setNotify(v: Boolean) = ctx.store.edit { it[K.notify] = v }
    suspend fun setTopics(v: Set<String>) = ctx.store.edit { it[K.topics] = v }
    suspend fun markSynced(feedTime: String) = ctx.store.edit {
        it[K.lastSync] = System.currentTimeMillis(); it[K.feedTime] = feedTime
    }
    suspend fun knownIds(): Set<String>? = ctx.store.data.first()[K.known]
    suspend fun setKnownIds(ids: Set<String>) = ctx.store.edit { it[K.known] = ids }
}

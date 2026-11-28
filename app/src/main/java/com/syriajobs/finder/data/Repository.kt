package com.syriajobs.finder.data

import android.content.Context
import com.syriajobs.finder.BuildConfig
import com.syriajobs.finder.domain.Job
import com.syriajobs.finder.domain.Taxonomy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import java.io.File
import java.util.concurrent.TimeUnit

interface FeedApi {
    @GET("meta.json") suspend fun meta(): FeedMeta
    @GET("jobs.json") suspend fun jobs(): JobsFeed
    @GET("d/{id}.json") suspend fun detail(@Path("id") id: String): JobDetail
}

sealed interface SyncResult {
    data class Updated(val newIds: List<String>, val total: Int) : SyncResult
    data object Unchanged : SyncResult
    data class Failed(val message: String) : SyncResult
}

class Repository(private val ctx: Context, val taxonomy: Taxonomy) {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val dao = AppDb.get(ctx).dao()
    val settings = SettingsRepo(ctx)

    private val http = OkHttpClient.Builder()
        .cache(Cache(File(ctx.cacheDir, "http"), 20L * 1024 * 1024))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        // always revalidate with the server (cheap 304 when unchanged) so a cached copy never hides new jobs
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("Cache-Control", "no-cache").build()) }
        .build()

    private fun api(base: String): FeedApi = Retrofit.Builder()
        .baseUrl(base)
        .client(http)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build().create(FeedApi::class.java)

    private val apis = listOf(api(BuildConfig.FEED_URL), api(BuildConfig.FEED_MIRROR_URL))

    private suspend fun <T> withFallback(block: suspend (FeedApi) -> T): T {
        var last: Exception? = null
        for (a in apis) {
            try { return block(a) } catch (e: Exception) { last = e }
        }
        throw last ?: IllegalStateException("no feed")
    }

    val jobs: Flow<List<Job>> = dao.observeAll().map { rows ->
        rows.mapNotNull { r -> runCatching { Job.from(json.decodeFromString(FeedJob.serializer(), r.json), taxonomy) }.getOrNull() }
    }.flowOn(Dispatchers.Default)

    val sources: Flow<List<FeedSource>> = dao.observeSources().map { rows ->
        rows.mapNotNull { runCatching { json.decodeFromString(FeedSource.serializer(), it.json) }.getOrNull() }
    }

    suspend fun sync(force: Boolean = false): SyncResult = withContext(Dispatchers.IO) {
        try {
            val meta = withFallback { it.meta() }
            val st = settings.current()
            val haveData = dao.ids().isNotEmpty()
            if (!force && haveData && meta.generatedAt == st.feedTime) {
                settings.markSynced(meta.generatedAt)
                return@withContext SyncResult.Unchanged
            }
            val feed = withFallback { it.jobs() }
            val oldIds = dao.ids().toSet()
            val rows = feed.jobs.map { j ->
                JobEntity(j.id, json.encodeToString(FeedJob.serializer(), j), Job.sortTimeOf(j))
            }
            dao.replaceAll(rows)
            dao.pruneDetails()
            dao.replaceSources(meta.sources.mapIndexed { i, s ->
                SourceEntity(s.id, json.encodeToString(FeedSource.serializer(), s), i)
            })
            settings.markSynced(meta.generatedAt)
            val newIds = if (oldIds.isEmpty()) emptyList() else feed.jobs.map { it.id }.filter { it !in oldIds }
            SyncResult.Updated(newIds, feed.jobs.size)
        } catch (e: Exception) {
            SyncResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Detail from the offline cache first, then the network. */
    suspend fun detail(id: String): JobDetail? = withContext(Dispatchers.IO) {
        dao.detail(id)?.let { return@withContext runCatching { json.decodeFromString(JobDetail.serializer(), it.json) }.getOrNull() }
        try {
            val d = withFallback { it.detail(id) }
            dao.putDetail(DetailEntity(id, json.encodeToString(JobDetail.serializer(), d), System.currentTimeMillis()))
            d
        } catch (e: Exception) {
            null
        }
    }

    suspend fun job(id: String): Job? = withContext(Dispatchers.IO) {
        dao.get(id)?.let { Job.from(json.decodeFromString(FeedJob.serializer(), it.json), taxonomy) }
    }

    suspend fun allJobs(): List<Job> = withContext(Dispatchers.Default) {
        dao.all().mapNotNull { r -> runCatching { Job.from(json.decodeFromString(FeedJob.serializer(), r.json), taxonomy) }.getOrNull() }
    }
}

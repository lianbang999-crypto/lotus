package org.foyue.lotus.feature.listen

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/** At most this much of the phone is kept for what was heard. */
private const val MOST_BYTES = 300L * 1_048_576
/** However full the phone, this much is kept, or the cache would hold nothing worth keeping. */
private const val LEAST_BYTES = 32L * 1_048_576

/**
 * How much is kept for [free] bytes left on the phone when the app starts: a tenth of it, between
 * [LEAST_BYTES] and [MOST_BYTES], so a phone that is nearly full is not filled further by listening.
 */
internal fun listenCacheBytes(free: Long): Long = (free / 10).coerceIn(LEAST_BYTES, MOST_BYTES)

/**
 * How much of a recording [size] bytes long is still to come over the network when [cached] of it is
 * on the phone already; a recording whose size the catalog does not give says nothing of what is left.
 */
internal fun stillToCome(size: Long, cached: Long): Long = if (size <= 0) size else (size - cached).coerceAtLeast(0)

/**
 * What was streamed on 聽, kept on the phone so that winding back, starting a talk again or the same 佛號 another
 * night does not fetch it again over the user's network and foyue.org's. Each recording is kept as it came, by its
 * address, in the app's cache folder, the longest unheard going first once it is full; Android may clear it when the
 * phone needs room, and the app's 清除快取 in the phone's own settings empties it. It is not the user's data: no backup carries it and nothing
 * is counted from it. One cache for the whole run of the app, as two on one folder would refuse each other.
 */
@OptIn(UnstableApi::class)
object ListenCache {
    private var cache: SimpleCache? = null

    @Synchronized
    fun of(context: Context): SimpleCache = cache ?: run {
        val app = context.applicationContext
        val dir = File(app.cacheDir, "listen")
        SimpleCache(dir, LeastRecentlyUsedCacheEvictor(listenCacheBytes(app.cacheDir.usableSpace)), StandaloneDatabaseProvider(app))
            .also { cache = it }
    }

    /** Reads what is kept and fetches the rest; a kept piece that cannot be read is fetched again rather than failing. */
    fun dataSource(context: Context): CacheDataSource.Factory =
        CacheDataSource.Factory()
            .setCache(of(context))
            .setUpstreamDataSourceFactory(DefaultDataSource.Factory(context.applicationContext))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** The bytes of the recording at [url] ([size] long, or 0 when not known) that would still come over the network. */
    fun toCome(context: Context, url: String, size: Long): Long {
        val cache = of(context)
        val length = size.takeIf { it > 0 } ?: ContentMetadata.getContentLength(cache.getContentMetadata(url))
        if (length <= 0) return size
        return stillToCome(length, cache.getCachedBytes(url, 0, length))
    }
}

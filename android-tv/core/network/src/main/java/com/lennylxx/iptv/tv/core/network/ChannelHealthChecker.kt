package com.lennylxx.iptv.tv.core.network

import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ChannelHealthRecord
import com.lennylxx.iptv.tv.core.model.ChannelHealthStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

data class ChannelHealthSummary(
    val total: Int = 0,
    val completed: Int = 0,
    val healthy: Int = 0,
    val suspect: Int = 0,
    val unavailable: Int = 0,
    val unknown: Int = 0,
)

/**
 * Parallel channel health prober (concurrency 4, 8s timeout, 64 KB prefix probe,
 * HLS manifest depth <= 3, rejects HTML/JSON error pages) mirroring `src/services/channel-health.ts`.
 */
@Singleton
class ChannelHealthChecker @Inject constructor(
    private val httpClient: OkHttpClient,
) {
    private val probeClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(AppConfig.ChannelHealth.TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(AppConfig.ChannelHealth.TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    companion object {
        private const val MAX_PROBE_BYTES = 65_536
        private const val MAX_MANIFEST_DEPTH = 3
    }

    suspend fun checkAll(
        channels: List<Channel>,
        existingRecords: Map<String, ChannelHealthRecord>,
        onBatchSaved: suspend (Map<String, ChannelHealthRecord>) -> Unit = {},
        onProgress: (ChannelHealthSummary) -> Unit = {},
    ): Map<String, ChannelHealthRecord> = withContext(Dispatchers.IO) {
        val unique = linkedMapOf<String, Channel>()
        for (ch in channels) {
            unique.putIfAbsent(ChannelIdentity.channelKey(ch), ch)
        }
        val list = unique.values.toList()
        val results = ConcurrentHashMap<String, ChannelHealthRecord>(existingRecords)
        val completed = AtomicInteger(0)
        val semaphore = Semaphore(AppConfig.ChannelHealth.CONCURRENCY)

        coroutineScope {
            list.chunked(AppConfig.ChannelHealth.CONCURRENCY * 2).forEach { chunk ->
                coroutineContext.ensureActive()
                val batchChanged = ConcurrentHashMap<String, ChannelHealthRecord>()
                chunk.map { ch ->
                    async {
                        semaphore.withPermit {
                            coroutineContext.ensureActive()
                            val key = ChannelIdentity.channelKey(ch)
                            val prev = results[key]
                            val started = System.currentTimeMillis()
                            val record = runCatching {
                                probeUrl(ch.url, ChannelIdentity.channelHttpHeaders(ch), depth = 0)
                                val now = System.currentTimeMillis()
                                ChannelHealthRecord(
                                    status = ChannelHealthStatus.HEALTHY,
                                    consecutiveFailures = 0,
                                    lastCheckedAt = now,
                                    lastHealthyAt = now,
                                    latencyMs = (now - started).coerceAtLeast(1L),
                                )
                            }.getOrElse { err ->
                                val failures = (prev?.consecutiveFailures ?: 0) + 1
                                val status = if (failures >= AppConfig.ChannelHealth.FAILURES_UNTIL_UNAVAILABLE) {
                                    ChannelHealthStatus.UNAVAILABLE
                                } else {
                                    ChannelHealthStatus.SUSPECT
                                }
                                ChannelHealthRecord(
                                    status = status,
                                    consecutiveFailures = failures,
                                    lastCheckedAt = System.currentTimeMillis(),
                                    lastHealthyAt = prev?.lastHealthyAt,
                                    error = classifyError(err),
                                )
                            }
                            results[key] = record
                            batchChanged[key] = record
                            val done = completed.incrementAndGet()
                            onProgress(summarize(list, results, done))
                        }
                    }
                }.awaitAll()
                if (batchChanged.isNotEmpty()) {
                    onBatchSaved(HashMap(batchChanged))
                }
            }
        }
        HashMap(results)
    }

    fun summarize(
        channels: List<Channel>,
        records: Map<String, ChannelHealthRecord>,
        completed: Int = channels.size,
    ): ChannelHealthSummary {
        var healthy = 0
        var suspect = 0
        var unavailable = 0
        var unknown = 0
        for (ch in channels) {
            when (records[ChannelIdentity.channelKey(ch)]?.status) {
                ChannelHealthStatus.HEALTHY -> healthy++
                ChannelHealthStatus.SUSPECT -> suspect++
                ChannelHealthStatus.UNAVAILABLE -> unavailable++
                null -> unknown++
            }
        }
        return ChannelHealthSummary(
            total = channels.size,
            completed = completed,
            healthy = healthy,
            suspect = suspect,
            unavailable = unavailable,
            unknown = unknown,
        )
    }

    private fun probeUrl(url: String, headers: Map<String, String>, depth: Int) {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-${MAX_PROBE_BYTES - 1}")
            .get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }

        probeClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("http_${resp.code}")
            val contentType = resp.header("Content-Type")?.lowercase().orEmpty()
            val finalUrl = resp.request.url.toString()
            val stream = resp.body.byteStream()
            val buf = ByteArray(MAX_PROBE_BYTES)
            var total = 0
            while (total < MAX_PROBE_BYTES) {
                val n = stream.read(buf, total, MAX_PROBE_BYTES - total)
                if (n <= 0) break
                total += n
            }
            if (total == 0) throw IOException("empty_response")
            val prefix = String(buf, 0, minOf(total, 4096), StandardCharsets.UTF_8)
                .removePrefix("\uFEFF")
                .trimStart()
            val lower = prefix.take(64).lowercase()
            if ("text/html" in contentType ||
                "application/json" in contentType ||
                lower.startsWith("<!doctype html") ||
                lower.startsWith("<html") ||
                lower.startsWith("{\"")
            ) {
                throw IOException("invalid_content")
            }
            if (prefix.startsWith("<") && !prefix.contains("<MPD", ignoreCase = true)) {
                throw IOException("invalid_content")
            }
            if (!prefix.startsWith("#EXTM3U")) return
            if (depth >= MAX_MANIFEST_DEPTH) throw IOException("manifest_depth")
            val nextUri = prefix.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                ?: throw IOException("empty_manifest")
            val resolved = runCatching { URI(finalUrl).resolve(nextUri).toString() }.getOrElse {
                throw IOException("invalid_url")
            }
            probeUrl(resolved, headers, depth + 1)
        }
    }

    private fun classifyError(err: Throwable): String {
        val msg = err.message?.lowercase().orEmpty()
        return when {
            msg.startsWith("http_") ||
                msg in setOf("empty_response", "invalid_content", "empty_manifest", "manifest_depth", "invalid_url") -> msg
            err is java.net.SocketTimeoutException -> "timeout"
            else -> "network"
        }
    }
}

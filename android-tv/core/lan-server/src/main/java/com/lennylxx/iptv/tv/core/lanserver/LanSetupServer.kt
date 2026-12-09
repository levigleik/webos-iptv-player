package com.lennylxx.iptv.tv.core.lanserver

import android.content.Context
import com.lennylxx.iptv.tv.core.model.ManualEpgSource
import com.lennylxx.iptv.tv.core.model.UploadedPlaylistMeta
import com.lennylxx.iptv.tv.core.parsers.M3uParser
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.options
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.StringReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Embedded Ktor CIO LAN setup & M3U upload server mirroring `bundled-service/src/lan/server.ts`.
 * Serves `setup-page.html`, enforces 4-digit pairing rate limits (5 failures -> 60s lockout),
 * emits live setup actions & uploaded `.m3u` files to the app over coroutines `SharedFlow`.
 */
@Singleton
class LanSetupServer @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val uploadsDir: File = File(context.filesDir, "lan_uploads").apply { mkdirs() }
    private val core = LanSetupServerCore(uploadsDir)

    val sessionInfo: StateFlow<LanServerSessionInfo?> = core.sessionInfo
    val actions: SharedFlow<LanSetupAction> = core.actions
    val uploadEvents: SharedFlow<LanUploadEvent> = core.uploadEvents

    suspend fun start(port: Int = 0): LanServerSessionInfo = core.start(port)
    fun stop() = core.stop()
    fun updateState(state: LanSetupState) = core.updateState(state)
    fun markActionProcessed(id: Long) = core.markActionProcessed(id)
    fun listUploads(): List<UploadedPlaylistMeta> = core.listUploads()
    fun deleteUpload(id: String): Boolean = core.deleteUpload(id)
}

/**
 * Context-free core so JVM unit tests can exercise the real Ktor CIO server directly.
 */
class LanSetupServerCore(
    private val uploadsDir: File,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val random = SecureRandom()
    private val nextActionId = AtomicLong(1L)

    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private var setupToken: String = ""
    private var pairingCode: String = ""
    private val pendingActionIds: MutableSet<Long> = Collections.newSetFromMap(ConcurrentHashMap())
    private val pairingAttempts = ConcurrentHashMap<String, PairingThrottle>()

    @Volatile
    private var currentState: LanSetupState = LanSetupState()

    private val _sessionInfo = MutableStateFlow<LanServerSessionInfo?>(null)
    val sessionInfo: StateFlow<LanServerSessionInfo?> = _sessionInfo.asStateFlow()

    private val _actions = MutableSharedFlow<LanSetupAction>(extraBufferCapacity = 32)
    val actions: SharedFlow<LanSetupAction> = _actions.asSharedFlow()

    private val _uploadEvents = MutableSharedFlow<LanUploadEvent>(extraBufferCapacity = 16)
    val uploadEvents: SharedFlow<LanUploadEvent> = _uploadEvents.asSharedFlow()

    private data class PairingThrottle(val failures: Int, val blockedUntilMs: Long)

    companion object {
        private const val PAIRING_MAX_FAILURES = 5
        private const val PAIRING_LOCK_MS = 60_000L
        private const val MAX_UPLOAD_BYTES = 16 * 1024 * 1024
        private val VALID_UPLOAD_ID = Regex("^[a-zA-Z0-9_-]{4,48}$")
    }

    private val setupHtml: String by lazy {
        javaClass.classLoader?.getResourceAsStream("setup-page.html")
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText() }
            ?: "<!doctype html><html><body><h1>IPTV Device Setup</h1></body></html>"
    }

    suspend fun start(port: Int = 0): LanServerSessionInfo {
        uploadsDir.mkdirs()
        _sessionInfo.value?.let { return it }

        setupToken = ByteArray(6).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        pairingCode = "%04d".format(random.nextInt(10_000))
        pairingAttempts.clear()
        pendingActionIds.clear()

        val embedded = embeddedServer(CIO, port = port, host = "0.0.0.0") {
            routing {
                options("/{...}") {
                    call.addCors()
                    call.respondText("", status = HttpStatusCode.NoContent)
                }

                get("/") {
                    call.addCors()
                    call.respondText(setupHtml, ContentType.Text.Html)
                }
                get("/setup") {
                    call.addCors()
                    call.respondText(setupHtml, ContentType.Text.Html)
                }

                post("/pair") {
                    call.addCors()
                    val client = call.request.origin.remoteAddress
                    val now = System.currentTimeMillis()
                    val current = pairingAttempts[client]
                    if (current != null && current.blockedUntilMs > now) {
                        val retrySecs = ((current.blockedUntilMs - now + 999L) / 1000L).coerceAtLeast(1L)
                        call.respondJson(
                            HttpStatusCode.TooManyRequests,
                            buildJsonObject {
                                put("error", "Too many pairing attempts")
                                put("retryAfter", retrySecs)
                            }.toString(),
                        )
                        return@post
                    }
                    if (current != null && current.blockedUntilMs > 0L) {
                        pairingAttempts.remove(client)
                    }
                    val submitted = runCatching {
                        val body = call.receiveText()
                        (json.parseToJsonElement(body).jsonObject["code"] as? JsonPrimitive)?.content
                    }.getOrNull()
                    if (submitted == null) {
                        call.respondJson(HttpStatusCode.BadRequest, """{"error":"Invalid pairing request"}""")
                        return@post
                    }
                    if (submitted != pairingCode) {
                        val failures = (pairingAttempts[client]?.failures ?: 0) + 1
                        val blockedUntil = if (failures >= PAIRING_MAX_FAILURES) now + PAIRING_LOCK_MS else 0L
                        pairingAttempts[client] = PairingThrottle(failures, blockedUntil)
                        if (blockedUntil > 0L) {
                            call.respondJson(
                                HttpStatusCode.TooManyRequests,
                                buildJsonObject {
                                    put("error", "Too many pairing attempts")
                                    put("retryAfter", PAIRING_LOCK_MS / 1000L)
                                }.toString(),
                            )
                        } else {
                            call.respondJson(HttpStatusCode.Unauthorized, """{"error":"Invalid pairing code"}""")
                        }
                        return@post
                    }
                    pairingAttempts.remove(client)
                    call.respondJson(HttpStatusCode.OK, buildJsonObject { put("token", setupToken) }.toString())
                }

                get("/setup-state") {
                    call.addCors()
                    if (!call.hasValidToken()) {
                        call.respondJson(HttpStatusCode.Forbidden, """{"error":"Invalid setup token"}""")
                        return@get
                    }
                    call.respondJson(HttpStatusCode.OK, json.encodeToString(currentState))
                }

                post("/setup-actions") {
                    call.addCors()
                    if (!call.hasValidToken()) {
                        call.respondJson(HttpStatusCode.Forbidden, """{"error":"Invalid setup token"}""")
                        return@post
                    }
                    val parsed = runCatching {
                        val obj = json.parseToJsonElement(call.receiveText()).jsonObject
                        parseAction(obj)
                    }
                    val action = parsed.getOrElse { err ->
                        call.respondJson(
                            HttpStatusCode.BadRequest,
                            buildJsonObject { put("error", err.message ?: "Invalid setup action") }.toString(),
                        )
                        return@post
                    }
                    pendingActionIds.add(action.id)
                    _actions.emit(action)
                    val typeName = when (action) {
                        is LanSetupAction.AddPlaylist -> "playlist"
                        is LanSetupAction.AddXtream -> "xtream"
                        is LanSetupAction.SetManualEpgSources -> "manual-epg-sources"
                        is LanSetupAction.RemoveSource -> "remove-source"
                        is LanSetupAction.SetSourceEnabled -> "set-source-enabled"
                        is LanSetupAction.UpdateOnlineSubtitles -> "online-subtitles"
                    }
                    call.respondJson(
                        HttpStatusCode.Created,
                        buildJsonObject {
                            put("id", action.id)
                            put("type", typeName)
                        }.toString(),
                    )
                }

                get("/setup-actions/{id}") {
                    call.addCors()
                    if (!call.hasValidToken()) {
                        call.respondJson(HttpStatusCode.Forbidden, """{"error":"Invalid setup token"}""")
                        return@get
                    }
                    val id = call.parameters["id"]?.toLongOrNull() ?: -1L
                    call.respondJson(
                        HttpStatusCode.OK,
                        buildJsonObject {
                            put("id", id)
                            put("pending", id in pendingActionIds)
                        }.toString(),
                    )
                }

                post("/uploads") {
                    call.addCors()
                    if (!call.hasValidToken()) {
                        call.respondJson(HttpStatusCode.Forbidden, """{"error":"Invalid setup token"}""")
                        return@post
                    }
                    val body = runCatching { call.receiveText() }.getOrElse {
                        call.respondJson(HttpStatusCode.BadRequest, """{"error":"Failed to read upload"}""")
                        return@post
                    }
                    if (body.toByteArray(Charsets.UTF_8).size > MAX_UPLOAD_BYTES) {
                        call.respondJson(HttpStatusCode.PayloadTooLarge, """{"error":"Upload too large"}""")
                        return@post
                    }
                    val fileName = call.request.queryParameters["name"]?.trim()?.takeIf { it.isNotEmpty() } ?: "playlist.m3u"
                    val parsed = M3uParser.parse(StringReader(body), sourceUrl = fileName)
                    if (parsed.channels.isEmpty()) {
                        call.respondJson(HttpStatusCode.BadRequest, """{"error":"No channels found in uploaded M3U"}""")
                        return@post
                    }
                    val uploadId = "u_" + ByteArray(6).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
                    val file = File(uploadsDir, "$uploadId.m3u")
                    file.writeText(body, Charsets.UTF_8)
                    val meta = UploadedPlaylistMeta(
                        id = uploadId,
                        name = fileName.removeSuffix(".m3u").removeSuffix(".m3u8").ifBlank { "Uploaded Playlist" },
                        count = parsed.channels.size,
                        uploadedAt = System.currentTimeMillis(),
                        filePath = file.absolutePath,
                    )
                    File(uploadsDir, "$uploadId.json").writeText(json.encodeToString(meta), Charsets.UTF_8)
                    _uploadEvents.emit(LanUploadEvent.Added(meta))
                    call.respondJson(
                        HttpStatusCode.OK,
                        buildJsonObject {
                            put("id", meta.id)
                            put("name", meta.name)
                            put("count", meta.count)
                            put("uploadedAt", meta.uploadedAt)
                        }.toString(),
                    )
                }

                get("/uploads") {
                    call.addCors()
                    val host = call.request.headers[HttpHeaders.Host] ?: "localhost"
                    val base = "http://$host"
                    val arr = buildJsonArray {
                        for (meta in listUploads()) {
                            add(
                                buildJsonObject {
                                    put("id", meta.id)
                                    put("name", meta.name)
                                    put("count", meta.count)
                                    put("uploadedAt", meta.uploadedAt)
                                    put("url", "$base/uploads/${meta.id}.m3u")
                                },
                            )
                        }
                    }
                    call.respondJson(HttpStatusCode.OK, arr.toString())
                }

                get("/uploads/{file}") {
                    call.addCors()
                    val raw = call.parameters["file"]?.removeSuffix(".m3u").orEmpty()
                    if (!VALID_UPLOAD_ID.matches(raw)) {
                        call.respondJson(HttpStatusCode.BadRequest, """{"error":"Invalid upload id"}""")
                        return@get
                    }
                    val f = File(uploadsDir, "$raw.m3u")
                    if (!f.exists()) {
                        call.respondJson(HttpStatusCode.NotFound, """{"error":"Upload not found"}""")
                        return@get
                    }
                    call.respondText(f.readText(Charsets.UTF_8), ContentType.parse("audio/x-mpegurl"))
                }

                delete("/uploads/{id}") {
                    call.addCors()
                    if (!call.hasValidToken()) {
                        call.respondJson(HttpStatusCode.Forbidden, """{"error":"Invalid setup token"}""")
                        return@delete
                    }
                    val id = call.parameters["id"].orEmpty()
                    if (!VALID_UPLOAD_ID.matches(id)) {
                        call.respondJson(HttpStatusCode.BadRequest, """{"error":"Invalid upload id"}""")
                        return@delete
                    }
                    val deleted = deleteUpload(id)
                    if (deleted) {
                        _uploadEvents.emit(LanUploadEvent.Deleted(id))
                        call.respondJson(HttpStatusCode.OK, buildJsonObject { put("deleted", true); put("id", id) }.toString())
                    } else {
                        call.respondJson(HttpStatusCode.NotFound, """{"error":"Upload not found"}""")
                    }
                }
            }
        }
        embedded.start(wait = false)
        server = embedded
        val boundPort = embedded.engine.resolvedConnectors().firstOrNull()?.port ?: port
        val ip = discoverLanIp()
        val info = LanServerSessionInfo(
            ip = ip,
            port = boundPort,
            setupUrl = "http://$ip:$boundPort/setup?token=$setupToken",
            manualUrl = "http://$ip:$boundPort",
            pairingCode = pairingCode,
            token = setupToken,
        )
        _sessionInfo.value = info
        return info
    }

    fun stop() {
        runCatching { server?.stop(gracePeriodMillis = 200L, timeoutMillis = 500L) }
        server = null
        _sessionInfo.value = null
    }

    fun updateState(state: LanSetupState) {
        currentState = state
    }

    fun markActionProcessed(id: Long) {
        pendingActionIds.remove(id)
    }

    fun listUploads(): List<UploadedPlaylistMeta> {
        val files = uploadsDir.listFiles { f -> f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { metaFile ->
            runCatching { json.decodeFromString<UploadedPlaylistMeta>(metaFile.readText(Charsets.UTF_8)) }.getOrNull()
        }.sortedByDescending { it.uploadedAt }
    }

    fun deleteUpload(id: String): Boolean {
        if (!VALID_UPLOAD_ID.matches(id)) return false
        val m3u = File(uploadsDir, "$id.m3u")
        val meta = File(uploadsDir, "$id.json")
        val removed = m3u.delete() or meta.delete()
        return removed
    }

    private fun ApplicationCall.hasValidToken(): Boolean =
        request.queryParameters["token"] == setupToken && setupToken.isNotEmpty()

    private fun ApplicationCall.addCors() {
        response.header(HttpHeaders.AccessControlAllowOrigin, "*")
        response.header(HttpHeaders.AccessControlAllowMethods, "GET, POST, PUT, DELETE, OPTIONS")
        response.header(HttpHeaders.AccessControlAllowHeaders, "Content-Type")
    }

    private suspend fun ApplicationCall.respondJson(status: HttpStatusCode, body: String) {
        respondText(body, ContentType.Application.Json, status)
    }

    private fun parseAction(obj: JsonObject): LanSetupAction {
        val id = nextActionId.getAndIncrement()
        return when (obj.str("type")) {
            "playlist" -> {
                val url = requireHttpUrl(obj.str("url"), "playlist URL")
                val name = obj.str("name")?.take(120).orEmpty()
                LanSetupAction.AddPlaylist(id, name, url)
            }
            "xtream" -> {
                val url = requireHttpUrl(obj.str("serverUrl"), "server URL")
                val user = requireNonBlank(obj.str("username"), "username")
                val pass = requireNonBlank(obj.rawStr("password"), "password")
                LanSetupAction.AddXtream(id, url, user, pass)
            }
            "manual-epg-sources" -> {
                val arr = obj["sources"] as? JsonArray ?: error("Invalid program guide sources")
                val seen = mutableSetOf<String>()
                val sources = arr.map { el ->
                    val item = el as? JsonObject ?: error("Invalid EPG source item")
                    val url = requireHttpUrl(item.str("url"), "program guide URL")
                    if (!seen.add(url)) error("Duplicate program guide source URL")
                    val pIds = (item["playlistIds"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.trim() }.orEmpty()
                    ManualEpgSource(url = url, playlistIds = pIds)
                }
                LanSetupAction.SetManualEpgSources(id, sources)
            }
            "remove-source" -> {
                LanSetupAction.RemoveSource(id, requireNonBlank(obj.str("sourceId"), "source id"))
            }
            "set-source-enabled" -> {
                val enabled = (obj["enabled"] as? JsonPrimitive)?.booleanOrNull ?: error("Invalid source enabled state")
                LanSetupAction.SetSourceEnabled(id, requireNonBlank(obj.str("sourceId"), "source id"), enabled)
            }
            "online-subtitles" -> {
                val prefLang = obj.str("preferredLanguage").orEmpty()
                val subdl = if ("subdlApiKey" in obj) obj.str("subdlApiKey").orEmpty() else null
                val assrt = if ("assrtApiKey" in obj) obj.str("assrtApiKey").orEmpty() else null
                val osEl = obj["opensubtitles"]
                val clearOs = osEl is JsonNull
                val osObj = osEl as? JsonObject
                LanSetupAction.UpdateOnlineSubtitles(
                    id = id,
                    preferredLanguage = prefLang,
                    subdlApiKey = subdl,
                    assrtApiKey = assrt,
                    clearOpenSubtitles = clearOs,
                    openSubtitlesApiKey = if (osObj != null && "apiKey" in osObj) osObj.str("apiKey").orEmpty() else null,
                    openSubtitlesUsername = if (osObj != null && "username" in osObj) osObj.str("username").orEmpty() else null,
                    openSubtitlesPassword = if (osObj != null && "password" in osObj) osObj.rawStr("password").orEmpty() else null,
                )
            }
            else -> error("Invalid setup action type")
        }
    }

    private fun requireHttpUrl(raw: String?, field: String): String {
        val s = raw?.trim().orEmpty()
        if (!s.startsWith("http://", ignoreCase = true) && !s.startsWith("https://", ignoreCase = true)) {
            error("Invalid $field")
        }
        return s
    }

    private fun requireNonBlank(raw: String?, field: String): String =
        raw?.takeIf { it.isNotBlank() } ?: error("Invalid $field")

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it != "null" }

    private fun JsonObject.rawStr(key: String): String? =
        (this[key] as? JsonPrimitive)?.content?.takeIf { it != "null" }

    private fun discoverLanIp(): String {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            var fallback: String? = null
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (addr.isSiteLocalAddress) return@runCatching host
                        if (fallback == null) fallback = host
                    }
                }
            }
            fallback ?: "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }
}

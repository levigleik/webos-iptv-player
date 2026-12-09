package com.lennylxx.iptv.tv.core.lanserver

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LanSetupServerTest {
    private lateinit var tempDir: File
    private lateinit var server: LanSetupServerCore
    private val http = OkHttpClient()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    @Before
    fun setup() {
        tempDir = Files.createTempDirectory("lan-server-test").toFile()
        server = LanSetupServerCore(tempDir)
    }

    @After
    fun teardown() {
        server.stop()
        tempDir.deleteRecursively()
    }

    @Test
    fun `serves setup page, enforces pairing rate-limit, receives actions, and handles M3U uploads`() = runBlocking {
        val info = server.start(port = 0)
        val base = "http://127.0.0.1:${info.port}"

        // 1. Setup page HTML served
        http.newCall(Request.Builder().url("$base/setup").get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertTrue(resp.body.string().contains("<html", ignoreCase = true))
        }

        // 2. Wrong pairing code 5 times triggers 429 lockout
        repeat(4) {
            http.newCall(
                Request.Builder().url("$base/pair")
                    .post("""{"code":"9999"}""".takeIf { info.pairingCode != "9999" }?.toRequestBody(jsonType)
                        ?: """{"code":"0000"}""".toRequestBody(jsonType))
                    .build(),
            ).execute().use { resp ->
                assertEquals(401, resp.code)
            }
        }
        val wrongCode = if (info.pairingCode == "9999") "0000" else "9999"
        http.newCall(
            Request.Builder().url("$base/pair").post("""{"code":"$wrongCode"}""".toRequestBody(jsonType)).build(),
        ).execute().use { resp ->
            assertEquals(429, resp.code)
        }

        // 3. Token-protected setup-state & setup-actions work
        server.updateState(
            LanSetupState(
                playlists = listOf(LanPlaylistSummary("p1", "List 1", "http://host/list.m3u")),
            ),
        )
        http.newCall(Request.Builder().url("$base/setup-state?token=${info.token}").get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertTrue(resp.body.string().contains("List 1"))
        }

        val actionDeferred = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5000L) { server.actions.first() } }
        http.newCall(
            Request.Builder()
                .url("$base/setup-actions?token=${info.token}")
                .post("""{"type":"playlist","name":"Phone List","url":"http://host/phone.m3u"}""".toRequestBody(jsonType))
                .build(),
        ).execute().use { resp ->
            assertEquals(201, resp.code)
        }
        val received = actionDeferred.await() as LanSetupAction.AddPlaylist
        assertEquals("Phone List", received.name)
        assertEquals("http://host/phone.m3u", received.url)

        // 4. Upload M3U, list it, download it, delete it
        val m3u = "#EXTM3U\n#EXTINF:-1 tvg-id=\"ch1\",Alpha\nhttp://host/a\n"
        val uploadDeferred = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5000L) { server.uploadEvents.first() } }
        http.newCall(
            Request.Builder()
                .url("$base/uploads?token=${info.token}&name=home.m3u")
                .post(m3u.toRequestBody("text/plain".toMediaType()))
                .build(),
        ).execute().use { resp ->
            assertEquals(200, resp.code)
        }
        val added = uploadDeferred.await() as LanUploadEvent.Added
        assertEquals(1, added.meta.count)
        assertEquals(1, server.listUploads().size)

        http.newCall(Request.Builder().url("$base/uploads/${added.meta.id}.m3u").get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertTrue(resp.body.string().contains("Alpha"))
        }

        http.newCall(Request.Builder().url("$base/uploads/${added.meta.id}?token=${info.token}").delete().build()).execute().use { resp ->
            assertEquals(200, resp.code)
        }
        assertTrue(server.listUploads().isEmpty())

        // 5. QR code matrix generation succeeds
        val qr = QrCodeGenerator.encodeMatrix(info.setupUrl, sizePx = 128)
        assertTrue(qr.size >= 128)
        assertTrue(qr.modules.any { it })
    }
}

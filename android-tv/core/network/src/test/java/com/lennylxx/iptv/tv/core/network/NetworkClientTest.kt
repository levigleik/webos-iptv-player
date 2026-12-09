package com.lennylxx.iptv.tv.core.network

import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.XtreamCredentials
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NetworkClientTest {

    private lateinit var server: MockWebServer
    private lateinit var httpClient: OkHttpClient
    private lateinit var xtreamClient: XtreamClient
    private lateinit var playlistLoader: PlaylistLoader

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        httpClient = OkHttpClient()
        xtreamClient = XtreamClient(httpClient)
        playlistLoader = PlaylistLoader(httpClient, xtreamClient)
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun `xtream client fetches account info and streams whole VOD catalog in one request`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "user_info": {"status": "Active", "exp_date": "1893456000", "active_cons": "0", "max_connections": "2", "allowed_output_formats": ["ts", "m3u8"]},
                  "server_info": {"timestamp_now": 1700000000, "timezone": "UTC"}
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """
                [
                  {"stream_id": 100, "name": "Movie One", "category_id": "1", "container_extension": "mp4"},
                  {"stream_id": 101, "name": "Movie Two", "category_id": "2", "container_extension": "mkv"}
                ]
                """.trimIndent(),
            ),
        )

        val baseUrl = server.url("").toString().trimEnd('/')
        val creds = XtreamCredentials(username = "u1", password = "p1")
        val info = xtreamClient.fetchAccountInfo(baseUrl, creds)
        assertEquals("Active", info.status)
        assertEquals(2, info.maxConnections)
        assertTrue("m3u8" in info.allowedOutputFormats)

        val collected = mutableListOf<String>()
        val count = xtreamClient.streamWholeVodCatalog("acc1", baseUrl, creds) { batch ->
            collected.addAll(batch.map { it.name })
        }
        assertEquals(2, count)
        assertEquals(listOf("Movie One", "Movie Two"), collected)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `playlist loader fetches and deduplicates overlapping playlists`() = runTest {
        val m3uA = """
            #EXTM3U url-tvg="http://host/guide.xml"
            #EXTINF:-1 tvg-id="ch1",Alpha
            http://host/a
            #EXTINF:-1 tvg-id="ch2",Bravo
            http://host/b
        """.trimIndent()
        val m3uB = """
            #EXTM3U
            #EXTINF:-1 tvg-id="ch1",Alpha
            http://host/a
            #EXTINF:-1 tvg-id="ch3",Charlie
            http://host/c
        """.trimIndent()
        server.enqueue(MockResponse().setBody(m3uA))
        server.enqueue(MockResponse().setBody(m3uB))

        val res = playlistLoader.loadAll(
            listOf(
                PlaylistEntry("p1", "List 1", server.url("/p1.m3u").toString(), PlaylistSourceType.URL),
                PlaylistEntry("p2", "List 2", server.url("/p2.m3u").toString(), PlaylistSourceType.URL),
            ),
        )
        assertTrue(res.errors.isEmpty())
        assertEquals(3, res.channels.size)
        assertEquals(listOf("p1", "p2"), res.channels[0].playlistIds)
        assertEquals(listOf("http://host/guide.xml"), res.discoveredEpgUrlsByPlaylist["p1"])
    }

    @Test
    fun `xtream client parses vod info and series seasons with episodes`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "info": {
                    "plot": "Hero saves town",
                    "genre": "Action",
                    "rating": "7.3",
                    "releasedate": "2024-05-01",
                    "duration_secs": 5400,
                    "tmdb_id": "555",
                    "backdrop_path": ["http://host/bg.jpg"],
                    "subtitles": [{"label": "Sub 1", "language": "l1", "url": "http://host/sub1.srt"}]
                  }
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "info": {"plot": "Series plot", "releaseDate": "2023-01-01", "rating_5based": "3.8"},
                  "episodes": {
                    "1": [
                      {"id": "10", "episode_num": 1, "title": "Ep One", "container_extension": "mp4"},
                      {"id": "11", "episode_num": 2, "title": "Ep Two", "container_extension": "mkv"}
                    ]
                  }
                }
                """.trimIndent(),
            ),
        )

        val baseUrl = server.url("").toString().trimEnd('/')
        val creds = XtreamCredentials("u1", "p1")
        val vodInfo = xtreamClient.fetchVodInfo(baseUrl, creds, "100")
        assertEquals("Hero saves town", vodInfo.plot)
        assertEquals("7.3", vodInfo.rating)
        assertEquals("555", vodInfo.tmdbId)
        assertEquals(1, vodInfo.subtitles.size)

        val seriesInfo = xtreamClient.fetchSeriesInfo(baseUrl, creds, "200")
        assertEquals("7.6", seriesInfo.rating)
        assertEquals(listOf(1), seriesInfo.seasons)
        assertEquals(2, seriesInfo.episodesBySeason[1]?.size)
    }

    @Test
    fun `tmdb client supports v4 bearer token, strict title matching, and cast parsing`() = runTest {
        val tmdb = TmdbClient(httpClient).apply {
            apiBaseOverride = server.url("").toString().trimEnd('/')
        }
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "results": [
                    {"id": 1, "title": "Wrong Movie", "release_date": "2023-01-01", "vote_count": 900, "adult": false},
                    {"id": 2, "title": "Alpha Quest", "release_date": "2023-06-01", "vote_count": 200, "adult": false}
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "overview": "Localized overview",
                  "imdb_id": "tt0001234",
                  "credits": {"cast": [{"id": 7, "name": "Actor One", "character": "Hero", "profile_path": "/a1.jpg", "order": 0}]},
                  "recommendations": {"results": [{"id": 99, "title": "Alpha Quest 2", "original_title": "Alpha Quest 2", "release_date": "2025-01-01", "vote_average": 8.0, "vote_count": 500}]}
                }
                """.trimIndent(),
            ),
        )

        val res = tmdb.fetchMovieDetails(
            apiKey = "eyJhbGciOiJIUzI1NiJ9.mocktoken",
            tmdbId = null,
            imdbId = null,
            title = "Alpha Quest (2023) 4K",
            year = 2023,
            language = "pt-BR",
        )
        assertEquals("2", res?.tmdbId)
        assertEquals("Localized overview", res?.overview)
        assertEquals("tt0001234", res?.imdbId)
        assertEquals(1, res?.cast?.size)
        assertEquals("https://image.tmdb.org/t/p/w185/a1.jpg", res?.cast?.first()?.photo)

        val firstReq = server.takeRequest()
        assertEquals("Bearer eyJhbGciOiJIUzI1NiJ9.mocktoken", firstReq.getHeader("Authorization"))
        assertTrue(firstReq.path!!.contains("language=pt-BR"))
    }

    @Test
    fun `approximate movie match cannot be used for a synopsis or IMDb rating even when cached`() = runTest {
        val tmdb = TmdbClient(httpClient).apply {
            apiBaseOverride = server.url("").toString().trimEnd('/')
        }
        server.enqueue(MockResponse().setBody(
            """{"results":[{"id":20,"title":"Movie A","release_date":"2023-01-01"}]}""",
        ))
        server.enqueue(MockResponse().setBody("""{"overview":"Movie plot","imdb_id":"tt0001234"}"""))
        val nearby = tmdb.fetchMovieDetails("key", null, null, "Movie A", 2024)
        assertEquals("20", nearby?.tmdbId)
        assertEquals("", nearby?.overview)
        assertEquals(null, nearby?.imdbId)

        val verified = tmdb.fetchMovieDetails("key", "20", null, "Movie A", 2023)
        assertEquals("Movie plot", verified?.overview)
        assertEquals("tt0001234", verified?.imdbId)
    }

    @Test
    fun `tmdb series requests localized overview and IMDb ID for the matching year`() = runTest {
        val tmdb = TmdbClient(httpClient).apply {
            apiBaseOverride = server.url("").toString().trimEnd('/')
        }
        server.enqueue(MockResponse().setBody(
            """{"results":[{"id":10,"name":"Show A","first_air_date":"2001-01-01"},{"id":20,"name":"Show A","first_air_date":"2023-01-01"}]}""",
        ))
        server.enqueue(MockResponse().setBody(
            """{"overview":"A heroína saiu.","external_ids":{"imdb_id":"tt0001234"}}""",
        ))

        val result = tmdb.fetchSeriesDetails("key", null, "Show A", 2023, "pt-BR", includeImdbId = true)

        assertEquals("A heroína saiu.", result?.overview)
        assertEquals("tt0001234", result?.imdbId)
        assertEquals("/search/tv", server.takeRequest().requestUrl?.encodedPath)
        val details = server.takeRequest().requestUrl
        assertEquals("/tv/20", details?.encodedPath)
        assertEquals("pt-BR", details?.queryParameter("language"))
        assertEquals("external_ids", details?.queryParameter("append_to_response"))
    }

    @Test
    fun `online subtitle client searches subdl and extracts zip download`() = runTest {
        val client = OnlineSubtitleClient(httpClient).apply {
            subdlSearchBase = server.url("/subdl/search").toString()
            subdlDownloadBase = server.url("/subdl/dl").toString()
            assrtBase = server.url("/assrt").toString()
        }
        val zipBytes = java.io.ByteArrayOutputStream().apply {
            java.util.zip.ZipOutputStream(this).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("alpha.srt"))
                zos.write("1\n00:00:01,000 --> 00:00:03,000\nHello Subtitle\n".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()

        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse = when {
                request.path!!.startsWith("/subdl/search") -> MockResponse().setBody(
                    """{"subtitles":[{"name":"alpha.srt","url":"/file1.zip","language":"BR_PT","release_name":"Alpha.2024","hi":false}]}""",
                )
                request.path!!.startsWith("/subdl/dl/file1.zip") -> MockResponse().setBody(okio.Buffer().write(zipBytes))
                else -> MockResponse().setBody("""{"status":0,"sub":{"subs":[]}}""")
            }
        }

        val cfg = com.lennylxx.iptv.tv.core.model.OnlineSubtitleConfig(
            preferredLanguage = "pt-BR",
            onlyPreferredLanguage = true,
            subdlApiKey = "k1",
        )
        val results = client.search(com.lennylxx.iptv.tv.core.model.SubtitleQuery(title = "Alpha", year = 2024), cfg)
        assertEquals(1, results.size)
        val downloaded = client.download(results.first(), cfg)
        assertTrue(downloaded.text.contains("Hello Subtitle"))
    }

    @Test
    fun `online subtitle client searches opensubtitles with api key only, ignores zero tmdb id, and falls back to title`() = runTest {
        val client = OnlineSubtitleClient(httpClient).apply {
            openSubsBase = server.url("/os").toString()
            assrtBase = server.url("/assrt").toString()
        }
        val paths = mutableListOf<String>()
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                paths.add(p)
                return when {
                    p.startsWith("/os/subtitles") && p.contains("tmdb_id=999") ->
                        MockResponse().setBody("""{"data":[]}""")
                    p.startsWith("/os/subtitles") && p.contains("query=Alpha") ->
                        MockResponse().setBody(
                            """{"data":[{"attributes":{"language":"pt-br","release":"Alpha.Rel","download_count":15,"hearing_impaired":false,"files":[{"file_id":42,"file_name":"alpha.srt"}]}}]}""",
                        )
                    p == "/os/download" ->
                        MockResponse().setBody("""{"link":"${server.url("/dl/alpha.srt")}"}""")
                    p == "/dl/alpha.srt" ->
                        MockResponse().setBody("1\n00:00:01,000 --> 00:00:03,000\nTest Line\n")
                    else -> MockResponse().setBody("""{"status":0,"sub":{"subs":[]}}""")
                }
            }
        }
        val cfg = com.lennylxx.iptv.tv.core.model.OnlineSubtitleConfig(
            preferredLanguage = "pt-BR",
            onlyPreferredLanguage = true,
            opensubtitlesApiKey = "ak1",
        )
        // tmdbId = "999" returns 0 results -> falls back to query=Alpha
        val results = client.search(
            com.lennylxx.iptv.tv.core.model.SubtitleQuery(title = "Alpha", tmdbId = "999"),
            cfg,
        )
        assertEquals(1, results.size)
        assertEquals("42", results.first().id)
        assertTrue(paths.any { it.contains("tmdb_id=999") })
        assertTrue(paths.any { it.contains("query=Alpha") })

        val sub = client.download(results.first(), cfg)
        assertTrue(sub.text.contains("Test Line"))
    }

    @Test
    fun `channel health checker classifies valid stream vs HTML error page`() = runTest {
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse = when (request.path) {
                "/ok.ts" -> MockResponse().setResponseCode(200).setBody("TSDATA_PAYLOAD")
                "/bad.ts" -> MockResponse().setResponseCode(200).addHeader("Content-Type", "text/html").setBody("<html>Error</html>")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val checker = ChannelHealthChecker(httpClient)
        val chOk = com.lennylxx.iptv.tv.core.model.Channel(id = "c1", name = "Alpha", url = server.url("/ok.ts").toString())
        val chBad = com.lennylxx.iptv.tv.core.model.Channel(id = "c2", name = "Bravo", url = server.url("/bad.ts").toString())

        val pass1 = checker.checkAll(listOf(chOk, chBad), emptyMap())
        assertEquals(com.lennylxx.iptv.tv.core.model.ChannelHealthStatus.HEALTHY, pass1[com.lennylxx.iptv.tv.core.domain.ChannelIdentity.channelKey(chOk)]?.status)
        assertEquals(com.lennylxx.iptv.tv.core.model.ChannelHealthStatus.SUSPECT, pass1[com.lennylxx.iptv.tv.core.domain.ChannelIdentity.channelKey(chBad)]?.status)

        val pass2 = checker.checkAll(listOf(chBad), pass1)
        assertEquals(com.lennylxx.iptv.tv.core.model.ChannelHealthStatus.UNAVAILABLE, pass2[com.lennylxx.iptv.tv.core.domain.ChannelIdentity.channelKey(chBad)]?.status)
    }
}

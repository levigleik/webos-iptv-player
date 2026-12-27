package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.Episode
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SeriesInfo
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.model.VodQueueItem
import com.lennylxx.iptv.tv.core.model.XtreamCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Phase3And4DomainTest {

    @Test
    fun `lost accents repairs damaged provider genre names`() {
        assertEquals("Ação, Ficção científica", LostAccents.repairGenres("A??o, Fic??o cient?fica"))
        assertEquals("Drama / Comédia", LostAccents.repairGenres("Drama / Com?dia"))
        assertEquals("Action", LostAccents.repairGenres("Action"))
    }

    @Test
    fun `localized synopsis replaces damaged text and preserves regular question marks`() {
        val repaired = "A heroína tomou uma decisão."
        assertEquals(repaired, LostAccents.overview("A hero?na tomou uma decis?o.", repaired))
        assertEquals(repaired, LostAccents.overview("“A hero?na tomou uma decis?o.”", repaired))
        assertEquals("Who left? They did.", LostAccents.overview("Who left? They did.", repaired))
        assertEquals("A hero?na saiu.", LostAccents.overview("A hero?na saiu.", null))
    }

    @Test
    fun `TMDB honors the device locale and bare language preferences`() {
        assertEquals("pt-BR", RelatedTitles.tmdbLanguage("system", "pt-BR"))
        assertEquals("uk", RelatedTitles.tmdbLanguage("uk", "pt-BR"))
        assertEquals("en-US", RelatedTitles.tmdbLanguage("en", "pt-BR"))
    }

    @Test
    fun `seek preview resolver supports explicit template, flussonic, and nimble`() {
        val explicit = SeekPreviewResolver.resolveThumbnailUrl(
            streamUrl = "http://host/ch1/index.m3u8",
            catchupType = "",
            explicitTemplate = "http://host/thumbs/{utc}_{width}.jpg",
            targetUtcSecs = 1700000017L,
            widthPx = 320,
        )
        // Snapped to 10-second step
        assertEquals("http://host/thumbs/1700000010_320.jpg", explicit)

        val flussonic = SeekPreviewResolver.resolveThumbnailUrl(
            streamUrl = "http://host/ch1/timeshift_abs-1700000000.m3u8?token=abc",
            catchupType = "flussonic",
            explicitTemplate = null,
            targetUtcSecs = 1700000025L,
        )
        assertEquals("http://host/ch1/1700000020-preview.jpg?token=abc", flussonic)

        val nimble = SeekPreviewResolver.resolveThumbnailUrl(
            streamUrl = "http://host/ch1/playlist_dvr.m3u8",
            catchupType = "",
            explicitTemplate = null,
            targetUtcSecs = 1700000039L,
        )
        assertEquals("http://host/ch1/dvr_thumbnail_1700000030.jpg", nimble)

        val none = SeekPreviewResolver.resolveThumbnailUrl(
            streamUrl = "http://host/live/ch1.ts",
            catchupType = "",
            explicitTemplate = null,
            targetUtcSecs = 1700000000L,
        )
        assertNull(none)
    }

    @Test
    fun `related titles matches TMDB picks by tmdbId and cleaned title against catalog`() {
        val catalog = listOf(
            VodItem("acc1", "1", "Alpha Movie (2024)", year = 2024, tmdbId = "100"),
            VodItem("acc1", "2", "Bravo Sequel 4K [HDR]", year = 2023, tmdbId = "200"),
            VodItem("acc1", "3", "Charlie Story (2022)", year = 2022),
        )
        val picks = listOf(
            RelatedTitles.RelatedPick(200, "Bravo Sequel", "Bravo Sequel", 2023, 3.8),
            RelatedTitles.RelatedPick(999, "Charlie Story", "Charlie Story", 2022, 2.5),
            RelatedTitles.RelatedPick(888, "Missing Film", "Missing Film", 2021, 4.0),
        )
        val matched = RelatedTitles.matchCatalog("1", picks, catalog)
        assertEquals(listOf("2", "3"), matched.map { it.streamId })
    }

    @Test
    fun `vod queue builder splits previous and next episodes across seasons`() {
        val series = SeriesItem("acc1", "s1", "Show Alpha", poster = "http://host/s.jpg")
        val ep1 = Episode("e1", "Pilot", season = 1, episode = 1, containerExtension = "mp4")
        val ep2 = Episode("e2", "Part Two", season = 1, episode = 2, containerExtension = "mkv")
        val ep3 = Episode("e3", "Season 2 Premiere", season = 2, episode = 1, containerExtension = "mp4")
        val info = SeriesInfo(
            seasons = listOf(1, 2),
            episodesBySeason = mapOf(1 to listOf(ep1, ep2), 2 to listOf(ep3)),
        )
        val (prev, next) = VodQueueBuilder.buildEpisodeQueue(
            accountId = "acc1",
            baseUrl = "http://host:8080",
            creds = XtreamCredentials("u1", "p1"),
            series = series,
            info = info,
            currentEpisode = ep2,
        )
        assertEquals(listOf("e1"), prev.map { it.itemId })
        assertEquals(listOf("e3"), next.map { it.itemId })
        assertEquals("http://host:8080/series/u1/p1/e3.mp4", next[0].url)
    }

    // Resuming from Continue Watching headed the episode with its code only:
    // the saved entry has no title, so the item is rebuilt from the series info.
    @Test
    fun `an episode item carries its bare title and code`() {
        val series = SeriesItem("acc1", "s1", "Show Alpha")
        val ep = Episode("e2", "Part Two", season = 1, episode = 2, containerExtension = "mkv")
        val item = VodQueueBuilder.episodeItem("acc1", "http://host:8080", XtreamCredentials("u1", "p1"), series, SeriesInfo(seasons = listOf(1)), ep)
        assertEquals("Part Two", item.episodeTitle)
        assertEquals(1, item.searchMeta?.season)
        assertEquals(2, item.searchMeta?.episode)
        assertEquals("Show Alpha", item.watchlistOwner?.name)
    }

    @Test
    fun `an episode's credits finish it and place the series on the next one`() {
        fun ep(id: String) = VodQueueItem(url = "http://host/$id.mkv", title = "Show Alpha", poster = "", accountId = "acc1", itemId = id, kind = ResumeKind.EPISODE)
        val (e1, e2, e3) = listOf(ep("e1"), ep("e2"), ep("e3"))

        assertEquals(false, EpisodeCredits.offersNext(ResumeKind.EPISODE, 1754.0, 1800.0))
        assertEquals(true, EpisodeCredits.offersNext(ResumeKind.EPISODE, 1755.0, 1800.0))
        assertEquals(true, EpisodeCredits.isFinished(ResumeKind.EPISODE, 1755.0, 1800.0))
        // A movie keeps its own finish point, and a short or unknown length offers nothing.
        assertEquals(false, EpisodeCredits.offersNext(ResumeKind.VOD, 1790.0, 1800.0))
        assertEquals(false, EpisodeCredits.isFinished(ResumeKind.VOD, 1755.0, 1800.0))
        assertEquals(true, EpisodeCredits.isFinished(ResumeKind.VOD, 1770.0, 1800.0))
        assertEquals(false, EpisodeCredits.offersNext(ResumeKind.EPISODE, 80.0, 90.0))
        assertEquals(false, EpisodeCredits.isFinished(ResumeKind.EPISODE, 0.0, 0.0))

        // A save while the credits play on, or CH-, must not finish the episode.
        assertEquals(EpisodeCredits.Outcome.KEEP, EpisodeCredits.outcome(ResumeKind.EPISODE, 1760.0, 1800.0, leaving = false))
        assertEquals(EpisodeCredits.Outcome.FINISH, EpisodeCredits.outcome(ResumeKind.EPISODE, 1760.0, 1800.0, leaving = true))
        assertEquals(EpisodeCredits.Outcome.SAVE, EpisodeCredits.outcome(ResumeKind.EPISODE, 600.0, 1800.0, leaving = true))

        assertEquals("e2", EpisodeCredits.nextAfter(e1, emptyList(), listOf(e2, e3))?.itemId)
        // The queues already moved to e2 while the player still reports e1.
        assertEquals(null, EpisodeCredits.nextAfter(e1, listOf(e1), listOf(e3)))
        assertEquals(null, EpisodeCredits.nextAfter(e3, listOf(e1, e2), emptyList()))

        val fresh = EpisodeCredits.nextPlace(e2, null, 5L)
        assertEquals(listOf("e2", "mkv", 0.0, 5L), listOf(fresh.itemId, fresh.ext, fresh.positionSecs, fresh.updatedAt))
        assertEquals(300.0, EpisodeCredits.nextPlace(e2, fresh.copy(positionSecs = 300.0), 6L).positionSecs, 0.0)
    }

    @Test
    fun `catchup url supports xtream timeshift, correction on now, dollar variables, and retention window`() {
        val creds = XtreamCredentials("u1", "p1")
        val xtUrl = CatchupUrlBuilder.buildUrl(
            CatchupUrlBuilder.Request(
                liveUrl = "http://host:8080/live/u1/p1/99.ts",
                type = "xtream",
                source = "",
                startSecs = 1700000000L,
                endSecs = 1700003600L,
                nowSecs = 1700007200L,
                xtreamBaseUrl = "http://host:8080",
                xtreamCredentials = creds,
                xtreamStreamId = "99",
                xtreamOutput = "ts",
            ),
        )
        assertEquals("http://host:8080/timeshift/u1/p1/60/2023-11-14:22-13/99.ts", xtUrl)

        val shifted = CatchupUrlBuilder.buildUrl(
            CatchupUrlBuilder.Request(
                liveUrl = "http://host/live/ch1.m3u8",
                type = "default",
                source = "http://host/archive?s=\${start}&l=\${lutc}",
                startSecs = 1700000000L,
                endSecs = 1700003600L,
                nowSecs = 1700007200L,
                correctionHours = 1.0,
            ),
        )
        // correctionHours shifts start AND now/lutc equally
        assertEquals("http://host/archive?s=1700003600&l=1700010800", shifted)

        val chWithRetention = com.lennylxx.iptv.tv.core.model.Channel(
            id = "ch1", name = "Alpha", url = "http://host/live/ch1.m3u8",
            catchup = "shift", catchupDays = 3,
        )
        val nowMs = 1_700_000_000_000L
        assertEquals(true, CatchupUrlBuilder.isProgrammePlayable(chWithRetention, nowMs - 86_400_000L, nowMs - 82_800_000L, null, nowMs))
        assertEquals(false, CatchupUrlBuilder.isProgrammePlayable(chWithRetention, nowMs - 5 * 86_400_000L, nowMs - 5 * 86_400_000L + 3_600_000L, null, nowMs))
    }

    @Test
    fun `related titles falls back to local franchise and category scoring without TMDB`() {
        val target = VodItem("acc1", "1", "Alpha Quest (2022)", categoryId = "10", year = 2022, genre = "Action, Sci-Fi", rating = "8.0")
        val catalog = listOf(
            target,
            VodItem("acc1", "2", "Alpha Quest 2 (2024)", categoryId = "10", year = 2024, genre = "Action", rating = "8.5"),
            VodItem("acc1", "3", "Bravo Drama (2021)", categoryId = "20", year = 2021, genre = "Drama", rating = "9.0"),
            VodItem("acc1", "4", "Charlie Action (2023)", categoryId = "10", year = 2023, genre = "Action, Sci-Fi", rating = "7.0"),
        )
        val matched = RelatedTitles.matchCatalog("1", emptyList(), catalog, limit = 10, target = target)
        assertEquals(listOf("2", "4"), matched.map { it.streamId })
    }

    @Test
    fun `seek preview resolver parses HLS image stream and tiles`() {
        val master = """
            #EXTM3U
            #EXT-X-IMAGE-STREAM-INF:BANDWIDTH=10000,RESOLUTION=160x90,URI="thumbs_low.m3u8"
            #EXT-X-IMAGE-STREAM-INF:BANDWIDTH=20000,RESOLUTION=320x180,URI="thumbs_med.m3u8"
        """.trimIndent()
        assertEquals(
            "http://host/live/thumbs_med.m3u8",
            SeekPreviewResolver.pickHlsImageStream(master, "http://host/live/master.m3u8", targetWidth = 320),
        )
        val imgPlaylist = """
            #EXTM3U
            #EXT-X-IMAGES-ONLY
            #EXTINF:20.0,
            #EXT-X-TILES:RESOLUTION=320x180,LAYOUT=2x2,DURATION=5.0
            sprite0.jpg
        """.trimIndent()
        val segs = SeekPreviewResolver.parseHlsImagePlaylist(imgPlaylist, "http://host/live/thumbs_med.m3u8")
        assertEquals(1, segs.size)
        assertEquals("http://host/live/sprite0.jpg", segs[0].url)
        assertEquals(2, segs[0].tiles?.cols)
    }

    // CH+/CH− only showed the OSD on an episode; webOS steps to the neighbor.
    @Test
    fun `stepping episodes moves through the previous and upcoming queues`() {
        fun ep(id: String) = com.lennylxx.iptv.tv.core.model.VodQueueItem(
            url = "http://host/$id", title = "Show", accountId = "acc1", itemId = id,
            kind = com.lennylxx.iptv.tv.core.model.ResumeKind.EPISODE,
        )
        val e1 = ep("e1"); val e2 = ep("e2"); val e3 = ep("e3")
        val next = VodQueueBuilder.stepEpisode(e2, listOf(e1), listOf(e3), 1)!!
        assertEquals("e3", next.target.itemId)
        assertEquals(listOf("e1", "e2"), next.previous.map { it.itemId })
        assertEquals(emptyList<String>(), next.upcoming.map { it.itemId })
        val back = VodQueueBuilder.stepEpisode(e2, listOf(e1), listOf(e3), -1)!!
        assertEquals("e1", back.target.itemId)
        assertEquals(listOf("e2", "e3"), back.upcoming.map { it.itemId })
        assertNull(VodQueueBuilder.stepEpisode(e1, emptyList(), listOf(e2), -1))
        assertNull(VodQueueBuilder.stepEpisode(e2.copy(kind = com.lennylxx.iptv.tv.core.model.ResumeKind.VOD), listOf(e1), listOf(e3), 1))
    }
}

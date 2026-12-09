package com.lennylxx.iptv.tv.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lennylxx.iptv.tv.core.database.cache.CacheDatabase
import com.lennylxx.iptv.tv.core.database.cache.CatalogSearchSql
import com.lennylxx.iptv.tv.core.database.user.UserDataDatabase
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.model.CatalogMark
import com.lennylxx.iptv.tv.core.model.CatalogMarkKind
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ParsedEpg
import com.lennylxx.iptv.tv.core.model.Programme
import com.lennylxx.iptv.tv.core.model.Reminder
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.model.WatchlistEntry
import com.lennylxx.iptv.tv.core.model.WatchlistKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class IptvDataRepositoryTest {

    private lateinit var userDb: UserDataDatabase
    private lateinit var cacheDb: CacheDatabase
    private lateinit var repo: IptvDataRepository

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        userDb = Room.inMemoryDatabaseBuilder(ctx, UserDataDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        cacheDb = Room.inMemoryDatabaseBuilder(ctx, CacheDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = IptvDataRepository(userDb.userDataDao(), cacheDb.cacheDao())
    }

    @After
    fun teardown() {
        userDb.close()
        cacheDb.close()
    }

    // Joined, the FTS match re-ran for every row of the account: 30 s for "b" over 57k movies.
    @Test
    fun `catalog searches run the full-text match once`() = runTest {
        repo.insertVodBatch((1..50).map { VodItem("acc1", "$it", "Movie $it", categoryId = "1") })
        repo.insertSeriesBatch((1..50).map { SeriesItem("acc1", "$it", "Show $it", categoryId = "1") })
        val db = cacheDb.openHelper.writableDatabase
        for ((sql, args) in listOf(
            CatalogSearchSql.VOD to arrayOf<Any>("m*", "acc1", 0, 200),
            CatalogSearchSql.SERIES to arrayOf<Any>("s*", "acc1", 0, 200),
            CatalogSearchSql.CHANNELS to arrayOf<Any>("a*", 0, 200),
        )) {
            val bound = sql.replace(Regex(":\\w+"), "?")
            val plan = buildString {
                db.query("EXPLAIN QUERY PLAN $bound", args).use { c ->
                    while (c.moveToNext()) appendLine(c.getString(c.getColumnIndexOrThrow("detail")))
                }
            }
            assertTrue(plan, plan.contains("SUBQUERY"))
        }
        assertEquals(50, repo.searchVod("acc1", "movie", hideArabic = false).size)
        assertEquals(50, repo.searchSeries("acc1", "show", hideArabic = false).size)
    }

    @Test
    fun `clearing disposable caches preserves favorites and live channels`() = runTest {
        val ch1 = Channel(id = "ch1", name = "Alpha Café", group = "Group 1", url = "http://host/a")
        val ch2 = Channel(id = "ch2", name = "قناة أخبار", group = "Group 1", url = "http://host/b")
        val k1 = ChannelIdentity.channelKey(ch1)

        repo.toggleFavorite(k1, isCurrentlyFavorite = false)
        repo.replaceCachedChannels(listOf(ch1, ch2))
        repo.insertVodBatch(listOf(VodItem("acc1", "10", "Movie Alpha", categoryId = "1")))

        // FTS matches accent-folded query and respects Hide Arabic
        val foundAccent = repo.searchChannels("cafe", hideArabic = true)
        assertEquals(1, foundAccent.size)
        assertEquals("Alpha Café", foundAccent[0].name)

        val visibleNoArabic = repo.observeCachedChannels(hideArabic = true).first()
        assertEquals(1, visibleNoArabic.size)

        repo.clearDisposableCachesOnly()

        assertTrue(k1 in repo.observeFavoriteKeys().first())
        assertEquals(2, repo.observeCachedChannels(hideArabic = false).first().size)
        assertTrue(repo.searchVod("acc1", "alpha", hideArabic = false).isEmpty())
    }

    @Test
    fun `stores and queries EPG, reminders, resume, watchlist, marks, and series FTS`() = runTest {
        repo.replaceEpgForSource(
            "http://host/epg.xml",
            ParsedEpg(
                channels = emptyMap(),
                programmes = mapOf("ch1" to listOf(Programme(1000L, 5000L, "Evening News"))),
            ),
        )
        assertEquals(1, repo.getEpgForChannel("ch1", 0L, 10_000L).size)
        assertEquals(1, repo.searchEpgProgrammes("News", 0L).size)

        repo.saveReminder(Reminder("k1", "Alpha", title = "Evening News", startMs = 2000L, stopMs = 5000L))
        assertEquals(1, repo.observeReminders().first().size)

        repo.saveResume(ResumeEntry("acc1", ResumeKind.VOD, "m1", "Movie Alpha", positionSecs = 120.0, durationSecs = 3600.0, updatedAt = 100L))
        assertEquals(120.0, repo.getResume("acc1", ResumeKind.VOD, "m1")!!.positionSecs, 0.01)

        repo.upsertWatchlist(WatchlistEntry("acc1", WatchlistKind.VOD, "m1", "Movie Alpha", addedAt = 100L))
        assertEquals(1, repo.observeWatchlist("acc1", WatchlistKind.VOD).first().size)

        repo.saveCatalogMark(CatalogMark("acc1", CatalogMarkKind.VOD, "m1", watched = true, hidden = false, updatedAt = 100L))
        assertTrue(repo.observeCatalogMarks("acc1").first().first().watched)

        repo.insertSeriesBatch(
            listOf(
                SeriesItem("acc1", "s1", "Show Café"),
                SeriesItem("acc1", "s2", "مسلسل عربي"),
            ),
        )
        assertEquals(1, repo.searchSeries("acc1", "cafe", hideArabic = true).size)
        assertEquals(1, repo.observeSeriesItems("acc1", hideArabic = true).first().size)
    }

    @Test
    fun `unicode FTS search, EPG aliases, subtitle offset, health, and low-RAM category counts work`() = runTest {
        repo.replaceCachedChannels(
            listOf(
                Channel(id = "ch1", name = "Новости HD", group = "News", url = "http://host/n1"),
                Channel(id = "ch2", name = "Alpha Sports", group = "Sports", url = "http://host/s1"),
            ),
        )
        // Regression test: non-Latin Unicode FTS tokens must not be stripped
        val cyrillicHits = repo.searchChannels("Новост", hideArabic = false)
        assertEquals(1, cyrillicHits.size)
        assertEquals("Новости HD", cyrillicHits[0].name)

        // EPG aliases and TZ offset preserved
        repo.replaceEpgForSource(
            "http://host/epg.xml",
            ParsedEpg(
                channels = mapOf("xml-ch1" to com.lennylxx.iptv.tv.core.model.EpgChannel("Alpha HD", aliases = listOf("Alpha Sports"))),
                programmes = mapOf("xml-ch1" to listOf(Programme(1000L, 5000L, "Big Match"))),
                tzOffsetMinutes = -180,
            ),
        )
        val rich = repo.getEpgWindowRich(0L, 10_000L)
        assertEquals("xml-ch1", rich.aliasToEpgId["alpha sports"])
        assertEquals(-180, rich.feedTzOffsetBySource["http://host/epg.xml"])

        // Subtitle offset & picked online sub persisted
        repo.saveSubtitleOffsetSecs("vod:1", -1.25)
        assertEquals(-1.25, repo.getSubtitleOffsetSecs("vod:1"), 0.001)
        val picked = com.lennylxx.iptv.tv.core.model.PickedOnlineSub(
            com.lennylxx.iptv.tv.core.model.SubtitleProviderId.SUBDL,
            "/sub/1.zip",
            "Track 1",
            "l1",
            com.lennylxx.iptv.tv.core.model.SubtitleFormat.SRT,
        )
        repo.savePickedOnlineSub("vod:1", picked)
        assertEquals(picked, repo.getPickedOnlineSub("vod:1"))

        // Low-RAM category counts
        repo.insertVodBatch(
            listOf(
                VodItem("acc1", "1", "M1", categoryId = "c1"),
                VodItem("acc1", "2", "M2", categoryId = "c1"),
                VodItem("acc1", "3", "M3", categoryId = "c2"),
            ),
        )
        val counts = repo.getVodCategoryCounts("acc1", hideArabic = false)
        assertEquals(2, counts["c1"])
        assertEquals(1, counts["c2"])
    }
}

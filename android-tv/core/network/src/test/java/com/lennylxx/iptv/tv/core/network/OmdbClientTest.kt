package com.lennylxx.iptv.tv.core.network

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OmdbClientTest {
    @Test
    fun looksUpByIdIncludingLeadingZeros() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(
                """{"Response":"True","Type":"movie","imdbID":"tt0001234","imdbRating":"7.4"}""",
            ))
            val client = OmdbClient(OkHttpClient(), server.url("/"))

            assertEquals("7.4", client.rating("key", "1234", "", 0, "movie"))
            val url = server.takeRequest().requestUrl!!
            assertEquals("tt0001234", url.queryParameter("i"))
            assertNull(url.queryParameter("t"))
        }
    }

    @Test
    fun verifiesSeriesTitleYearAndType() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(
                """{"Response":"True","Type":"series","Title":"Show A","Year":"2020–2024","imdbRating":"8.0"}""",
            ))
            server.enqueue(MockResponse().setBody(
                """{"Response":"True","Type":"series","Title":"Show A","Year":"2019–2024","imdbRating":"8.0"}""",
            ))
            val client = OmdbClient(OkHttpClient(), server.url("/"))

            assertEquals("8.0", client.rating("key", null, "Show A", 2020, "series"))
            val url = server.takeRequest().requestUrl!!
            assertEquals("Show A", url.queryParameter("t"))
            assertEquals("2020", url.queryParameter("y"))
            assertEquals("series", url.queryParameter("type"))
            assertNull(client.rating("key", null, "Show A", 2020, "series"))
        }
    }

    @Test
    fun missingKeyAndInvalidKeyLeaveRatingAbsent() = runTest {
        MockWebServer().use { server ->
            val client = OmdbClient(OkHttpClient(), server.url("/"))
            assertNull(client.rating("", "tt0001234", "", 0, "movie"))
            assertEquals(0, server.requestCount)

            server.enqueue(MockResponse().setResponseCode(401).setBody(
                """{"Response":"False","Error":"Invalid API key!"}""",
            ))
            assertNull(client.rating("key", "tt0001234", "", 0, "movie"))
        }
    }
}

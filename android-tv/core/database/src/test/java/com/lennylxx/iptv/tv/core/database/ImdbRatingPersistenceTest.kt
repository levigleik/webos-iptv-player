package com.lennylxx.iptv.tv.core.database

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lennylxx.iptv.tv.core.database.prefs.PreferencesStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ImdbRatingPersistenceTest {
    @Test
    fun keepsRatingsAcrossStoreInstancesWithoutMixingAccountsOrMediaTypes() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context)
        val movie = Triple("movie", "a1", "1")
        val series = Triple("series", "a1", "1")
        val otherAccount = Triple("movie", "a2", "1")
        try {
            store.saveImdbRating(movie, "6.6")
            store.saveImdbRating(series, "8.1")
            store.saveImdbRating(otherAccount, "7.0")
            store.saveImdbRating(movie, "6.7")
            assertEquals(
                mapOf(movie to "6.7", series to "8.1", otherAccount to "7.0"),
                PreferencesStore(context).imdbRatings.first(),
            )
        } finally {
            store.clearAll()
        }
    }
}

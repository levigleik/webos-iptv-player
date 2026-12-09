package com.lennylxx.iptv.tv.core.database.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lennylxx.iptv.tv.core.database.BuildConfig
import com.lennylxx.iptv.tv.core.model.AppPreferences
import com.lennylxx.iptv.tv.core.model.ChannelCustomization
import com.lennylxx.iptv.tv.core.model.LastChannel
import com.lennylxx.iptv.tv.core.model.ParentalControlConfig
import com.lennylxx.iptv.tv.core.model.ParentalPinThrottle
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import javax.inject.Inject
import javax.inject.Singleton

private val Context.iptvDataStore: DataStore<Preferences> by preferencesDataStore(name = "iptv_preferences")

@Singleton
class PreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val keyAppPrefs = stringPreferencesKey("app_preferences_json")
    private val keyLastChannel = stringPreferencesKey("last_channel_json")
    private val keyChannelCustomization = stringPreferencesKey("channel_customization_json")
    private val keyParentalControl = stringPreferencesKey("parental_control_json")
    @Serializable
    private data class CachedRating(val type: String, val accountId: String, val itemId: String, val score: String) {
        fun id() = Triple(type, accountId, itemId)
    }

    private val keyImdbRatings = stringPreferencesKey("imdb_ratings_json")

    private fun readImdbRatings(raw: String?): List<CachedRating> =
        raw?.let { runCatching { json.decodeFromString<List<CachedRating>>(it) }.getOrNull() }.orEmpty()

    val imdbRatings: Flow<Map<Triple<String, String, String>, String>> =
        context.iptvDataStore.data.map { prefs ->
            readImdbRatings(prefs[keyImdbRatings]).associate { it.id() to it.score }
        }

    suspend fun saveImdbRating(id: Triple<String, String, String>, score: String) {
        context.iptvDataStore.edit { prefs ->
            val ratings = readImdbRatings(prefs[keyImdbRatings]).filterNot { it.id() == id }.takeLast(1023)
            prefs[keyImdbRatings] = json.encodeToString(ratings + CachedRating(id.first, id.second, id.third, score))
        }
    }

    private val keyParentalThrottle = stringPreferencesKey("parental_throttle_json")

    private val subtitleDefaults = mapOf(
        "subdlApiKey" to JsonPrimitive(BuildConfig.SUBDL_API_KEY),
        "assrtApiKey" to JsonPrimitive(BuildConfig.ASSRT_API_KEY),
        "opensubtitlesApiKey" to JsonPrimitive(BuildConfig.OPENSUBTITLES_API_KEY),
    )
    private val omdbDefault = JsonPrimitive(BuildConfig.OMDB_API_KEY)

    private fun readStoredPreferences(raw: String?): JsonObject =
        raw?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            ?: JsonObject(emptyMap())

    private fun decodePreferences(saved: JsonObject): AppPreferences {
        val subtitlePrefs = saved["onlineSubtitleConfig"] as? JsonObject
        val withDefaults = JsonObject(
            mapOf("omdbApiKey" to omdbDefault) + saved +
                ("onlineSubtitleConfig" to JsonObject(subtitleDefaults + subtitlePrefs.orEmpty())),
        )
        return runCatching { json.decodeFromString<AppPreferences>(withDefaults.toString()) }
            .getOrDefault(AppPreferences())
    }

    val preferences: Flow<AppPreferences> = context.iptvDataStore.data.map { prefs ->
        decodePreferences(readStoredPreferences(prefs[keyAppPrefs]))
    }

    val channelCustomization: Flow<ChannelCustomization> = context.iptvDataStore.data.map { prefs ->
        val raw = prefs[keyChannelCustomization]
        if (raw.isNullOrBlank()) {
            ChannelCustomization()
        } else {
            runCatching { json.decodeFromString<ChannelCustomization>(raw) }.getOrDefault(ChannelCustomization())
        }
    }

    val parentalControl: Flow<ParentalControlConfig> = context.iptvDataStore.data.map { prefs ->
        val raw = prefs[keyParentalControl]
        if (raw.isNullOrBlank()) {
            ParentalControlConfig()
        } else {
            runCatching { json.decodeFromString<ParentalControlConfig>(raw) }.getOrDefault(ParentalControlConfig())
        }
    }

    val parentalThrottle: Flow<ParentalPinThrottle> = context.iptvDataStore.data.map { prefs ->
        val raw = prefs[keyParentalThrottle]
        if (raw.isNullOrBlank()) {
            ParentalPinThrottle()
        } else {
            runCatching { json.decodeFromString<ParentalPinThrottle>(raw) }.getOrDefault(ParentalPinThrottle())
        }
    }

    suspend fun getPreferences(): AppPreferences = preferences.first()

    suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        context.iptvDataStore.edit { prefs ->
            val saved = readStoredPreferences(prefs[keyAppPrefs])
            val next = json.encodeToJsonElement(transform(decodePreferences(saved))).jsonObject.toMutableMap()
            if ("omdbApiKey" !in saved && next["omdbApiKey"] == omdbDefault) next.remove("omdbApiKey")
            val savedSubtitles = (saved["onlineSubtitleConfig"] as? JsonObject).orEmpty()
            val nextSubtitles = next.getValue("onlineSubtitleConfig").jsonObject.filter { (name, value) ->
                name in savedSubtitles || subtitleDefaults[name] != value
            }
            next["onlineSubtitleConfig"] = JsonObject(nextSubtitles)
            prefs[keyAppPrefs] = JsonObject(next).toString()
        }
    }

    suspend fun getLastChannel(): LastChannel? {
        val raw = context.iptvDataStore.data.first()[keyLastChannel] ?: return null
        return runCatching { json.decodeFromString<LastChannel>(raw) }.getOrNull()
    }

    suspend fun setLastChannel(last: LastChannel) {
        context.iptvDataStore.edit { prefs ->
            prefs[keyLastChannel] = json.encodeToString(last)
        }
    }

    suspend fun getChannelCustomization(): ChannelCustomization = channelCustomization.first()

    suspend fun setChannelCustomization(customization: ChannelCustomization) {
        context.iptvDataStore.edit { prefs ->
            prefs[keyChannelCustomization] = json.encodeToString(customization)
        }
    }

    suspend fun getParentalControl(): ParentalControlConfig = parentalControl.first()

    suspend fun setParentalControl(config: ParentalControlConfig) {
        context.iptvDataStore.edit { prefs ->
            prefs[keyParentalControl] = json.encodeToString(config)
        }
    }

    suspend fun getParentalThrottle(): ParentalPinThrottle = parentalThrottle.first()

    suspend fun setParentalThrottle(throttle: ParentalPinThrottle) {
        context.iptvDataStore.edit { prefs ->
            prefs[keyParentalThrottle] = json.encodeToString(throttle)
        }
    }

    suspend fun clearAll() {
        context.iptvDataStore.edit { it.clear() }
    }
}

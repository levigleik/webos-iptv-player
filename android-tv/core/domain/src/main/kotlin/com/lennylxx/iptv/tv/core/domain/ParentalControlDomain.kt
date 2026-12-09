package com.lennylxx.iptv.tv.core.domain

import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.ParentalConcealMode
import com.lennylxx.iptv.tv.core.model.ParentalControlConfig
import com.lennylxx.iptv.tv.core.model.ParentalPinRecord
import com.lennylxx.iptv.tv.core.model.ParentalPinThrottle
import com.lennylxx.iptv.tv.core.model.ParentalRuleValue
import com.lennylxx.iptv.tv.core.model.ParentalUnlockDuration
import com.lennylxx.iptv.tv.core.model.PlaylistEntry
import com.lennylxx.iptv.tv.core.model.PlaylistSourceType
import com.lennylxx.iptv.tv.core.model.ResumeEntry
import com.lennylxx.iptv.tv.core.model.ResumeKind
import com.lennylxx.iptv.tv.core.model.SeriesItem
import com.lennylxx.iptv.tv.core.model.VodItem
import com.lennylxx.iptv.tv.core.model.VodQueueItem
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Salted SHA-256 4-digit PIN derivation & constant-time verification
 * mirroring `src/services/parental-pin.ts`.
 */
@OptIn(ExperimentalEncodingApi::class)
object ParentalPinCrypto {
    private val PIN_REGEX = Regex("^\\d{${AppConfig.PARENTAL_PIN_LENGTH}}$")
    private val random = SecureRandom()

    fun isValidPin(pin: String): Boolean = PIN_REGEX.matches(pin)

    fun createPin(pin: String): ParentalPinRecord {
        require(isValidPin(pin)) { "PIN must contain exactly ${AppConfig.PARENTAL_PIN_LENGTH} digits" }
        val salt = ByteArray(16).also { random.nextBytes(it) }
        return ParentalPinRecord(
            algorithm = "sha256",
            salt = Base64.encode(salt),
            digest = Base64.encode(derive(pin, salt)),
        )
    }

    fun verifyPin(pin: String, record: ParentalPinRecord): Boolean {
        if (!isValidPin(pin)) return false
        if (record.algorithm != "sha256") return false
        return runCatching {
            val salt = Base64.decode(record.salt)
            val expected = Base64.decode(record.digest)
            val actual = derive(pin, salt)
            constantTimeEquals(actual, expected)
        }.getOrDefault(false)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(pin.toByteArray(Charsets.UTF_8))
        return md.digest()
    }

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        var diff = a.size xor b.size
        val len = maxOf(a.size, b.size)
        for (i in 0 until len) {
            val ba = if (i < a.size) a[i].toInt() else 0
            val bb = if (i < b.size) b[i].toInt() else 0
            diff = diff or (ba xor bb)
        }
        return diff == 0
    }
}

enum class ParentalSourceKind(val id: String) {
    LIVE("live"),
    VOD("vod"),
    SERIES("series"),
}

enum class ParentalLockState {
    LOCKED,
    UNLOCKED,
}

sealed interface ParentalParentTarget {
    val sourceKind: ParentalSourceKind
    val sourceId: String
    fun targetKey(): String
    fun sourceKey(): String = ParentalControlEngine.sourceKey(sourceKind, sourceId)

    data class LiveGroup(val playlistId: String, val groupKey: String) : ParentalParentTarget {
        override val sourceKind: ParentalSourceKind = ParentalSourceKind.LIVE
        override val sourceId: String = playlistId
        override fun targetKey(): String = "live-group|${enc(playlistId)}|${enc(groupKey)}"
    }

    data class VodCategory(val accountId: String, val categoryId: String) : ParentalParentTarget {
        override val sourceKind: ParentalSourceKind = ParentalSourceKind.VOD
        override val sourceId: String = accountId
        override fun targetKey(): String = "vod-category|${enc(accountId)}|${enc(categoryId)}"
    }

    data class SeriesCategory(val accountId: String, val categoryId: String) : ParentalParentTarget {
        override val sourceKind: ParentalSourceKind = ParentalSourceKind.SERIES
        override val sourceId: String = accountId
        override fun targetKey(): String = "series-category|${enc(accountId)}|${enc(categoryId)}"
    }
}

sealed interface ParentalItemTarget {
    fun targetKey(): String

    data class LiveChannel(val channelKey: String) : ParentalItemTarget {
        override fun targetKey(): String = "live-channel|${enc(channelKey)}"
    }

    data class VodItemTarget(val accountId: String, val itemId: String) : ParentalItemTarget {
        override fun targetKey(): String = "vod-item|${enc(accountId)}|${enc(itemId)}"
    }

    data class SeriesItemTarget(val accountId: String, val itemId: String) : ParentalItemTarget {
        override fun targetKey(): String = "series-item|${enc(accountId)}|${enc(itemId)}"
    }
}

data class ParentalAccessRequest(
    val target: ParentalItemTarget,
    val parents: List<ParentalParentTarget>,
    val label: String = "",
)

data class ParentalAccessDecision(
    val allowed: Boolean,
    val concealed: Boolean = false,
    val reason: String? = null,
)

data class PinAttemptOutcome(
    val accepted: Boolean,
    val nextThrottle: ParentalPinThrottle,
    val blockedForMs: Long,
)

private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

/**
 * Pure parental-control rule evaluation, throttle escalation, adult-group suggestion,
 * and source approval/re-lock engine mirroring `src/services/parental-control.ts`.
 */
object ParentalControlEngine {
    private val ADULT_KEYWORDS = Regex(
        """(?i)(?:\b(?:adult|adulto|adultos|xxx|18\+|porn|erotic|erotico|sex|hentai|nsfw|playboy|hustler|brazzers|redlight|penthouse|dorcel|venus|vivid|priv[eé]|onlyfans|for\s+adults)\b|18\+)""",
    )

    fun sourceKey(kind: ParentalSourceKind, id: String): String = "${kind.id}|${enc(id)}"

    fun isSuggestedAdultGroup(groupName: String): Boolean =
        ADULT_KEYWORDS.containsMatchIn(TextSearch.foldSearchText(groupName)) || ADULT_KEYWORDS.containsMatchIn(groupName)

    fun repairConfig(config: ParentalControlConfig, currentPlaylists: List<PlaylistEntry>): ParentalControlConfig {
        var next = config
        if (!next.enabled && next.pin != null) {
            next = next.copy(pin = null)
        }
        // Hidden content cannot use 'once' duration because unlocking leaves nothing visible to open.
        if (next.concealMode == ParentalConcealMode.HIDE_LOCKED && next.unlockDuration == ParentalUnlockDuration.ONCE) {
            next = next.copy(unlockDuration = ParentalUnlockDuration.FIVE_MINUTES)
        }
        val validSources = buildSet {
            for (p in currentPlaylists) {
                add(sourceKey(ParentalSourceKind.LIVE, p.id))
                if (p.source == PlaylistSourceType.XTREAM) {
                    add(sourceKey(ParentalSourceKind.VOD, p.id))
                    add(sourceKey(ParentalSourceKind.SERIES, p.id))
                }
            }
        }
        if (validSources.isNotEmpty() && next.approvedSources.isNotEmpty()) {
            next = next.copy(approvedSources = next.approvedSources.filter { it in validSources })
        }
        return next
    }

    fun allSourceKeys(playlists: List<PlaylistEntry>): List<String> = buildList {
        for (p in playlists) {
            add(sourceKey(ParentalSourceKind.LIVE, p.id))
            if (p.source == PlaylistSourceType.XTREAM) {
                add(sourceKey(ParentalSourceKind.VOD, p.id))
                add(sourceKey(ParentalSourceKind.SERIES, p.id))
            }
        }
    }

    fun isEnabled(config: ParentalControlConfig): Boolean = config.enabled && config.pin != null

    fun isConcealing(config: ParentalControlConfig, sessionUnlocked: Boolean, revealAll: Boolean = false): Boolean =
        isEnabled(config) &&
            config.concealMode == ParentalConcealMode.HIDE_LOCKED &&
            !revealAll &&
            !sessionUnlocked

    fun groupLocked(config: ParentalControlConfig, target: ParentalParentTarget): Boolean {
        val approved = target.sourceKey() in config.approvedSources
        return !approved || config.groupRules[target.targetKey()] == ParentalRuleValue.PROTECT
    }

    fun ruleDecision(config: ParentalControlConfig, request: ParentalAccessRequest): ParentalAccessDecision {
        val itemRule = config.itemRules[request.target.targetKey()]
        if (itemRule == ParentalRuleValue.ALLOW) return ParentalAccessDecision(allowed = true)
        val parentLocked = request.parents.any { parent ->
            val emptyCatalogCat = when (parent) {
                is ParentalParentTarget.VodCategory -> parent.categoryId.isBlank()
                is ParentalParentTarget.SeriesCategory -> parent.categoryId.isBlank()
                is ParentalParentTarget.LiveGroup -> false
            }
            if (emptyCatalogCat) protectsAnyCatalogItem(config, parent) else groupLocked(config, parent)
        }
        if (itemRule == ParentalRuleValue.PROTECT || parentLocked) {
            return ParentalAccessDecision(
                allowed = false,
                concealed = config.concealMode == ParentalConcealMode.HIDE_LOCKED,
                reason = if (itemRule == ParentalRuleValue.PROTECT) "item" else "parent",
            )
        }
        return ParentalAccessDecision(allowed = true)
    }

    fun decision(
        config: ParentalControlConfig,
        request: ParentalAccessRequest,
        sessionUnlocked: Boolean,
    ): ParentalAccessDecision {
        if (!isEnabled(config) || sessionUnlocked) return ParentalAccessDecision(allowed = true)
        return ruleDecision(config, request)
    }

    fun lockState(
        config: ParentalControlConfig,
        request: ParentalAccessRequest,
        sessionUnlocked: Boolean,
    ): ParentalLockState? {
        if (!isEnabled(config)) return null
        if (ruleDecision(config, request).allowed) return null
        return if (sessionUnlocked) ParentalLockState.UNLOCKED else ParentalLockState.LOCKED
    }

    fun isConcealed(
        config: ParentalControlConfig,
        request: ParentalAccessRequest,
        sessionUnlocked: Boolean,
        revealAll: Boolean = false,
    ): Boolean {
        if (!isConcealing(config, sessionUnlocked, revealAll)) return false
        val d = ruleDecision(config, request)
        return !d.allowed && d.concealed
    }

    fun adoptSource(
        config: ParentalControlConfig,
        kind: ParentalSourceKind,
        sourceId: String,
        groups: List<ParentalParentTarget>,
    ): ParentalControlConfig {
        val key = sourceKey(kind, sourceId)
        if (key in config.approvedSources) return config
        val nextRules = LinkedHashMap(config.groupRules)
        for (g in groups) {
            nextRules[g.targetKey()] = ParentalRuleValue.PROTECT
        }
        return config.copy(
            groupRules = nextRules,
            approvedSources = (config.approvedSources + key).distinct(),
        )
    }

    /**
     * Revokes approval for any source whose URL, type, Xtream username, or upload revision changed.
     */
    fun reviewChangedSources(
        config: ParentalControlConfig,
        previous: List<PlaylistEntry>,
        next: List<PlaylistEntry>,
    ): ParentalControlConfig {
        if (!isEnabled(config)) return config
        val prevById = previous.associateBy { it.id }
        val revoked = mutableSetOf<String>()
        for (entry in next) {
            val before = prevById[entry.id] ?: continue
            val changed = when {
                before.source != entry.source -> true
                entry.source == PlaylistSourceType.UPLOAD -> before.revision != null && before.revision != entry.revision
                before.url != entry.url -> true
                before.xtream?.username != entry.xtream?.username -> true
                else -> false
            }
            if (changed) {
                revoked.add(sourceKey(ParentalSourceKind.LIVE, entry.id))
                revoked.add(sourceKey(ParentalSourceKind.VOD, entry.id))
                revoked.add(sourceKey(ParentalSourceKind.SERIES, entry.id))
            }
        }
        if (revoked.isEmpty()) return config
        return config.copy(approvedSources = config.approvedSources.filterNot { it in revoked })
    }

    /**
     * Verifies a submitted PIN against [record] and updates [throttle] with exponential backoff
     * after [AppConfig.PARENTAL_PIN_MAX_FAILURES] wrong attempts (30s -> 60s -> 2m -> ... -> 15m cap).
     */
    fun verifyWithThrottle(
        pin: String,
        record: ParentalPinRecord,
        throttle: ParentalPinThrottle,
        nowMs: Long = System.currentTimeMillis(),
    ): PinAttemptOutcome {
        if (throttle.blockedUntil > nowMs) {
            return PinAttemptOutcome(
                accepted = false,
                nextThrottle = throttle,
                blockedForMs = throttle.blockedUntil - nowMs,
            )
        }
        val activeThrottle = if (throttle.blockedUntil > 0L) {
            throttle.copy(failures = 0, blockedUntil = 0L)
        } else {
            throttle
        }

        if (ParentalPinCrypto.verifyPin(pin, record)) {
            return PinAttemptOutcome(
                accepted = true,
                nextThrottle = ParentalPinThrottle(),
                blockedForMs = 0L,
            )
        }

        val failures = activeThrottle.failures + 1
        return if (failures >= AppConfig.PARENTAL_PIN_MAX_FAILURES) {
            val lockouts = activeThrottle.lockouts + 1
            val shift = (lockouts - 1).coerceAtMost(10)
            val delayMs = (AppConfig.PARENTAL_PIN_RETRY_DELAY_MS shl shift)
                .coerceAtMost(AppConfig.PARENTAL_PIN_MAX_RETRY_DELAY_MS)
            PinAttemptOutcome(
                accepted = false,
                nextThrottle = ParentalPinThrottle(failures = 0, lockouts = lockouts, blockedUntil = nowMs + delayMs),
                blockedForMs = delayMs,
            )
        } else {
            PinAttemptOutcome(
                accepted = false,
                nextThrottle = activeThrottle.copy(failures = failures),
                blockedForMs = 0L,
            )
        }
    }

    fun unlockExpiryMs(duration: ParentalUnlockDuration, nowMs: Long = System.currentTimeMillis()): Long = when (duration) {
        ParentalUnlockDuration.ONCE -> 0L
        ParentalUnlockDuration.FIVE_MINUTES -> nowMs + 5L * 60_000L
        ParentalUnlockDuration.FIFTEEN_MINUTES -> nowMs + 15L * 60_000L
        ParentalUnlockDuration.UNTIL_BACKGROUNDED -> Long.MAX_VALUE
    }

    fun liveRequest(channel: Channel): ParentalAccessRequest {
        val gKey = channel.groupKey ?: channel.sourceGroup ?: channel.group
        val parents = channel.playlistIds.map { pid -> ParentalParentTarget.LiveGroup(pid, gKey) }
        return ParentalAccessRequest(
            target = ParentalItemTarget.LiveChannel(ChannelIdentity.channelKey(channel)),
            parents = parents,
            label = channel.name,
        )
    }

    fun vodRequest(item: VodItem): ParentalAccessRequest = ParentalAccessRequest(
        target = ParentalItemTarget.VodItemTarget(item.accountId, item.streamId),
        parents = listOf(ParentalParentTarget.VodCategory(item.accountId, item.categoryId)),
        label = item.name,
    )

    fun seriesRequest(item: SeriesItem): ParentalAccessRequest = ParentalAccessRequest(
        target = ParentalItemTarget.SeriesItemTarget(item.accountId, item.seriesId),
        parents = listOf(ParentalParentTarget.SeriesCategory(item.accountId, item.categoryId)),
        label = item.name,
    )

    fun resumeRequest(entry: ResumeEntry): ParentalAccessRequest {
        val isSeries = entry.kind == ResumeKind.EPISODE
        return ParentalAccessRequest(
            target = if (isSeries) {
                ParentalItemTarget.SeriesItemTarget(entry.accountId, entry.watchlistOwner?.itemId ?: entry.itemId)
            } else {
                ParentalItemTarget.VodItemTarget(entry.accountId, entry.itemId)
            },
            parents = listOf(
                if (isSeries) ParentalParentTarget.SeriesCategory(entry.accountId, entry.categoryId.orEmpty())
                else ParentalParentTarget.VodCategory(entry.accountId, entry.categoryId.orEmpty()),
            ),
            label = entry.watchlistOwner?.name ?: entry.name,
        )
    }

    fun queueItemRequest(item: VodQueueItem): ParentalAccessRequest {
        val isSeries = item.kind == ResumeKind.EPISODE
        return ParentalAccessRequest(
            target = if (isSeries) {
                ParentalItemTarget.SeriesItemTarget(item.accountId, item.parentalItemId ?: item.watchlistOwner?.itemId ?: item.itemId)
            } else {
                ParentalItemTarget.VodItemTarget(item.accountId, item.parentalItemId ?: item.itemId)
            },
            parents = listOf(
                if (isSeries) ParentalParentTarget.SeriesCategory(item.accountId, item.categoryId.orEmpty())
                else ParentalParentTarget.VodCategory(item.accountId, item.categoryId.orEmpty()),
            ),
            label = item.title,
        )
    }

    private fun protectsAnyCatalogItem(config: ParentalControlConfig, parent: ParentalParentTarget): Boolean {
        if (parent.sourceKey() !in config.approvedSources) return true
        val accEnc = enc(parent.sourceId)
        val groupPrefix = when (parent) {
            is ParentalParentTarget.VodCategory -> "vod-category|$accEnc|"
            is ParentalParentTarget.SeriesCategory -> "series-category|$accEnc|"
            is ParentalParentTarget.LiveGroup -> "live-group|$accEnc|"
        }
        val itemPrefix = when (parent) {
            is ParentalParentTarget.VodCategory -> "vod-item|$accEnc|"
            is ParentalParentTarget.SeriesCategory -> "series-item|$accEnc|"
            is ParentalParentTarget.LiveGroup -> "live-channel|"
        }
        return config.groupRules.any { (k, v) -> k.startsWith(groupPrefix) && v == ParentalRuleValue.PROTECT } ||
            config.itemRules.any { (k, v) -> k.startsWith(itemPrefix) && v == ParentalRuleValue.PROTECT }
    }
}

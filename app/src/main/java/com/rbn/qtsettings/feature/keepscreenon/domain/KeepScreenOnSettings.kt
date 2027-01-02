package com.rbn.qtsettings.feature.keepscreenon.domain

/** How long one tap keeps the screen on. [Unlimited] lasts until the next tap or the lock screen. */
sealed interface KeepScreenOnDuration : Comparable<KeepScreenOnDuration> {
    data class Minutes(val value: Int) : KeepScreenOnDuration {
        init { require(value in 1..MAX_MINUTES) { "Out of range: $value" } }
    }
    data object Unlimited : KeepScreenOnDuration

    val millis: Long? get() = (this as? Minutes)?.value?.times(60_000L)

    /** Shorter first; unlimited always closes the cycle. */
    override fun compareTo(other: KeepScreenOnDuration): Int = sortKey.compareTo(other.sortKey)

    companion object {
        /** One day. Longer than that is what [Unlimited] is for. */
        const val MAX_MINUTES = 24 * 60
    }
}

private val KeepScreenOnDuration.sortKey: Int get() = when (this) {
    is KeepScreenOnDuration.Minutes -> value
    KeepScreenOnDuration.Unlimited -> Int.MAX_VALUE
}

/** One timeout the user keeps; only [inCycle] entries are reached by tapping the tile. */
data class KeepScreenOnTimeout(val duration: KeepScreenOnDuration, val inCycle: Boolean = true)

/** Stable key of a timeout in stored lists and reorder requests: minutes, `0` for unlimited. */
val KeepScreenOnDuration.key: Int get() = (this as? KeepScreenOnDuration.Minutes)?.value ?: 0

fun keepScreenOnDurationOf(key: Int): KeepScreenOnDuration? = when (key) {
    0 -> KeepScreenOnDuration.Unlimited
    in 1..KeepScreenOnDuration.MAX_MINUTES -> KeepScreenOnDuration.Minutes(key)
    else -> null
}

data class KeepScreenOnSettings(
    /**
     * Distinct and always holding [KeepScreenOnDuration.Unlimited] exactly once. Sorted from short to
     * long with unlimited last, unless [manualOrder] keeps the order the user dragged them into.
     */
    val timeouts: List<KeepScreenOnTimeout> = DEFAULT_TIMEOUTS,
    val turnOffOnLock: Boolean = true,
    /** Tile, Quick Actions and launcher shortcuts ask for the unlock first, like the other tiles. */
    val requireUnlock: Boolean = false,
    /** Same choice as the DNS provider list: the user's own order instead of by length. */
    val manualOrder: Boolean = false
) {
    /** The tile walks through these in list order, so a manual order is also the tap order. */
    val cycle: List<KeepScreenOnDuration> get() = timeouts.filter { it.inCycle }.map { it.duration }
    val canAddTimeout: Boolean get() = timeouts.size < MAX_TIMEOUTS

    /** Sorted into place by length, or appended at the end of a manual order. */
    fun withTimeout(minutes: Int): KeepScreenOnSettings {
        val duration = KeepScreenOnDuration.Minutes(minutes)
        if (timeouts.any { it.duration == duration } || !canAddTimeout) return this
        val added = timeouts + KeepScreenOnTimeout(duration)
        return copy(timeouts = if (manualOrder) added else added.sortedBy { it.duration })
    }

    /** Unlimited is a fixed entry: it can leave the cycle but not the list. */
    fun withoutTimeout(duration: KeepScreenOnDuration): KeepScreenOnSettings =
        if (duration == KeepScreenOnDuration.Unlimited) this
        else copy(timeouts = timeouts.filterNot { it.duration == duration })

    fun withInCycle(duration: KeepScreenOnDuration, inCycle: Boolean): KeepScreenOnSettings =
        copy(timeouts = timeouts.map { if (it.duration == duration) it.copy(inCycle = inCycle) else it })

    /** Leaving the manual order sorts by length again; entering it starts from the current order. */
    fun withManualOrder(enabled: Boolean): KeepScreenOnSettings =
        copy(manualOrder = enabled, timeouts = if (enabled) timeouts else timeouts.sortedBy { it.duration })

    /** Null unless [manualOrder] is on and [order] names exactly the kept timeouts. */
    fun withOrder(order: List<KeepScreenOnDuration>): KeepScreenOnSettings? {
        if (!manualOrder || order.size != timeouts.size || order.toSet() != timeouts.map { it.duration }.toSet()) return null
        val byDuration = timeouts.associateBy { it.duration }
        return copy(timeouts = order.map { byDuration.getValue(it) })
    }

    companion object {
        /** Unlimited plus eleven custom timeouts still fit the page and the tile cycle. */
        const val MAX_TIMEOUTS = 12
        val DEFAULT_TIMEOUTS = listOf(5, 10, 30, 60).map { KeepScreenOnTimeout(KeepScreenOnDuration.Minutes(it)) } +
            KeepScreenOnTimeout(KeepScreenOnDuration.Unlimited)
    }
}

/**
 * Any list of `(minutes, inCycle)` pairs, `0` standing for unlimited, made into a valid timeout list:
 * out-of-range and repeated entries dropped, capped, unlimited present exactly once, and sorted by
 * length unless [manualOrder] keeps the given order (a missing unlimited is then appended).
 */
fun normalizeKeepScreenOnTimeouts(entries: List<Pair<Int, Boolean>>, manualOrder: Boolean = false): List<KeepScreenOnTimeout> {
    val valid = entries.mapNotNull { (key, inCycle) -> keepScreenOnDurationOf(key)?.let { KeepScreenOnTimeout(it, inCycle) } }
        .distinctBy { it.duration }
    val unlimited = valid.firstOrNull { it.duration == KeepScreenOnDuration.Unlimited }
    val minutes = valid.filter { it.duration is KeepScreenOnDuration.Minutes }
    val kept = minutes.take(KeepScreenOnSettings.MAX_TIMEOUTS - 1).toSet()
    if (!manualOrder) return kept.sortedBy { it.duration } + (unlimited ?: KeepScreenOnTimeout(KeepScreenOnDuration.Unlimited))
    val ordered = valid.filter { it in kept || it === unlimited }
    return if (unlimited == null) ordered + KeepScreenOnTimeout(KeepScreenOnDuration.Unlimited) else ordered
}

/**
 * Stored as `minutes:inCycle` pairs in list order, `0` standing for unlimited, e.g. `5:1,10:1,0:0`.
 * Anything unreadable falls back to the defaults instead of leaving the tile without a cycle.
 */
object KeepScreenOnTimeoutCodec {
    fun encode(timeouts: List<KeepScreenOnTimeout>): String = timeouts.joinToString(",") { timeout ->
        "${timeout.duration.key}:${if (timeout.inCycle) 1 else 0}"
    }

    fun decode(text: String?, manualOrder: Boolean = false): List<KeepScreenOnTimeout> {
        if (text.isNullOrBlank()) return KeepScreenOnSettings.DEFAULT_TIMEOUTS
        val entries = text.split(",").map { part ->
            val (minutes, inCycle) = part.split(":").takeIf { it.size == 2 }
                ?: return KeepScreenOnSettings.DEFAULT_TIMEOUTS
            val value = minutes.toIntOrNull()?.takeIf { keepScreenOnDurationOf(it) != null }
                ?: return KeepScreenOnSettings.DEFAULT_TIMEOUTS
            value to (inCycle == "1")
        }
        return normalizeKeepScreenOnTimeouts(entries, manualOrder)
    }
}

/**
 * The tile's tap order: off, then every cycle entry in list order, then off again. While a timeout
 * runs that has since left the cycle, the tap moves on to the first longer one in the cycle.
 */
fun nextKeepScreenOnDuration(current: KeepScreenOnDuration?, cycle: List<KeepScreenOnDuration>): KeepScreenOnDuration? {
    val order = cycle.distinct()
    if (current == null) return order.firstOrNull()
    val index = order.indexOf(current)
    return if (index >= 0) order.getOrNull(index + 1) else order.firstOrNull { it > current }
}

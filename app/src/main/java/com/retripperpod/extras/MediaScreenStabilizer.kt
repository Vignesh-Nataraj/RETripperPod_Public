package com.retripperpod.extras

/** Holds the last usable playback state briefly across transient media-session gaps. */
class MediaScreenStabilizer(private val graceMs: Long = 4000L) {
    private var last: MediaInfo? = null
    private var lastSeen = 0L

    fun remainingMs(media: MediaInfo?, now: Long): Long? {
        val usable = media?.takeIf { it.playing && it.durationMs > 0 && it.positionMs >= 0 }
        if (usable != null) {
            last = usable
            lastSeen = now
        } else if (last != null && (now < lastSeen || now - lastSeen > graceMs)) {
            reset()
        }
        return last?.remainingMs(now)
    }

    fun reset() {
        last = null
        lastSeen = 0L
    }
}

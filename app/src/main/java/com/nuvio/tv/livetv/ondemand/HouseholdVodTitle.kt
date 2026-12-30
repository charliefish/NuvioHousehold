package com.nuvio.tv.livetv.ondemand

/** Card and heading text only. Database names, playback IDs and individual versions stay raw. */
internal object HouseholdVodTitle {
    private const val UHD = "(?:4K|UHD|2160P)"
    private const val TAG = "(?:$UHD|MULTI(?:[- ]?SUBS?)?|FHD|HD|SD|1080P|720P|HDR(?:10)?|HEVC|WEB-DL)"
    private val quality = Regex("""(?i)(?<![\p{L}\p{N}])$UHD(?![\p{L}\p{N}])""")
    private val leading = Regex(
        """(?i)^(?:[\[({|]\s*$TAG\s*[\])}|]\s*[-–—:|._]?|$TAG\s*(?:[–—:|._]|-\s+)|$UHD(?:\s+|-))\s*"""
    )
    private val trailing = Regex(
        """(?i)(?:\s*[-–—:|._]\s*|\s+|(?=[\[({|]))(?:[\[({|]\s*$TAG\s*[\])}|]|$TAG|\((?:19|20)\d{2}\))$"""
    )

    fun is4k(raw: String): Boolean = quality.containsMatchIn(raw)

    private fun clean(value: String): String {
        var title = value.trim()
        // Providers can stack several marks. Only strip complete decorations at the edges.
        repeat(8) {
            val next = trailing.replaceFirst(leading.replaceFirst(title, ""), "").trim()
            if (next == title) return title
            title = next
        }
        return title
    }

    fun label(raw: String, preferred: String? = null, available4k: Boolean = false): String {
        val title = preferred?.let(::clean)?.takeIf { it.isNotBlank() } ?: clean(raw)
        if (title.isBlank()) return raw.trim()
        return if ((available4k || is4k(raw)) && !is4k(title)) "$title – 4K" else title
    }
}

internal fun VodItem.displayLabel() = HouseholdVodTitle.label(name, OnDemandDatabase.displayTitle(name), has4kCopy)

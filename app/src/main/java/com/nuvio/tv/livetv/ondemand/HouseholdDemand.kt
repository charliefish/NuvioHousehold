package com.nuvio.tv.livetv.ondemand

/** Row identities only. Source ids, matching keys and provider names stay unchanged. */
internal object HouseholdDemand {
    const val RESUME = "house_resume"
    const val RECENT = "house_recent"
    const val NEW = "house_new"
    private val fixed = setOf(RESUME, RECENT, NEW)

    fun collection(kind: VodKind) = "house_collections:" + kind.key
    fun row(kind: VodKind, id: String, name: String) = VodCategory(TidyIds.PLAYLIST, kind, id, name, 0)
    fun isFixed(uid: String) = fixed.any { uid.endsWith(":" + TidyIds.PLAYLIST + ":" + it) }
    fun isRoot(uid: String) = isFixed(uid) || TidyIds.isListUid(uid)

    // The series modification timestamp does not tell us when an episode was published.
    private val episodes = Regex("""(?i)\b(new|latest|recent)\s+episodes?\b""")
    private val films = Regex("""(?i)\b(new releases?|latest (movies|films)|new (movies|films))\b""")
    fun isNewGroup(kind: VodKind, label: String) =
        (if (kind == VodKind.SERIES) episodes else films).containsMatchIn(label)

    private val episodeSuffix = Regex("""_s\d+e\d+$""")
    fun resumeUid(contentId: String) = VodHomeIds.uidOf(contentId)?.replace(episodeSuffix, "")

    fun matchesCopy(a: VodItem, b: VodItem): Boolean {
        if (a.kind != b.kind) return false
        if (!a.tmdbId.isNullOrBlank() && !b.tmdbId.isNullOrBlank()) return a.tmdbId == b.tmdbId
        if (a.year != null && b.year != null && a.year != b.year) return false
        val name = OnDemandDatabase.normalize(a.name)
        return name.isNotEmpty() && name == OnDemandDatabase.normalize(b.name)
    }
}

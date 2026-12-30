package com.nuvio.tv.livetv.ondemand

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview

/** A presentation of existing rows. The VM still owns every id, page, action and folder. */
internal object HouseholdBrowse {
    fun needsFallback(rows: List<CatalogRow>, kind: VodKind): Boolean {
        val type = if (kind == VodKind.MOVIE) ContentType.MOVIE else ContentType.SERIES
        return shelves(VodHomeState(rows = rows), kind, type)
            .count { !HouseholdDemand.isRoot(it.catalogId) } < HouseholdDemand.MAX_SHELVES
    }

    private const val PREVIEW = 12
    private const val FIRST_PAGE = 30
    private val year = Regex("""\b(?:19|20)\d{2}\b""")

    // A provider can give HD, UHD and progress cards different ids for the same title.
    // Keep distinct years apart. Neither this key nor a reordered list is used for playback.
    private fun titleKey(card: MetaPreview): String {
        val name = OnDemandDatabase.normalize(HouseholdVodTitle.label(card.name).removeSuffix(" – 4K"))
        if (name.isEmpty()) return "id:" + (VodHomeIds.uidOf(card.id) ?: card.id)
        return name + "|" + year.find(card.releaseInfo.orEmpty())?.value.orEmpty()
    }

    fun shelves(state: VodHomeState, kind: VodKind, type: ContentType): List<CatalogRow> {
        val tab = state.rows.filter { it.type == type }
        val byId = tab.associateBy { it.catalogId }
        val uhdId = HouseholdDemand.row(kind, HouseholdDemand.UHD, "").uid
        val primary = tab.filter { HouseholdDemand.isRoot(it.catalogId) }
        val names = hashSetOf<String>()
        val previous = mutableListOf<Set<String>>()
        val featured = hashSetOf<String>()
        val shown = ArrayList<CatalogRow>()

        fun add(row: CatalogRow, extra: Boolean): Boolean {
            val label = row.catalogName.trim().lowercase()
            if (label.isBlank() || label in names) return false
            // Bound work to one page. Later pages append without changing the opening order.
            val head = row.items.take(FIRST_PAGE)
            val identities = hashSetOf<String>()
            val unique = linkedMapOf<String, MetaPreview>()
            for (card in head) {
                val id = card.imdbId?.takeIf { it.startsWith("tt") }
                    ?: VodHomeIds.uidOf(card.id) ?: card.id
                if (identities.add(id)) unique.putIfAbsent(titleKey(card), card)
            }
            if (unique.isEmpty() || (row.catalogId == uhdId && unique.size < HouseholdDemand.MIN_UHD)) return false
            // Keep Recent chronological within each set. Defer shared posters instead of
            // deleting versions or filtering the underlying See All and folder grids.
            val (fresh, shared) = unique.keys.partition { it !in featured }
            if (fresh.isEmpty()) return false
            val order = fresh + shared
            val sample = order.take(PREVIEW)
            if ((extra || sample.size >= 3) && !HouseholdDemand.distinctShelf(sample, previous)) return false
            names += label
            previous += sample.toSet()
            featured += sample
            val display = order.map { unique.getValue(it) } + row.items.drop(FIRST_PAGE)
            shown += if (display == row.items) row else row.copy(items = display)
            return true
        }

        primary.forEach { add(it, false) }
        var extras = 0
        for (uid in HouseholdDemand.genreOrder(kind) + state.extraShelves) {
            val row = byId[uid] ?: continue
            if (add(row, true) && ++extras == HouseholdDemand.MAX_SHELVES) break
        }
        return shown
    }

    /** Prefer a matching wide image, then a different poster belonging to the same folder.
     * Never borrow a film for a series category or use a locked folder as an image source. */
    fun illustrated(collection: Collection, rows: Map<String, CatalogRow>, rowIds: (String) -> List<String>): Collection {
        val used = hashSetOf<String>()
        val folders = collection.folders.map { folder ->
            if (folder.textCardLocked || folder.id == TidyIds.ADULT_FOLDER) return@map folder
            val associated = rows[folder.id] ?: if (collection.id == TidyIds.GENRES || collection.id == TidyIds.DIRECTORS)
                rowIds(folder.id).firstNotNullOfOrNull { rows[it] } else null
            val sample = associated?.items.orEmpty().take(12)
            val art = buildList<String> {
                if (collection.id == TidyIds.DIRECTORS) folder.coverImageUrl?.let(::add)
                sample.forEach { (it.background ?: it.landscapePoster)?.let(::add) }
                folder.coverImageUrl?.let(::add)
                sample.forEach { it.poster?.let(::add) }
                folder.heroBackdropUrl?.let(::add)
            }.filter { it.isNotBlank() }
            val image = art.firstOrNull { it !in used } ?: art.firstOrNull()
            if (image != null) used += image
            folder.copy(
                coverImageUrl = image,
                heroBackdropUrl = if (collection.id == TidyIds.DIRECTORS) folder.heroBackdropUrl ?: image else image,
                heroTypeText = folder.heroTypeText?.takeUnless { it == collection.title }
            )
        }
        return collection.copy(folders = folders)
    }
}

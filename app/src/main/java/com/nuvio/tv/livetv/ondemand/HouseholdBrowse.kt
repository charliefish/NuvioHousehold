package com.nuvio.tv.livetv.ondemand

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.ContentType

/** A presentation of existing rows. The VM still owns every id, page, action and folder. */
internal object HouseholdBrowse {
    fun needsFallback(rows: List<CatalogRow>, kind: VodKind): Boolean {
        val type = if (kind == VodKind.MOVIE) ContentType.MOVIE else ContentType.SERIES
        return shelves(VodHomeState(rows = rows), kind, type)
            .count { !HouseholdDemand.isRoot(it.catalogId) } < HouseholdDemand.MAX_SHELVES
    }

    fun shelves(state: VodHomeState, kind: VodKind, type: ContentType): List<CatalogRow> {
        val tab = state.rows.filter { it.type == type }
        val byId = tab.associateBy { it.catalogId }
        val uhdId = HouseholdDemand.row(kind, HouseholdDemand.UHD, "").uid
        val primary = tab.filter { HouseholdDemand.isRoot(it.catalogId) }
            .filter { it.catalogId != uhdId || it.items.size >= HouseholdDemand.MIN_UHD }
        val names = primary.mapTo(hashSetOf()) { it.catalogName.trim().lowercase() }
        val previous = primary.map { row -> row.items.take(12).map { it.id }.toSet() }.toMutableList()
        val more = ArrayList<CatalogRow>()
        for (uid in HouseholdDemand.genreOrder(kind) + state.extraShelves) {
            val row = byId[uid] ?: continue
            val label = row.catalogName.trim().lowercase()
            if (label.isBlank() || label in names) continue
            val sample = row.items.take(12).map { it.id }
            if (!HouseholdDemand.distinctShelf(sample, previous)) continue
            names += label
            previous += sample.toSet()
            more += row
            if (more.size == HouseholdDemand.MAX_SHELVES) break
        }
        return primary + more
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

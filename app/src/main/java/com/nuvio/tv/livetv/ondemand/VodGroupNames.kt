package com.nuvio.tv.livetv.ondemand

import com.nuvio.tv.livetv.model.ChannelNameEditor
import com.nuvio.tv.livetv.model.LiveTvSettings

/** Display policy only: provider names remain unchanged in storage, queries and parental checks. */
data class VodGroupNames(val enabled: Boolean, val removals: String) {
    private val terms = if (enabled) ChannelNameEditor.terms(removals) else emptyList()

    fun display(providerName: String, manualName: String? = null): String {
        if (!manualName.isNullOrBlank()) return manualName
        if (!enabled) return providerName
        val name = ChannelNameEditor.clean(providerName, terms)
        // Drop labels that repeat the tab, never an unmarked word in a category title.
        return tabPrefix.replaceFirst(name, "").trim().takeIf { it.isNotBlank() } ?: providerName
    }

    companion object {
        private val tabPrefix = Regex(
            """^(?:(?:\[(?:VOD|MOVIES?|SERIES|TV SERIES)\]\s*[-:|–—]*|(?:VOD|MOVIES?|SERIES|TV SERIES)\s*[-:|–—]+)\s*){1,4}""",
            RegexOption.IGNORE_CASE
        )

        fun from(settings: LiveTvSettings) = VodGroupNames(settings.cleanVodGroupNames, settings.nameRemovals)
    }
}

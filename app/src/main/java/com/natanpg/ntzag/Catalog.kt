package com.natanpg.ntzag

import java.text.Collator
import java.util.Locale

/**
 * Tudo que a tela precisa já separado e ordenado — calculado UMA vez, fora da thread
 * da tela, quando a lista carrega. Ordenar 20 mil títulos a cada toque era o que travava.
 */
class Catalog(
    val all: List<Channel>,
    val live: List<Channel>,
    val movies: List<Channel>,
    val series: List<Channel>,
    val liveGroups: List<Pair<String, Int>>,
    val movieGroups: List<Pair<String, Int>>,
    val seriesGroups: List<Pair<String, Int>>,
    private val azCache: Map<MediaType, List<Channel>>,
    private val recentCache: Map<MediaType, List<Channel>>,
) {
    val byId: Map<String, Channel> = all.associateBy { it.id }

    fun of(type: MediaType) = when (type) { MediaType.LIVE -> live; MediaType.MOVIE -> movies; MediaType.SERIES -> series }
    fun groups(type: MediaType) = when (type) { MediaType.LIVE -> liveGroups; MediaType.MOVIE -> movieGroups; MediaType.SERIES -> seriesGroups }
    fun az(type: MediaType) = azCache[type] ?: of(type)
    fun recent(type: MediaType) = recentCache[type] ?: of(type)

    companion object {
        val EMPTY = build(emptyList())

        fun build(list: List<Channel>): Catalog {
            val live = list.filter { it.mediaType == MediaType.LIVE }
            val movies = list.filter { it.mediaType == MediaType.MOVIE }
            val series = list.filter { it.mediaType == MediaType.SERIES }
            val collator = Collator.getInstance(Locale("pt", "BR")).apply { strength = Collator.PRIMARY }

            fun az(l: List<Channel>) = l.map { collator.getCollationKey(Tmdb.cleanTitle(it.name).first) to it }
                .sortedBy { it.first }.map { it.second }

            fun recent(l: List<Channel>): List<Channel> =
                if (l.any { it.addedAt != null }) {
                    l.sortedByDescending { it.addedAt ?: 0L }
                } else {
                    // Sem data do painel (comum em M3U): ano no nome primeiro, depois o que veio por último na lista.
                    l.mapIndexed { i, ch -> Triple(yearInName(ch.name) ?: Tmdb.cleanTitle(ch.name).second ?: 0, i, ch) }
                        .sortedWith(compareByDescending<Triple<Int, Int, Channel>> { it.first }.thenByDescending { it.second })
                        .map { it.third }
                }

            return Catalog(
                all = list,
                live = live,
                movies = movies,
                series = series,
                liveGroups = groupsOf(live),
                movieGroups = groupsOf(movies),
                seriesGroups = groupsOf(series),
                azCache = mapOf(MediaType.MOVIE to az(movies), MediaType.SERIES to az(series)),
                recentCache = mapOf(MediaType.MOVIE to recent(movies), MediaType.SERIES to recent(series)),
            )
        }

        /** Grupos na ORDEM DO SERVIDOR (ordem em que aparecem na lista). */
        fun groupsOf(list: List<Channel>): List<Pair<String, Int>> {
            val counts = LinkedHashMap<String, Int>()
            for (ch in list) counts[ch.groupTitle] = (counts[ch.groupTitle] ?: 0) + 1
            return counts.toList()
        }
    }
}

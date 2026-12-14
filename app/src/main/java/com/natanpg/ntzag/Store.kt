package com.natanpg.ntzag

import android.content.Context

/**
 * Preferências simples: guarda a lista (M3U ou Xtream) que o usuário importou pelo QR code.
 */
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("ntzag_store", Context.MODE_PRIVATE)

    fun savePlaylist(source: PlaylistSource) {
        // commit() em vez de apply(): grava no disco na hora, sem depender de uma escrita
        // assíncrona que pode se perder se o app for fechado/matado logo em seguida
        // (alguns boxes de Android TV matam o app agressivamente ao sair).
        prefs.edit().apply {
            putString("type", source.type.name)
            putString("m3u_url", source.m3uUrl)
            putString("xtream_host", source.xtreamHost)
            putString("xtream_user", source.xtreamUser)
            putString("xtream_pass", source.xtreamPass)
        }.commit()
    }

    fun loadPlaylist(): PlaylistSource? {
        val typeName = prefs.getString("type", null) ?: return null
        val type = runCatching { SourceType.valueOf(typeName) }.getOrNull() ?: return null
        return PlaylistSource(
            type = type,
            m3uUrl = prefs.getString("m3u_url", null),
            xtreamHost = prefs.getString("xtream_host", null),
            xtreamUser = prefs.getString("xtream_user", null),
            xtreamPass = prefs.getString("xtream_pass", null),
        )
    }

    /** Apaga só a lista (M3U/Xtream) salva — mantém perfis e favoritos, que são de outra natureza. */
    fun clear() {
        prefs.edit().apply {
            remove("type")
            remove("m3u_url")
            remove("xtream_host")
            remove("xtream_user")
            remove("xtream_pass")
            apply()
        }
    }

    /** Favoritos: guarda só os ids dos canais marcados — agora um conjunto por perfil. */
    fun getFavorites(profile: String): Set<String> {
        return prefs.getStringSet("favorites_$profile", emptySet()) ?: emptySet()
    }

    fun saveFavorites(profile: String, ids: Set<String>) {
        prefs.edit().putStringSet("favorites_$profile", ids).apply()
    }

    private val profileSeparator = "\u0001"

    /** Lista de perfis criados nesta TV (cada um com seus próprios favoritos). */
    fun getProfiles(): List<String> {
        val raw = prefs.getString("profiles", null) ?: return emptyList()
        return raw.split(profileSeparator).filter { it.isNotBlank() }
    }

    fun saveProfiles(names: List<String>) {
        prefs.edit().putString("profiles", names.joinToString(profileSeparator)).apply()
    }

    fun getActiveProfile(): String? = prefs.getString("active_profile", null)

    fun setActiveProfile(name: String) {
        prefs.edit().putString("active_profile", name).apply()
    }

    // ---------- TMDB ----------

    fun getTmdbKey(): String = prefs.getString("tmdb_key", null) ?: ""

    fun setTmdbKey(key: String) {
        prefs.edit().putString("tmdb_key", key.trim()).commit()
    }

    // ---------- progresso ("continuar assistindo") ----------

    private val progress = context.getSharedPreferences("ntzag_progress", Context.MODE_PRIVATE)
    private val sep = "\u0001"

    fun getWatch(profile: String): Map<String, WatchEntry> {
        val prefix = "$profile|"
        val out = HashMap<String, WatchEntry>()
        for ((k, v) in progress.all) {
            if (!k.startsWith(prefix) || v !is String) continue
            val id = k.removePrefix(prefix)
            WatchEntry.decode(id, v.split(sep))?.let { out[id] = it }
        }
        return out
    }

    fun saveWatch(profile: String, e: WatchEntry) {
        progress.edit().putString("$profile|${e.id}", e.encode().joinToString(sep)).apply()
    }
}

/** Uma entrada do histórico: onde o usuário parou num filme/episódio/canal. */
data class WatchEntry(
    val id: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastWatched: Long,
    val count: Int,
    val name: String,
    val logo: String?,
    val url: String,
    val type: MediaType,
    /** Para episódio: id da série (capa) dona dele. */
    val parentId: String?,
    val season: Int?,
    val episode: Int?,
    val group: String,
) {
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val finished: Boolean get() = durationMs > 0 && fraction >= 0.95f

    fun encode() = listOf(
        positionMs.toString(), durationMs.toString(), lastWatched.toString(), count.toString(),
        name, logo ?: "", url, type.name, parentId ?: "", season?.toString() ?: "", episode?.toString() ?: "", group,
    )

    fun toChannel() = Channel(
        id = id, name = name, logoUrl = logo, groupTitle = group, streamUrl = url, mediaType = type,
        season = season, episode = episode,
    )

    companion object {
        fun decode(id: String, p: List<String>): WatchEntry? = runCatching {
            WatchEntry(
                id = id,
                positionMs = p[0].toLong(), durationMs = p[1].toLong(), lastWatched = p[2].toLong(), count = p[3].toInt(),
                name = p[4], logo = p[5].ifBlank { null }, url = p[6], type = MediaType.valueOf(p[7]),
                parentId = p[8].ifBlank { null }, season = p[9].toIntOrNull(), episode = p[10].toIntOrNull(), group = p[11],
            )
        }.getOrNull()
    }
}

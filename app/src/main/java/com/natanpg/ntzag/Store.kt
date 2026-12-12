package com.natanpg.ntzag

import android.content.Context

/**
 * Preferências simples: guarda a lista (M3U ou Xtream) que o usuário importou pelo QR code.
 */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("ntzag_store", Context.MODE_PRIVATE)

    fun savePlaylist(source: PlaylistSource) {
        prefs.edit().apply {
            putString("type", source.type.name)
            putString("m3u_url", source.m3uUrl)
            putString("xtream_host", source.xtreamHost)
            putString("xtream_user", source.xtreamUser)
            putString("xtream_pass", source.xtreamPass)
            apply()
        }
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

    fun clear() {
        prefs.edit().clear().apply()
    }

    /** Favoritos: guarda só os ids dos canais marcados. */
    fun getFavorites(): Set<String> {
        return prefs.getStringSet("favorites", emptySet()) ?: emptySet()
    }

    fun saveFavorites(ids: Set<String>) {
        prefs.edit().putStringSet("favorites", ids).apply()
    }
}

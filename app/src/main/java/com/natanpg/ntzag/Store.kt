package com.natanpg.ntzag

import android.content.Context

/**
 * Preferências simples: guarda a lista (M3U ou Xtream) que o usuário importou pelo QR code.
 */
class Store(context: Context) {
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
}

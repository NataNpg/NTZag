package com.natanpg.ntzag

import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

object Net {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /**
     * Limpa espaços (inclusive invisíveis, tipo colados do teclado) e garante que
     * a URL comece com http:// ou https:// antes de usar.
     */
    fun normalizeUrl(raw: String): String {
        var u = raw.trim { it.isWhitespace() || it == '​' || it == '﻿' }
        if (!u.startsWith("http://", ignoreCase = true) && !u.startsWith("https://", ignoreCase = true)) {
            u = "http://$u"
        }
        return u
    }

    fun getText(url: String): String {
        val req = Request.Builder().url(normalizeUrl(url)).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: ""
        }
    }

    /** Endereço IPv4 local da TV na rede Wi-Fi/Ethernet, para montar a URL de pareamento. */
    fun localIpAddress(): String? {
        return try {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .flatMap { it.inetAddresses.asSequence() }
                .firstOrNull { addr ->
                    !addr.isLoopbackAddress && addr.hostAddress?.contains(":") == false
                }
                ?.hostAddress
        } catch (e: Exception) {
            null
        }
    }
}

package com.natanpg.ntzag

import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

object Net {
    /** User-agent de VLC: muitos painéis bloqueiam o padrão do ExoPlayer/OkHttp (mesmo do NTPlay-gree). */
    const val USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request()
            chain.proceed(if (req.header("User-Agent") == null) req.newBuilder().header("User-Agent", USER_AGENT).build() else req)
        }
        .build()

    /**
     * Limpa espaços (inclusive invisíveis, tipo colados do teclado) e garante que
     * a URL comece com http:// ou https:// antes de usar.
     */
    fun normalizeUrl(raw: String): String {
        var u = raw.trim { it.isWhitespace() || it == '​' || it == '﻿' }
        // colapsa esquemas repetidos (ex: "http://http://host" -> "http://host"),
        // que podem acontecer com autocompletar de teclado de TV
        val schemeRegex = Regex("^(https?)://", RegexOption.IGNORE_CASE)
        val first = schemeRegex.find(u)
        if (first != null) {
            val scheme = first.groupValues[1].lowercase()
            var rest = u.substring(first.range.last + 1)
            while (true) {
                val next = schemeRegex.find(rest) ?: break
                rest = rest.substring(next.range.last + 1)
            }
            u = "$scheme://$rest"
        } else {
            u = "http://$u"
        }
        return u
    }

    /**
     * Abre a resposta da URL (sem ler o corpo ainda). Se o servidor responder 429
     * (muitas requisições) ou 503 (sobrecarregado), espera um pouco e tenta de novo —
     * comum em painéis Xtream que limitam a quantidade de chamadas seguidas do mesmo IP.
     * Quem chamar é responsável por fechar a resposta (use `.use { }`).
     */
    fun openStream(url: String, maxRetries: Int = 3): okhttp3.Response {
        val req = Request.Builder().url(normalizeUrl(url)).build()
        var attempt = 0
        while (true) {
            val resp = client.newCall(req).execute()
            if (resp.isSuccessful) return resp
            val retryable = resp.code == 429 || resp.code == 503
            val retryAfterSeconds = resp.header("Retry-After")?.toLongOrNull()
            resp.close()
            if (!retryable || attempt >= maxRetries) {
                throw java.io.IOException("HTTP ${resp.code}")
            }
            val waitMs = retryAfterSeconds?.times(1000) ?: (1500L * (attempt + 1))
            Thread.sleep(waitMs.coerceAtMost(8000))
            attempt++
        }
    }

    /** Busca o texto inteiro da URL (só para respostas pequenas, tipo uma lista M3U). */
    fun getText(url: String, maxRetries: Int = 3): String {
        openStream(url, maxRetries).use { resp -> return resp.body?.string() ?: "" }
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

package com.natanpg.ntzag

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response

/** Gera um Bitmap de QR code a partir de um texto (usado para mostrar a URL de pareamento). */
object QrCode {
    fun generate(text: String, size: Int = 480): Bitmap {
        val writer = QRCodeWriter()
        val matrix = writer.encode(text, BarcodeFormat.QR_CODE, size, size)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (x in 0 until size) {
            for (y in 0 until size) {
                bitmap.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }
}

/**
 * Servidor HTTP local, rodando na própria TV. O celular acessa pelo QR code e
 * manda a lista M3U ou os dados Xtream por um formulário simples, sem precisar
 * digitar nada no controle remoto.
 */
class PairingServer(
    port: Int,
    private val onPlaylistReceived: (PlaylistSource) -> Unit,
) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        return when {
            session.method == Method.POST && session.uri == "/submit" -> handleSubmit(session)
            else -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", formHtml())
        }
    }

    private fun handleSubmit(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val params = session.parms

        val mode = params["mode"] ?: "m3u"
        val result = if (mode == "xtream") {
            val host = params["host"]?.trim().orEmpty()
            val user = params["user"]?.trim().orEmpty()
            val pass = params["pass"]?.trim().orEmpty()
            if (host.isBlank() || user.isBlank() || pass.isBlank()) {
                return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", errorHtml("Preenche host, usuário e senha."))
            }
            PlaylistSource(type = SourceType.XTREAM, xtreamHost = host, xtreamUser = user, xtreamPass = pass)
        } else {
            val url = params["url"]?.trim().orEmpty()
            if (url.isBlank()) {
                return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", errorHtml("Cola o link da lista M3U."))
            }
            PlaylistSource(type = SourceType.M3U, m3uUrl = url)
        }

        onPlaylistReceived(result)
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", successHtml())
    }

    private fun errorHtml(msg: String) = page(
        "<p class='err'>$msg</p>" + formBody()
    )

    private fun formHtml() = page(formBody())

    private fun successHtml() = page(
        "<h2>Pronto! ✅</h2><p>A lista foi enviada. Pode voltar pra TV.</p>"
    )

    private fun formBody() = """
        <h2>Importar lista — NTZag</h2>
        <div class="tabs">
          <button type="button" class="tab active" onclick="showTab('m3u')">Lista M3U</button>
          <button type="button" class="tab" onclick="showTab('xtream')">Xtream Codes</button>
        </div>
        <form method="POST" action="/submit">
          <div id="m3u-tab">
            <input type="hidden" name="mode" value="m3u" id="mode-field">
            <label>Link da lista (.m3u / .m3u8)</label>
            <input type="url" name="url" placeholder="http://exemplo.com/lista.m3u" required>
          </div>
          <div id="xtream-tab" style="display:none">
            <label>Servidor (host:porta)</label>
            <input type="text" name="host" placeholder="exemplo.com:8080">
            <label>Usuário</label>
            <input type="text" name="user">
            <label>Senha</label>
            <input type="text" name="pass">
          </div>
          <button type="submit">Enviar pra TV</button>
        </form>
        <script>
          function showTab(which) {
            document.getElementById('m3u-tab').style.display = which === 'm3u' ? 'block' : 'none';
            document.getElementById('xtream-tab').style.display = which === 'xtream' ? 'block' : 'none';
            document.getElementById('mode-field').value = which;
            document.querySelectorAll('.tab').forEach(b => b.classList.remove('active'));
            event.target.classList.add('active');
          }
        </script>
    """.trimIndent()

    private fun page(body: String) = """
        <!DOCTYPE html>
        <html lang="pt-BR">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <title>NTZag</title>
          <style>
            body { font-family: sans-serif; background:#0b1426; color:#fff; padding:24px; max-width:480px; margin:0 auto; }
            h2 { color:#4fc3ff; }
            label { display:block; margin-top:14px; font-size:14px; color:#9fb3cc; }
            input { width:100%; box-sizing:border-box; padding:10px; margin-top:4px; border-radius:6px; border:1px solid #2a3a5c; background:#15223b; color:#fff; font-size:15px; }
            button[type=submit] { margin-top:20px; width:100%; padding:12px; border:none; border-radius:6px; background:#2fb4ff; color:#06131f; font-weight:bold; font-size:16px; }
            .tabs { display:flex; gap:8px; margin-bottom:10px; }
            .tab { flex:1; padding:10px; border-radius:6px; border:1px solid #2a3a5c; background:#15223b; color:#9fb3cc; }
            .tab.active { background:#2fb4ff; color:#06131f; font-weight:bold; }
            .err { color:#ff6b6b; }
          </style>
        </head>
        <body>
          $body
        </body>
        </html>
    """.trimIndent()
}

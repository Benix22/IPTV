package com.benix22.parrilla.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpStatusException(val code: Int) : IOException("El servidor respondió HTTP $code")

object Net {
    /**
     * Abre la conexión y devuelve la respuesta lista para leer (HTTP 200).
     * Sigue redirecciones, también entre http y https. Quien la llama debe hacer disconnect().
     */
    fun open(url: String, ua: String, token: String? = null, readTimeoutMs: Int = 60000): HttpURLConnection {
        var current = url
        var redirects = 0
        var bearer = token
        val firstHost = URL(url).host

        while (true) {
            val conn = URL(current).openConnection() as HttpURLConnection
            var ok = false
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = readTimeoutMs
                conn.setRequestProperty("User-Agent", ua)
                conn.setRequestProperty("Accept", "*/*")
                if (!bearer.isNullOrEmpty() && URL(current).host == firstHost) {
                    conn.setRequestProperty("Authorization", "Bearer $bearer")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")
                        ?: throw IOException("Redirección sin destino")
                    redirects++
                    if (redirects > 5) throw IOException("Demasiadas redirecciones")
                    current = URL(URL(current), loc).toString()
                    if (URL(current).host != firstHost) bearer = null
                    continue
                }
                if (code != 200) throw HttpStatusException(code)
                ok = true
                return conn
            } finally {
                if (!ok) conn.disconnect()
            }
        }
    }

    fun get(url: String, ua: String, token: String? = null): String {
        val conn = open(url, ua, token)
        try {
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

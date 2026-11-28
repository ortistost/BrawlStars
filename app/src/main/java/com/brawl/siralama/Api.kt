package com.brawl.siralama

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class Player(
    val tag: String,
    val name: String,
    val iconId: Int,
    val trophies: Int,
    val rank: Int,
)

class ApiException(val status: Int, message: String) : Exception(message)

object BrawlApi {
    private const val OFFICIAL = "https://api.brawlstars.com/v1"
    private const val PROXY = "https://bsproxy.royaleapi.dev/v1"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun iconUrl(iconId: Int) = "https://cdn.brawlify.com/profile-icons/regular/$iconId.png"

    /** Verilen yolu indirir, JSON metnini döndürür. */
    suspend fun get(key: String, useProxy: Boolean, path: String): String =
        withContext(Dispatchers.IO) {
            val base = if (useProxy) PROXY else OFFICIAL
            val request = Request.Builder()
                .url("$base/$path")
                .header("Authorization", "Bearer $key")
                .header("Accept", "application/json")
                .build()
            var attempt = 0
            var body: String? = null
            while (body == null) {
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        body = response.body?.string().orEmpty()
                    } else if (response.code != 429 || attempt >= 3) {
                        throw ApiException(response.code, describe(response.code))
                    }
                }
                // 429: çok fazla istek. Biraz bekleyip tekrar dene.
                if (body == null) {
                    attempt++
                    delay(1000L * attempt)
                }
            }
            checkNotNull(body)
        }

    suspend fun rankings(key: String, useProxy: Boolean, code: String, limit: Int = 200): List<Player> =
        parse(get(key, useProxy, "rankings/$code/players?limit=$limit"))

    suspend fun brawlerRankings(key: String, useProxy: Boolean, code: String, brawlerId: Int): List<Player> =
        parse(get(key, useProxy, "rankings/$code/brawlers/$brawlerId?limit=200"))

    private fun parse(body: String): List<Player> {
        val items = JSONObject(body).optJSONArray("items") ?: throw IOException("Beklenmeyen cevap")
        return (0 until items.length()).map { i ->
            val o = items.getJSONObject(i)
            Player(
                tag = o.getString("tag"),
                name = o.optString("name"),
                iconId = o.optJSONObject("icon")?.optInt("id") ?: 0,
                trophies = o.optInt("trophies"),
                rank = o.optInt("rank", i + 1),
            )
        }
    }

    private fun describe(status: Int) = when (status) {
        400 -> "Geçersiz istek (400)"
        403 -> "API key geçersiz ya da IP izni yok (403)"
        404 -> "Bulunamadı (404)"
        429 -> "Çok fazla istek, biraz bekle (429)"
        503 -> "Brawl Stars bakımda (503)"
        else -> "Sunucu hatası ($status)"
    }
}

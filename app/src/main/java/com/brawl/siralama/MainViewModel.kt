package com.brawl.siralama

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    var apiKey by mutableStateOf(prefs.getString("key", "") ?: "")
    var useProxy by mutableStateOf(prefs.getBoolean("proxy", true))
    var keyStatus by mutableStateOf(if (apiKey.isBlank()) "API key gir" else "Kayıtlı key var")
        private set
    var checkingKey by mutableStateOf(false)
        private set

    var selected by mutableStateOf<Region?>(null)
        private set
    var players by mutableStateOf<List<Player>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Oyuncu etiketi -> seçtiği bölge (sadece Global ekranında doldurulur). */
    var playerRegions by mutableStateOf<Map<String, Region>>(emptyMap())
        private set
    var scanned by mutableStateOf(0)
        private set
    var scanFailed by mutableStateOf(0)
        private set
    var scanning by mutableStateOf(false)
        private set

    private var job: Job? = null

    /** Key'i küçük bir istekle dener, geçerliyse telefona kaydeder. */
    fun saveKey() {
        val key = apiKey.filterNot { it.isWhitespace() }
        apiKey = key
        if (key.isEmpty()) {
            keyStatus = "API key boş"
            return
        }
        val proxy = useProxy
        checkingKey = true
        keyStatus = "Kontrol ediliyor…"
        viewModelScope.launch {
            keyStatus = try {
                BrawlApi.rankings(key, proxy, "global", 1)
                prefs.edit().putString("key", key).putBoolean("proxy", proxy).apply()
                "✅ Key geçerli, kaydedildi"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "❌ " + (e.message ?: "Bağlantı hatası")
            }
            checkingKey = false
        }
    }

    fun open(region: Region) {
        job?.cancel()
        selected = region
        players = emptyList()
        playerRegions = emptyMap()
        scanned = 0
        scanFailed = 0
        scanning = false
        error = null
        val key = apiKey.filterNot { it.isWhitespace() }
        if (key.isEmpty()) {
            loading = false
            error = "Önce API key gir"
            return
        }
        val proxy = useProxy
        loading = true
        job = viewModelScope.launch {
            try {
                players = BrawlApi.rankings(key, proxy, region.code)
                loading = false
                if (region == GLOBAL) scanRegions(key, proxy)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Bağlantı hatası"
                loading = false
            }
        }
    }

    /**
     * API sıralamada oyuncunun bölgesini vermiyor. Global ilk 200'deki bir oyuncu kendi
     * bölgesinde de ilk 200'de olacağı için bütün bölge sıralamaları taranıp etiket eşleştirilir.
     */
    private suspend fun scanRegions(key: String, proxy: Boolean) = coroutineScope {
        val wanted = players.map { it.tag }.toSet()
        val limiter = Semaphore(6)
        scanning = true
        REGIONS.forEach { region ->
            launch {
                limiter.withPermit {
                    // Herkes bulunduysa kalan bölgeleri istemeye gerek yok.
                    if (playerRegions.size < wanted.size) {
                        try {
                            val found = BrawlApi.rankings(key, proxy, region.code)
                                .filter { it.tag in wanted }
                                .associate { it.tag to region }
                            playerRegions = playerRegions + found
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.status != 404) scanFailed++
                        } catch (e: Exception) {
                            scanFailed++
                        }
                    }
                    scanned++
                }
            }
        }
    }.also { scanning = false }

    fun back() {
        job?.cancel()
        selected = null
    }
}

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
    var comparing by mutableStateOf(false)
        private set
    /** Ülke Gücü ekranı açık mı; sekme ve yön geri dönünce korunur. */
    var power by mutableStateOf(false)
        private set
    var powerAverage by mutableStateOf(false)
    var powerDescending by mutableStateOf(true)
    var players by mutableStateOf<List<Player>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Bölge kodu -> o bölgenin ilk 200'ü. 10 dakika hafızada tutulur. */
    var boards by mutableStateOf<Map<String, List<Player>>>(emptyMap())
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanned by mutableStateOf(0)
        private set
    var scanFailed by mutableStateOf(0)
        private set
    var scanError by mutableStateOf<String?>(null)
        private set

    private var boardsTime = 0L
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

    /** Tek bir bölgenin (ya da Global'in) sıralamasını açar. */
    fun open(region: Region, refresh: Boolean = false) {
        reset(refresh)
        comparing = false
        selected = region
        val key = readKey() ?: return
        val proxy = useProxy
        loading = true
        job = viewModelScope.launch {
            try {
                players = BrawlApi.rankings(key, proxy, region.code)
                loading = false
                if (region == GLOBAL) loadAll(key, proxy)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Bağlantı hatası"
                loading = false
            }
        }
    }

    /** Bütün bölgelerin kıyaslama ekranını açar. */
    fun openCompare(refresh: Boolean = false) {
        reset(refresh)
        comparing = true
        val key = readKey() ?: return
        val proxy = useProxy
        job = viewModelScope.launch { loadAll(key, proxy) }
    }

    fun openPower() {
        power = true
    }

    /** Bölge ekranında, 254 bölge içindeki sırayı görmek için hepsini indirir. */
    fun loadStats() {
        if (scanning) return
        val key = readKey() ?: return
        val proxy = useProxy
        job = viewModelScope.launch { loadAll(key, proxy) }
    }

    fun back() {
        when {
            selected != null -> {
                job?.cancel()
                selected = null
                if (power) openCompare()
            }
            power -> {
                job?.cancel()
                power = false
                comparing = false
            }
            else -> {
                job?.cancel()
                comparing = false
            }
        }
    }

    private fun reset(refresh: Boolean) {
        job?.cancel()
        if (refresh || System.currentTimeMillis() - boardsTime > 10 * 60 * 1000) {
            boards = emptyMap()
            boardsTime = System.currentTimeMillis()
        }
        players = emptyList()
        loading = false
        error = null
        scanning = false
        scanned = 0
        scanFailed = 0
        scanError = null
    }

    private fun readKey(): String? {
        val key = apiKey.filterNot { it.isWhitespace() }
        if (key.isEmpty()) {
            error = "Önce API key gir"
            return null
        }
        return key
    }

    /** Hafızada olmayan bütün bölge sıralamalarını indirir. */
    private suspend fun loadAll(key: String, proxy: Boolean) {
        val missing = REGIONS.filter { it.code !in boards }
        scanned = REGIONS.size - missing.size
        scanFailed = 0
        scanError = null
        scanning = true
        val limiter = Semaphore(6)
        coroutineScope {
            missing.forEach { region ->
                launch {
                    limiter.withPermit {
                        try {
                            val list = BrawlApi.rankings(key, proxy, region.code)
                            boards = boards + (region.code to list)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.status == 404) {
                                boards = boards + (region.code to emptyList<Player>())
                            } else {
                                scanFailed++
                                scanError = e.message
                            }
                        } catch (e: Exception) {
                            scanFailed++
                            scanError = e.message
                        }
                        scanned++
                    }
                }
            }
        }
        scanning = false
    }
}

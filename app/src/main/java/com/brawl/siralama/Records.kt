package com.brawl.siralama

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val found = mutableStateMapOf<String, Profile>()

private val METRICS: List<Pair<String, (Profile) -> Int?>> = listOf(
    "En yüksek elo" to { p -> p.bestElo },
    "Sezon elosu" to { p -> p.seasonElo },
    "Solo zaferi" to { p -> p.solo },
    "Duo zaferi" to { p -> p.duo },
    "3'e 3 zaferi" to { p -> p.team },
    "Kazanma serisi" to { p -> p.maxStreak },
    "EXP" to { p -> p.expPoints },
    "Prestij" to { p -> p.prestige },
    "En yüksek kupa" to { p -> p.highest },
)

/** Rekor sekmesi: Global kupa ilk 200 oyuncusunun profilleri taranıp sıralanır. */
@Composable
fun Records(vm: MainViewModel, profiles: ProfileViewModel) {
    var started by rememberSaveable { mutableStateOf(false) }
    var metric by rememberSaveable { mutableStateOf(0) }
    var descending by rememberSaveable { mutableStateOf(true) }
    var total by remember { mutableStateOf(200) }
    var error by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(started) {
        if (!started) return@LaunchedEffect
        running = true
        error = null
        try {
            val key = vm.apiKey.filterNot { it.isWhitespace() }
            val top = BrawlApi.rankings(key, vm.useProxy, "global")
            total = top.size
            val limiter = Semaphore(5)
            coroutineScope {
                top.filter { it.tag !in found }.forEach { player ->
                    launch {
                        limiter.withPermit {
                            try {
                                val body = BrawlApi.get(key, vm.useProxy, "players/%23" + player.tag.removePrefix("#"))
                                found[player.tag] = parseProfile(body)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = "Bazı profiller okunamadı: ${e.message}"
                            }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Bağlantı hatası"
        }
        running = false
    }

    Text("Global kupa ilk 200 oyuncusu arasında (tüm hesaplar değil)", fontSize = 12.sp, color = Color.Gray)
    if (!started) {
        Button(onClick = { started = true }, modifier = Modifier.fillMaxWidth()) { Text("Rekorları getir") }
        return
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        METRICS.forEachIndexed { i, m ->
            FilterChip(selected = metric == i, onClick = { metric = i }, label = { Text(m.first) })
        }
    }
    SortButton(descending) { descending = !descending }
    if (running) Text("Profiller yükleniyor: ${found.size}/$total", fontSize = 12.sp)
    error?.let { Text(it, color = Color.Red, fontSize = 12.sp) }

    val value = METRICS[metric].second
    val ranked = found.values.filter { value(it) != null }.sortedByDescending { value(it) }
        .mapIndexed { i, p -> (i + 1) to p }
    val shown = if (descending) ranked else ranked.asReversed()
    if (ranked.isEmpty() && !running) Text("Bu bilgi API cevabında yok.")

    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(shown) { _, (position, p) ->
            Row(
                Modifier.fillMaxWidth().card().clickable {
                    profiles.open(vm.apiKey, vm.useProxy, p.tag)
                }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("$position.", fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
                AsyncImage(model = BrawlApi.iconUrl(p.iconId), contentDescription = null, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(8.dp))
                Text(p.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("${value(p)}", fontWeight = FontWeight.Bold)
            }
        }
    }
}

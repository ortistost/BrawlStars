package com.brawl.siralama

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject

data class ScanRow(val name: String, val trophies: Int, val rank: Int)

/** İndirilen bölge listeleri uygulama açık kaldıkça 10 dakika saklanır. */
private val cache = HashMap<String, Pair<Long, Map<String, List<ScanRow>>>>()

private fun parseRows(body: String): List<ScanRow> {
    val items = JSONObject(body).getJSONArray("items")
    return (0 until items.length()).map { i ->
        val o = items.getJSONObject(i)
        ScanRow(o.optString("name").replace(Regex("<[^>]*>"), ""), o.optInt("trophies"), o.optInt("rank", i + 1))
    }
}

/** 254 bölge için Ülke Gücü, 1.'ler ve 200.'ler. path: "clubs" ya da "brawlers/ID". */
@Composable
fun ScanDialog(vm: MainViewModel, title: String, path: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        AppTheme {
            val old = cache[path]?.takeIf { System.currentTimeMillis() - it.first < 600_000 }?.second.orEmpty()
            var boards by remember { mutableStateOf(old) }
            var done by remember { mutableStateOf(0) }
            var failed by remember { mutableStateOf(0) }
            var attempt by remember { mutableStateOf(0) }
            var mode by remember { mutableStateOf(0) }
            var descending by remember { mutableStateOf(true) }

            LaunchedEffect(attempt) {
                val key = vm.apiKey.filterNot { it.isWhitespace() }
                val missing = REGIONS.filter { it.code !in boards }
                done = REGIONS.size - missing.size
                failed = 0
                val limiter = Semaphore(6)
                coroutineScope {
                    missing.forEach { region ->
                        launch {
                            limiter.withPermit {
                                try {
                                    val body = BrawlApi.get(key, vm.useProxy, "rankings/${region.code}/$path?limit=200")
                                    boards = boards + (region.code to parseRows(body))
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: ApiException) {
                                    if (e.status == 404) boards = boards + (region.code to emptyList<ScanRow>()) else failed++
                                } catch (e: Exception) {
                                    failed++
                                }
                                done++
                                cache[path] = System.currentTimeMillis() to boards
                            }
                        }
                    }
                }
            }

            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
                Header(title, onClose, { cache.remove(path); boards = emptyMap(); attempt++ })
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("Ülke Gücü", "1.'ler", "200.'ler").forEachIndexed { i, label ->
                        FilterChip(selected = mode == i, onClick = { mode = i }, label = { Text(label) })
                    }
                }
                SortButton(descending) { descending = !descending }
                val range = rankFilter(max = REGIONS.size, showAll = true)
                val query = regionSearch()

                // (bölge, kupa, açıklama)
                val ranked = remember(boards, mode) {
                    REGIONS.mapNotNull { region ->
                        val list = boards[region.code].orEmpty()
                        if (mode == 0) {
                            if (list.isEmpty()) null
                            else Triple(region, list.sumOf { it.trophies.toLong() }, "${list.size} sonuç")
                        } else {
                            val place = if (mode == 1) 1 else 200
                            list.firstOrNull { it.rank == place }?.let { Triple(region, it.trophies.toLong(), it.name) }
                        }
                    }.sortedByDescending { it.second }.mapIndexed { i, t -> (i + 1) to t }
                }
                val filtered = ranked.filter { range != null && it.first in range && matches(it.second.first, query) }
                val shown = if (descending) filtered else filtered.asReversed()

                if (done < REGIONS.size) {
                    LinearProgressIndicator(
                        progress = { done.toFloat() / REGIONS.size },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Bölgeler yükleniyor: $done/${REGIONS.size}", fontSize = 12.sp)
                }
                if (failed > 0) Text("$failed bölge okunamadı. Yenile ile tekrar dene.", color = Color.Red, fontSize = 12.sp)
                CountrySummary(shown.map { listOf(it.second.first) })

                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(shown) { (position, item) ->
                        val (region, trophies, note) = item
                        Row(Modifier.fillMaxWidth().card().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("$position.", fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${region.en} / ${region.tr}", fontWeight = FontWeight.Bold)
                                Text("🏆 " + if (mode == 0) shortNumber(trophies) else "$trophies")
                                Text(note, fontSize = 12.sp, color = Color.Gray)
                            }
                            Flag(region)
                        }
                    }
                }
            }
        }
    }
}

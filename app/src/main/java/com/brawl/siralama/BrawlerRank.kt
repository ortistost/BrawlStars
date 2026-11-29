package com.brawl.siralama

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable
fun BrawlerTotals(vm: MainViewModel, profiles: ProfileViewModel) {
    var open by remember { mutableStateOf(false) }
    Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("🏆 Karakter Sıralamaları") }
    if (open) {
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            AppTheme { Content(vm, profiles.brawlers) { open = false } }
        }
    }
}

/** Seçilen yerde bütün karakterlerin ilk 200'ü indirilir (karakter başına bir istek). */
@Composable
private fun Content(vm: MainViewModel, brawlers: List<Brawler>, onClose: () -> Unit) {
    var region by remember { mutableStateOf(GLOBAL) }
    var picking by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf<Map<Brawler, List<Player>>>(emptyMap()) }
    var done by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf(0) }
    var attempt by remember { mutableStateOf(0) }
    var players by remember { mutableStateOf(false) }
    var descending by remember { mutableStateOf(true) }

    LaunchedEffect(region, attempt, brawlers) {
        data = emptyMap()
        done = 0
        failed = 0
        val key = vm.apiKey.filterNot { it.isWhitespace() }
        val limiter = Semaphore(6)
        coroutineScope {
            brawlers.forEach { b ->
                launch {
                    limiter.withPermit {
                        try {
                            val list = BrawlApi.brawlerRankings(key, vm.useProxy, region.code, b.id)
                            data = data + (b to list)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failed++
                        }
                        done++
                    }
                }
            }
        }
    }

    // Global listede oyuncunun ülkesi API'de yok: o karakterin 254 bölge listesinde aranır.
    var find by remember(region, attempt) { mutableStateOf(false) }
    var homes by remember(region, attempt) { mutableStateOf<Map<Pair<Int, String>, Region>>(emptyMap()) }
    var checked by remember(region, attempt) { mutableStateOf(0) }
    var total by remember(region, attempt) { mutableStateOf(0) }
    var missed by remember(region, attempt) { mutableStateOf(0) }

    LaunchedEffect(region, attempt, find) {
        if (!find) return@LaunchedEffect
        val key = vm.apiKey.filterNot { it.isWhitespace() }
        val wanted = data.flatMap { (b, list) -> list.map { b.id to it } }
            .sortedByDescending { it.second.trophies }
            .take(200)
            .groupBy({ it.first }, { it.second.tag })
        total = wanted.size * REGIONS.size
        checked = 0
        missed = 0
        val limiter = Semaphore(6)
        wanted.forEach { (id, tags) ->
            coroutineScope {
                REGIONS.forEach { r ->
                    launch {
                        limiter.withPermit {
                            // Bu karakterin bütün oyuncuları bulunduysa istek atma.
                            if (tags.any { (id to it) !in homes }) {
                                try {
                                    val found = BrawlApi.brawlerRankings(key, vm.useProxy, r.code, id)
                                        .filter { it.tag in tags && (id to it.tag) !in homes }
                                    homes = homes + found.associate { (id to it.tag) to r }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    missed++
                                }
                            }
                            checked++
                        }
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
        Header("Karakter Sıralamaları", onClose, { attempt++ })
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Bölge: ${region.en} / ${region.tr} ▾")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !players, onClick = { players = false }, label = { Text("Toplam (ilk 200)") })
            FilterChip(selected = players, onClick = { players = true }, label = { Text("En iyi 200") })
        }
        SortButton(descending) { descending = !descending }
        val query = nameSearch("Savaşçı")
        if (done < brawlers.size) Text("Yükleniyor: $done/${brawlers.size}", fontSize = 12.sp)
        if (failed > 0) Text("$failed karakter okunamadı. Yenile ile tekrar dene.", fontSize = 12.sp)

        if (!players) {
            val ranked = remember(data) {
                data.filterValues { it.isNotEmpty() }
                    .map { (b, list) -> Triple(b, list.sumOf { it.trophies.toLong() }, list.size) }
                    .sortedByDescending { it.second }
                    .mapIndexed { i, t -> (i + 1) to t }
            }
            val filtered = ranked.filter { normalizeText(it.second.first.name).contains(query) }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(if (descending) filtered else filtered.asReversed()) { (position, t) ->
                    val (b, total, count) = t
                    Line(position, b, "Toplam ${shortNumber(total)}", "Ortalama ${total / count} · $count oyuncu")
                }
            }
        } else {
            val best = remember(data) {
                data.flatMap { (b, list) -> list.map { b to it } }
                    .sortedByDescending { it.second.trophies }
                    .take(200)
                    .mapIndexed { i, pair -> (i + 1) to pair }
            }
            val filtered = best.filter { normalizeText(it.second.first.name).contains(query) }
            if (region.code == GLOBAL.code && done == brawlers.size) {
                if (!find) {
                    Button(onClick = { find = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Oyuncuların ülkelerini bul (uzun sürer)")
                    }
                } else {
                    Text("Ülke taraması: $checked/$total", fontSize = 12.sp)
                    if (missed > 0) Text("$missed istek başarısız, bazı ülkeler eksik olabilir.", fontSize = 12.sp)
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(if (descending) filtered else filtered.asReversed()) { _, (position, pair) ->
                    val (b, p) = pair
                    Line(position, b, "${p.name} · 🏆 ${p.trophies}", 
                        if (region.code != GLOBAL.code) "${region.en} / ${region.tr}"
                        else homes[b.id to p.tag]?.let { "${it.en} / ${it.tr}" } ?: "Ülke: ?")
                }
            }
        }
    }

    if (picking) {
        var search by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Kapat") } },
            text = {
                Column {
                    OutlinedTextField(search, { search = it }, placeholder = { Text("🔍 Bul") }, singleLine = true)
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items((listOf(GLOBAL) + REGIONS).filter { matches(it, search) }) { r ->
                            Text(
                                "${r.en} / ${r.tr}",
                                Modifier.fillMaxWidth().clickable { region = r; picking = false }.padding(vertical = 10.dp),
                            )
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun Line(position: Int, brawler: Brawler, title: String, note: String) {
    Row(Modifier.fillMaxWidth().card().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$position.", fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp))
        BrawlerIcon(brawler.id, 44)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(brawler.name, fontWeight = FontWeight.Bold)
            Text(title)
            Text(note, fontSize = 12.sp)
        }
    }
}

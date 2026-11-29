package com.brawl.siralama

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Ekrandaki sıralamada hangi ülkeden kaç tane var, hangileri hiç yok. */
@Composable
fun CountrySummary(entries: List<List<Region>>) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("🌍 Ülke dağılımı") }
    if (!open) return

    val counts = entries.flatten().groupingBy { it }.eachCount()
    val present = counts.entries.sortedWith(compareByDescending<Map.Entry<Region, Int>> { it.value }.thenBy { it.key.en })
    val absent = REGIONS.filter { it !in counts }
    val unknown = entries.count { it.isEmpty() }

    AlertDialog(
        onDismissRequest = { open = false },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Kapat") } },
        title = { Text("${entries.size} sonuçta ${present.size} ülke") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(present) { (region, count) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Flag(region)
                        Spacer(Modifier.width(8.dp))
                        Text("${region.en} / ${region.tr}", modifier = Modifier.weight(1f))
                        Text("$count", fontWeight = FontWeight.Bold)
                    }
                }
                if (unknown > 0) item { Text("Bölgesi bilinmeyen: $unknown", color = Color.Gray) }
                item {
                    Text("Olmayanlar (${absent.size})", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
                }
                items(absent) { Text("${it.en} / ${it.tr}", fontSize = 13.sp, color = Color.Gray) }
            }
        },
    )
}

/** İsim araması: yazılan parça adın içinde geçiyorsa eşleşir. */
@Composable
fun nameSearch(label: String): String {
    var query by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text(label) },
        placeholder = { Text("🔍 Bul") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    return normalizeText(query.trim())
}

/** Tek karakter: seçilen yerin (Global ya da bir bölge) o karakterle ilk 200'ü. */
@Composable
fun BrawlerScreen(vm: MainViewModel, profiles: ProfileViewModel, brawler: Brawler) {
    var region by remember { mutableStateOf(GLOBAL) }
    var picking by remember { mutableStateOf(false) }
    var scan by remember { mutableStateOf(false) }
    var players by remember { mutableStateOf<List<Player>>(emptyList()) }
    var world by remember { mutableStateOf<Player?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var descending by rememberSaveable { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(region, attempt) {
        loading = true
        error = null
        players = emptyList()
        try {
            val key = vm.apiKey.filterNot { it.isWhitespace() }
            players = BrawlApi.brawlerRankings(key, vm.useProxy, region.code, brawler.id)
            if (region == GLOBAL) world = players.firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Bağlantı hatası"
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Header(brawler.name, { profiles.back() }, { attempt++ })
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrawlerIcon(brawler.id, 64)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Enderlik: ${profiles.rarities[brawler.id]?.name ?: "bilinmiyor"}")
                val top = world
                if (top != null) {
                    Text("Dünya 1.: ${top.name} · 🏆 ${top.trophies}", fontWeight = FontWeight.Bold)
                }
            }
        }
        Button(onClick = { scan = true }, modifier = Modifier.fillMaxWidth()) {
            Text("🏆 Ülke Gücü ve Ülke Sıralaması")
        }
        if (scan) ScanDialog(vm, brawler.name, "brawlers/${brawler.id}") { scan = false }
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Bölge: ${region.en} / ${region.tr} ▾")
        }
        val range = rankFilter(max = 200, showAll = false)
        SortButton(descending) {
            descending = !descending
            scope.launch { listState.scrollToItem(0) }
        }
        val wanted = nameSearch("Oyuncu adı")
        val filtered = if (range == null) emptyList() else players.filter {
            it.rank in range && normalizeText(it.name).contains(wanted)
        }
        val shown = if (descending) filtered else filtered.asReversed()

        val message = error
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            message != null -> Text(message, color = Color.Red)
            shown.isEmpty() -> Text("Sonuç yok.")
            else -> LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(shown) { player ->
                    PlayerRow(player.rank, player, region.takeIf { it != GLOBAL }, null, false, showHome = region != GLOBAL)
                }
            }
        }
    }

    if (picking) {
        var query by remember { mutableStateOf("") }
        val list = (listOf(GLOBAL) + REGIONS).filter { matches(it, query) }
        AlertDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Kapat") } },
            title = { Text("Bölge seç") },
            text = {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("🔍 Bul") },
                        singleLine = true,
                    )
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(list) { r ->
                            Row(
                                Modifier.fillMaxWidth().clickable { region = r; picking = false }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${r.en} / ${r.tr}", modifier = Modifier.weight(1f))
                                Flag(r)
                            }
                        }
                    }
                }
            },
        )
    }
}

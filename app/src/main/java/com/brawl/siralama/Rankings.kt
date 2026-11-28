package com.brawl.siralama

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

private const val MODE_TOP200 = 0
private const val MODE_FIRST = 1
private const val MODE_ONE = 2
private const val MODE_RANGE = 3
private const val MODE_ALL = 4

private data class Home(val region: Region, val rank: Int)
private data class Entry(val position: Int, val region: Region, val player: Player)

@Composable
private fun NumberField(value: String, label: String, max: Int, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { text ->
            // Sadece 1 ile max arası (ikisi de dahil) yazılabilir.
            val ok = text.isEmpty() ||
                (text.length <= 3 && text.all { it in '0'..'9' } && text.toInt() >= 1 && text.toInt() <= max)
            if (ok) onChange(text)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.width(110.dp),
    )
}

/** Filtre düğmelerini çizer, gösterilecek sıra aralığını döndürür (sayı eksikse null). */
@Composable
fun rankFilter(max: Int, showAll: Boolean): IntRange? {
    var mode by rememberSaveable { mutableStateOf(if (showAll) MODE_ALL else MODE_TOP200) }
    var first by rememberSaveable { mutableStateOf("10") }
    var one by rememberSaveable { mutableStateOf("100") }
    var from by rememberSaveable { mutableStateOf("10") }
    var to by rememberSaveable { mutableStateOf("15") }

    val options = buildList {
        if (showAll) add(MODE_ALL to "Tümü")
        add(MODE_TOP200 to "İlk 200")
        add(MODE_FIRST to "İlk x")
        add(MODE_ONE to "x.")
        add(MODE_RANGE to "x–y")
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (id, label) ->
            FilterChip(selected = mode == id, onClick = { mode = id }, label = { Text(label) })
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (mode) {
            MODE_FIRST -> NumberField(first, "İlk kaç", max) { first = it }
            MODE_ONE -> NumberField(one, "Kaçıncı", max) { one = it }
            MODE_RANGE -> {
                NumberField(from, "Baş", max) { from = it }
                NumberField(to, "Son", max) { to = it }
            }
        }
    }

    return when (mode) {
        MODE_ALL -> 1..max
        MODE_TOP200 -> 1..200
        MODE_FIRST -> first.toIntOrNull()?.let { 1..it }
        MODE_ONE -> one.toIntOrNull()?.let { it..it }
        else -> {
            val a = from.toIntOrNull()
            val b = to.toIntOrNull()
            if (a == null || b == null) null else minOf(a, b)..maxOf(a, b)
        }
    }
}

@Composable
fun Header(title: String, onBack: () -> Unit, onRefresh: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("← Geri") }
        Text(
            title,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onRefresh) { Text("Yenile") }
    }
}

@Composable
fun ScanStatus(vm: MainViewModel) {
    if (vm.scanning) {
        Text("Bölgeler yükleniyor: ${vm.scanned}/${REGIONS.size}", fontSize = 12.sp)
        LinearProgressIndicator(
            progress = { vm.scanned.toFloat() / REGIONS.size },
            modifier = Modifier.fillMaxWidth(),
        )
    } else if (vm.scanFailed > 0) {
        Text(
            "${vm.scanFailed} bölge okunamadı (${vm.scanError}). Yenile ile tekrar dene.",
            fontSize = 12.sp,
            color = Color.Red,
        )
    }
}

@Composable
fun SortButton(descending: Boolean, onToggle: () -> Unit) {
    OutlinedButton(onClick = onToggle) {
        Text(if (descending) "↓ Çoktan aza" else "↑ Azdan çoğa")
    }
}

/** Tek bölgenin toplam/ortalama kupası ve istenirse 254 bölge içindeki sırası. */
@Composable
private fun RegionStats(vm: MainViewModel, region: Region) {
    if (vm.players.isEmpty()) return
    val total = vm.players.sumOf { it.trophies.toLong() }
    val average = total.toDouble() / vm.players.size
    Text(
        "Toplam $total · Ortalama ${average.roundToLong()} · ${vm.players.size} oyuncu",
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
    )
    val complete = !vm.scanning && vm.boards.isNotEmpty() &&
        vm.boards.size + vm.scanFailed >= REGIONS.size
    when {
        vm.scanning -> ScanStatus(vm)
        complete -> {
            val all = remember(vm.boards) { strengths(vm.boards) }
            val byTotal = 1 + all.count { it.region != region && it.total > total }
            val byAverage = 1 + all.count { it.region != region && it.average > average }
            Text("Toplamda $byTotal. · Ortalamada $byAverage. (${all.size} bölge içinde)", fontSize = 13.sp)
            ScanStatus(vm)
        }
        else -> TextButton(onClick = { vm.loadStats() }) { Text("254 bölge içindeki sırasını göster") }
    }
}

@Composable
fun RankingScreen(vm: MainViewModel, region: Region) {
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Header("${region.en} / ${region.tr}", { vm.back() }, { vm.open(region, refresh = true) })
        val range = rankFilter(max = 200, showAll = false)
        var descending by rememberSaveable { mutableStateOf(true) }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val filtered = if (range == null) emptyList() else vm.players.filter { it.rank in range }
        val shown = if (descending) filtered else filtered.asReversed()
        SortButton(descending) {
            descending = !descending
            scope.launch { listState.scrollToItem(0) }
        }

        // Global'deki oyuncunun bölgesi ve o bölgedeki sırası.
        val homes = remember(vm.players, vm.boards) {
            val result = HashMap<String, Home>()
            if (region == GLOBAL) {
                val wanted = vm.players.map { it.tag }.toSet()
                REGIONS.forEach { r ->
                    vm.boards[r.code]?.forEach { p ->
                        if (p.tag in wanted) result[p.tag] = Home(r, p.rank)
                    }
                }
            }
            result
        }
        // Seçilen ülkenin oyuncuları kendi arasında 1'den numaralanır.
        val country = if (region == GLOBAL) countryFilter() else null
        val order = if (country == null) {
            null
        } else {
            vm.players.filter { homes[it.tag]?.region == country }.mapIndexed { i, p -> p.tag to (i + 1) }.toMap()
        }
        val visible = if (order == null) shown else shown.filter { it.tag in order }
        if (order != null) Text("Global ilk 200'de ${order.size} oyuncu, listede ${visible.size}", fontSize = 12.sp)
        if (region == GLOBAL) ScanStatus(vm) else RegionStats(vm, region)

        val error = vm.error
        when {
            vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Text(error, color = Color.Red, modifier = Modifier.padding(top = 24.dp))
            range == null -> Text("Sayı gir.", modifier = Modifier.padding(top = 24.dp))
            visible.isEmpty() -> Text("Bu aralıkta oyuncu yok.", modifier = Modifier.padding(top = 24.dp))
            else -> LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                items(visible) { player ->
                    val home = if (region == GLOBAL) homes[player.tag]?.region else region
                    PlayerRow(player.rank, player, home, homes[player.tag]?.rank, vm.scanning, order?.get(player.tag))
                }
            }
        }
    }
}

/** Her bölgeden tek oyuncu: o bölgenin 1.'si ya da 200.'sü, kupaya göre sıralı. */
@Composable
fun CompareScreen(vm: MainViewModel) {
    if (vm.power) {
        PowerScreen(vm)
        return
    }
    var place by rememberSaveable { mutableStateOf(1) }
    var descending by rememberSaveable { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun toTop() {
        scope.launch { listState.scrollToItem(0) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Header("Bölge kıyaslaması", { vm.back() }, { vm.openCompare(refresh = true) })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = place == 1, onClick = { place = 1; toTop() }, label = { Text("1.'ler") })
            FilterChip(selected = place == 200, onClick = { place = 200; toTop() }, label = { Text("200.'ler") })
            Spacer(Modifier.weight(1f))
            SortButton(descending) { descending = !descending; toTop() }
        }
        Button(onClick = { vm.openPower() }, modifier = Modifier.fillMaxWidth()) {
            Text("💪 Ülke Gücü (toplam / ortalama)")
        }
        val range = rankFilter(max = REGIONS.size, showAll = true)

        // Sıra numarası kupaya göredir (1 = en yüksek). Ok sadece gösterim yönünü değiştirir.
        val entries = remember(vm.boards, place) {
            REGIONS.mapNotNull { r ->
                vm.boards[r.code]?.firstOrNull { it.rank == place }?.let { r to it }
            }
                .sortedByDescending { it.second.trophies }
                .mapIndexed { i, pair -> Entry(i + 1, pair.first, pair.second) }
        }
        val query = regionSearch()
        val filtered = if (range == null) emptyList() else entries.filter { it.position in range && matches(it.region, query) }
        val shown = if (descending) filtered else filtered.asReversed()
        val without = vm.boards.values.count { list -> list.none { it.rank == place } }

        ScanStatus(vm)
        Text(
            "${entries.size} bölge sıralandı" +
                if (without > 0) " · $without bölgede $place. oyuncu yok" else "",
            fontSize = 12.sp,
            color = Color.Gray,
        )

        val error = vm.error
        when {
            error != null -> Text(error, color = Color.Red, modifier = Modifier.padding(top = 24.dp))
            range == null -> Text("Sayı gir.", modifier = Modifier.padding(top = 24.dp))
            shown.isEmpty() && !vm.scanning ->
                Text("Bu aralıkta sonuç yok.", modifier = Modifier.padding(top = 24.dp))
            else -> LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                items(shown) { entry ->
                    PlayerRow(entry.position, entry.player, entry.region, place, false)
                }
            }
        }
    }
}

@Composable
private fun PlayerRow(
    position: Int,
    player: Player,
    home: Region?,
    homeRank: Int?,
    searching: Boolean,
    inCountry: Int? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .border(2.dp, Color(0xFF111111), RoundedCornerShape(6.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$position.", fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
        AsyncImage(
            model = BrawlApi.iconUrl(player.iconId),
            contentDescription = "Profil ikonu",
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(player.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("🏆 ${player.trophies}", fontSize = 13.sp)
            Text(
                when {
                    home != null -> "${home.en} / ${home.tr} (${home.code})"
                    searching -> "Bölge aranıyor…"
                    else -> "Bölge bulunamadı"
                },
                fontSize = 12.sp,
                color = Color.Gray,
            )
            if (homeRank != null) {
                Text("Ülkesinde/bölgesinde $homeRank.", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(6.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Flag(home)
            if (inCountry != null) Text("$inCountry.", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

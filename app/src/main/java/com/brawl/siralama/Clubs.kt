package com.brawl.siralama

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import kotlin.math.roundToLong

data class ClubRow(
    val tag: String,
    val name: String,
    val badgeId: Int,
    val trophies: Int,
    val memberCount: Int,
    val rank: Int,
)

data class Member(
    val tag: String,
    val name: String,
    val nameColor: String,
    val role: String,
    val trophies: Int,
    val iconId: Int,
)

data class Club(
    val tag: String,
    val name: String,
    val description: String,
    val badgeId: Int,
    val trophies: Int,
    val requiredTrophies: Int,
    val members: List<Member>,
)

private fun parseClubRows(body: String): List<ClubRow> {
    val items = JSONObject(body).getJSONArray("items")
    return (0 until items.length()).map { i ->
        val o = items.getJSONObject(i)
        ClubRow(
            o.getString("tag"), o.optString("name"), o.optInt("badgeId"),
            o.optInt("trophies"), o.optInt("memberCount"), o.optInt("rank", i + 1),
        )
    }
}

private fun parseClub(body: String): Club {
    val c = JSONObject(body)
    val array = c.getJSONArray("members")
    val members = (0 until array.length()).map { i ->
        val m = array.getJSONObject(i)
        Member(
            m.getString("tag"), m.optString("name"), m.optString("nameColor"), m.optString("role"),
            m.optInt("trophies"), m.optJSONObject("icon")?.optInt("id") ?: 0,
        )
    }
    return Club(
        c.getString("tag"), c.optString("name"), c.optString("description"), c.optInt("badgeId"),
        c.optInt("trophies"), c.optInt("requiredTrophies"), members,
    )
}

class ClubViewModel : ViewModel() {
    var region by mutableStateOf<Region?>(null)
        private set
    var rows by mutableStateOf<List<ClubRow>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    var clubTag by mutableStateOf<String?>(null)
        private set
    var club by mutableStateOf<Club?>(null)
        private set
    var clubError by mutableStateOf<String?>(null)
        private set

    private var listJob: Job? = null
    private var clubJob: Job? = null
    var compare by mutableStateOf(false)
        private set
    /** Bölge kodu -> o bölgenin ilk 200 kulübü. 10 dakika hafızada tutulur. */
    var boards by mutableStateOf<Map<String, List<ClubRow>>>(emptyMap())
        private set
    var scanning by mutableStateOf(false)
        private set
    var scanned by mutableStateOf(0)
        private set
    var scanFailed by mutableStateOf(0)
        private set

    val active: Boolean get() = region != null || compare || clubTag != null

    private var scanJob: Job? = null
    private var boardsTime = 0L
    private var key = ""
    private var proxy = true

    fun openCompare(apiKey: String, useProxy: Boolean) {
        key = apiKey.filterNot { it.isWhitespace() }
        proxy = useProxy
        compare = true
        error = null
        if (key.isEmpty()) error = "Önce API key gir" else loadAll(false)
    }

    /** Hafızada olmayan bütün bölgelerin kulüp sıralamalarını indirir. */
    fun loadAll(refresh: Boolean) {
        scanJob?.cancel()
        if (refresh || System.currentTimeMillis() - boardsTime > 10 * 60 * 1000) {
            boards = emptyMap()
            boardsTime = System.currentTimeMillis()
        }
        val missing = REGIONS.filter { it.code !in boards }
        scanned = REGIONS.size - missing.size
        scanFailed = 0
        scanning = true
        scanJob = viewModelScope.launch {
            val limiter = Semaphore(6)
            coroutineScope {
                missing.forEach { target ->
                    launch {
                        limiter.withPermit {
                            try {
                                val list = fetch(target)
                                boards = boards + (target.code to list)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: ApiException) {
                                if (e.status == 404) boards = boards + (target.code to emptyList<ClubRow>())
                                else scanFailed++
                            } catch (e: Exception) {
                                scanFailed++
                            }
                            scanned++
                        }
                    }
                }
            }
            scanning = false
        }
    }

    private suspend fun fetch(target: Region): List<ClubRow> =
        parseClubRows(BrawlApi.get(key, proxy, "rankings/${target.code}/clubs?limit=200"))

    /** Kulüp birden fazla bölgenin listesinde olabilir; hepsi (bölge, sıra) olarak döner. */
    fun homes(tag: String): List<Pair<Region, Int>> =
        REGIONS.mapNotNull { r -> boards[r.code]?.firstOrNull { it.tag == tag }?.let { r to it.rank } }

    fun openRegion(apiKey: String, useProxy: Boolean, target: Region) {
        key = apiKey.filterNot { it.isWhitespace() }
        proxy = useProxy
        listJob?.cancel()
        scanJob?.cancel()
        scanning = false
        region = target
        rows = emptyList()
        error = null
        if (key.isEmpty()) {
            loading = false
            error = "Önce API key gir"
            return
        }
        loading = true
        listJob = viewModelScope.launch {
            try {
                rows = fetch(target)
                if (target == GLOBAL) loadAll(false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Bağlantı hatası"
            }
            loading = false
        }
    }

    /** Etiketle (arama ya da profil üzerinden) kulüp açar. */
    fun openByTag(apiKey: String, useProxy: Boolean, tag: String) {
        key = apiKey.filterNot { it.isWhitespace() }
        proxy = useProxy
        openClub(tag)
    }

    fun refreshList() {
        boardsTime = 0L // Global'de bölge verileri de yenilensin
        region?.let { openRegion(key, proxy, it) }
    }

    fun openClub(tag: String) {
        clubJob?.cancel()
        clubTag = tag
        club = null
        clubError = null
        clubJob = viewModelScope.launch {
            try {
                // Etiketteki # adreste %23 olarak yazılır.
                club = parseClub(BrawlApi.get(key, proxy, "clubs/%23" + tag.removePrefix("#")))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                clubError = e.message ?: "Bağlantı hatası"
            }
        }
    }

    fun back() {
        if (clubTag != null) {
            clubJob?.cancel()
            clubTag = null
            return
        }
        listJob?.cancel()
        scanJob?.cancel()
        scanning = false
        if (region != null) region = null else compare = false
    }
}

/** Bölge adı araması (İngilizce ve Türkçe). */
@Composable
fun regionSearch(): String {
    var query by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Search / Ara") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    return query
}

fun matches(region: Region, query: String): Boolean {
    val q = normalizeText(query.trim())
    return q.isEmpty() || normalizeText(region.en).contains(q) || normalizeText(region.tr).contains(q)
}

// <c1>..<c9> için yaklaşık renkler.
private val PRESETS = listOf(
    0xFF4DA6FF, 0xFF5CE65C, 0xFF4DE6E6, 0xFFFF5C5C, 0xFFE680FF,
    0xFFFFE14D, 0xFFFF9F40, 0xFFFF8AC2, 0xFFFFFFFF,
)
private val TAG = Regex("<c([0-9a-fA-F]{6}|[1-9])>|</?c[^>]*>")

/** Kulüp adındaki <cRRGGBB>…</c> gibi renk kodlarını renkli yazıya çevirir. */
private fun colorName(raw: String): Pair<AnnotatedString, Boolean> {
    var color: Color? = null
    var colored = false
    var start = 0
    val text = buildAnnotatedString {
        fun add(part: String) {
            if (part.isEmpty()) return
            val current = color
            if (current == null) {
                append(part)
            } else {
                colored = true
                withStyle(SpanStyle(color = current)) { append(part) }
            }
        }
        TAG.findAll(raw).forEach { match ->
            add(raw.substring(start, match.range.first))
            val code = match.groupValues[1]
            color = when (code.length) {
                6 -> Color(0xFF000000 or code.toLong(16))
                1 -> Color(PRESETS[code.toInt() - 1])
                else -> null
            }
            start = match.range.last + 1
        }
        add(raw.substring(start))
    }
    return text to colored
}

/** Oyuncu isim rengi API'den "0xffRRGGBB" biçiminde gelir. */
private fun memberColor(value: String): Color? {
    val argb = value.removePrefix("0x").toLongOrNull(16) ?: return null
    return if (argb == 0xFFFFFFFFL) null else Color(argb.toInt())
}

/** Renkli isimler okunabilsin diye koyu zemine yazılır. */
@Composable
private fun Name(text: AnnotatedString, color: Color?, colored: Boolean) {
    Text(
        text,
        color = color ?: if (colored) Color.White else Color(0xFF111111),
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = if (colored) {
            Modifier.background(Color(0xFF222222), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp)
        } else {
            Modifier
        },
    )
}

@Composable
private fun ClubBadge(badgeId: Int, size: Int) {
    AsyncImage(
        model = "https://cdn.brawlify.com/club-badges/regular/$badgeId.png",
        contentDescription = "Kulüp logosu",
        modifier = Modifier.size(size.dp),
    )
}

private fun roleName(role: String) = when (role) {
    "president" -> "Başkan"
    "vicePresident" -> "Başkan Yardımcısı"
    "senior" -> "Kıdemli"
    "member" -> "Üye"
    else -> role
}

private val CARD = Modifier.fillMaxWidth().border(2.dp, Color(0xFF111111), RoundedCornerShape(6.dp))

@Composable
fun ClubScreen(vm: MainViewModel, clubs: ClubViewModel) {
    // Kulüpten geri dönünce liste aynı yerde ve aynı filtreyle kalır.
    val holder = rememberSaveableStateHolder()
    val region = clubs.region
    when {
        clubs.clubTag != null -> ClubDetail(clubs)
        region != null -> holder.SaveableStateProvider("liste-${region.code}") { ClubRanking(clubs, region) }
        else -> holder.SaveableStateProvider("kiyas") { ClubCompare(clubs) }
    }
}

@Composable
private fun ClubScanStatus(clubs: ClubViewModel) {
    if (clubs.scanning) {
        Text("Bölgeler yükleniyor: ${clubs.scanned}/${REGIONS.size}", fontSize = 12.sp)
        LinearProgressIndicator(
            progress = { clubs.scanned.toFloat() / REGIONS.size },
            modifier = Modifier.fillMaxWidth(),
        )
    } else if (clubs.scanFailed > 0) {
        Text("${clubs.scanFailed} bölge okunamadı. Yenile ile tekrar dene.", fontSize = 12.sp, color = Color.Red)
    }
}

/** Her bölgeden tek kulüp: o bölgenin 1.'si ya da 200.'sü, kupaya göre sıralı. */
@Composable
private fun ClubCompare(clubs: ClubViewModel) {
    var place by rememberSaveable { mutableStateOf(1) }
    var descending by rememberSaveable { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun toTop() {
        scope.launch { listState.scrollToItem(0) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Header("Ülke Sıralaması", { clubs.back() }, { clubs.loadAll(true) })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = place == 1, onClick = { place = 1; toTop() }, label = { Text("1.'ler") })
            FilterChip(selected = place == 200, onClick = { place = 200; toTop() }, label = { Text("200.'ler") })
            Spacer(Modifier.weight(1f))
            SortButton(descending) { descending = !descending; toTop() }
        }
        val range = rankFilter(max = REGIONS.size, showAll = true)
        val query = regionSearch()

        val entries = remember(clubs.boards, place) {
            REGIONS.mapNotNull { r -> clubs.boards[r.code]?.firstOrNull { it.rank == place }?.let { r to it } }
                .sortedByDescending { it.second.trophies }
                .mapIndexed { i, pair -> (i + 1) to pair }
        }
        val filtered = if (range == null) emptyList()
        else entries.filter { it.first in range && matches(it.second.first, query) }
        val shown = if (descending) filtered else filtered.asReversed()

        CountrySummary(shown.map { listOf(it.second.first) })
        ClubScanStatus(clubs)
        Text("${entries.size} bölge sıralandı", fontSize = 12.sp, color = Color.Gray)

        val error = clubs.error
        when {
            error != null -> Text(error, color = Color.Red)
            range == null -> Text("Sayı gir.")
            shown.isEmpty() && !clubs.scanning -> Text("Bu aralıkta sonuç yok.")
            else -> LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(shown) { (position, pair) ->
                    val (r, row) = pair
                    ClubCard(position, row, { clubs.openClub(row.tag) }) {
                        Text("${r.en} / ${r.tr} (${r.code})", fontSize = 12.sp, color = Color.Gray)
                        Text("Bölgesinde $place.", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClubCard(
    position: Int,
    row: ClubRow,
    onClick: () -> Unit,
    inCountry: Int? = null,
    extra: @Composable () -> Unit,
) {
    Row(CARD.clickable(onClick = onClick).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$position.", fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
        ClubBadge(row.badgeId, 44)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            val (name, colored) = colorName(row.name)
            Name(name, null, colored)
            Text("🏆 ${row.trophies}", fontSize = 13.sp)
            extra()
        }
        if (inCountry != null) Text("$inCountry.", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ClubRanking(clubs: ClubViewModel, region: Region) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var descending by rememberSaveable { mutableStateOf(true) }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Header("Kulüpler: ${region.en} / ${region.tr}", { clubs.back() }, { clubs.refreshList() })
        val range = rankFilter(max = 200, showAll = false)
        SortButton(descending) {
            descending = !descending
            scope.launch { listState.scrollToItem(0) }
        }
        if (region == GLOBAL) ClubScanStatus(clubs)
        val filtered = if (range == null) emptyList() else clubs.rows.filter { it.rank in range }
        val country = if (region == GLOBAL) countryFilter() else null
        // Seçilen ülkenin kulüpleri kendi arasında 1'den numaralanır.
        val order = remember(clubs.boards, clubs.rows, country) {
            if (country == null) {
                null
            } else {
                val inBoard = clubs.boards[country.code].orEmpty().map { it.tag }.toSet()
                clubs.rows.filter { it.tag in inBoard }.mapIndexed { i, c -> c.tag to (i + 1) }.toMap()
            }
        }
        var nameQuery by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(
            value = nameQuery,
            onValueChange = { nameQuery = it },
            label = { Text("Kulüp adı") },
            placeholder = { Text("Search / Ara") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val wanted = normalizeText(nameQuery.trim())
        val sorted = if (descending) filtered else filtered.asReversed()
        val shown = sorted
            .filter { order == null || it.tag in order }
            .filter { wanted.isEmpty() || normalizeText(it.name.replace(Regex("<[^>]*>"), "")).contains(wanted) }
        if (order != null) Text("Global ilk 200'de ${order.size} kulüp, listede ${shown.size}", fontSize = 12.sp)

        if (region == GLOBAL) {
            // Bir kulüp birden fazla listede olabildiği için her listesi ayrı sayılır.
            val byTag = remember(clubs.boards) {
                val result = HashMap<String, MutableList<Region>>()
                REGIONS.forEach { r ->
                    clubs.boards[r.code]?.forEach { result.getOrPut(it.tag) { mutableListOf() }.add(r) }
                }
                result
            }
            CountrySummary(shown.map { byTag[it.tag].orEmpty() })
        }

        val error = clubs.error
        when {
            clubs.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Text(error, color = Color.Red, modifier = Modifier.padding(top = 24.dp))
            range == null -> Text("Sayı gir.", modifier = Modifier.padding(top = 24.dp))
            shown.isEmpty() -> Text("Bu aralıkta kulüp yok.", modifier = Modifier.padding(top = 24.dp))
            else -> LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                items(shown) { row ->
                    ClubCard(row.rank, row, { clubs.openClub(row.tag) }, order?.get(row.tag)) {
                        Text("${row.memberCount} üye", fontSize = 12.sp, color = Color.Gray)
                        if (region == GLOBAL) {
                            // Filtre açıksa sadece seçilen ülke, değilse kulübün göründüğü listeler.
                            val all = remember(clubs.boards, row.tag) { clubs.homes(row.tag) }
                            val list = if (country == null) all else all.filter { it.first == country }
                            if (list.isEmpty()) {
                                Text(
                                    if (clubs.scanning) "Bölge aranıyor…" else "Bölge bulunamadı",
                                    fontSize = 12.sp,
                                    color = Color.Gray,
                                )
                            } else {
                                list.take(3).forEach { (r, rank) ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Flag(r)
                                        Spacer(Modifier.width(6.dp))
                                        Text("${r.en} / ${r.tr} · $rank.", fontSize = 12.sp)
                                    }
                                }
                                if (list.size > 3) Text("+${list.size - 3} liste daha", fontSize = 12.sp, color = Color.Gray)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClubDetail(clubs: ClubViewModel) {
    var descending by rememberSaveable { mutableStateOf(true) }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Header("Kulüp", { clubs.back() }, { clubs.clubTag?.let { clubs.openClub(it) } })
        val club = clubs.club
        val error = clubs.clubError
        if (error != null) {
            Text(error, color = Color.Red)
        } else if (club == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val sorted = club.members.sortedByDescending { it.trophies }
            val members = if (descending) sorted.mapIndexed { i, m -> (i + 1) to m }
            else sorted.mapIndexed { i, m -> (i + 1) to m }.asReversed()
            val president = sorted.firstOrNull { it.role == "president" }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Column(CARD.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ClubBadge(club.badgeId, 64)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                val (name, colored) = colorName(club.name)
                                Name(name, null, colored)
                                Text(club.tag, fontSize = 12.sp, color = Color.Gray)
                                Text("Toplam kupa: ${club.trophies}", fontWeight = FontWeight.Bold)
                            }
                        }
                        if (club.description.isNotBlank()) Text(club.description, fontSize = 13.sp)
                        Text("Üye sayısı: ${club.members.size} · Giriş şartı: ${club.requiredTrophies}")
                        if (president != null) Text("👑 Başkan: ${president.name} · ${president.trophies}")
                        if (sorted.isNotEmpty()) {
                            Extreme("En yüksek", sorted.first())
                            Extreme("En düşük", sorted.last())
                            Text("Ortalama: ${sorted.map { it.trophies }.average().roundToLong()}")
                        }
                    }
                }
                item { SortButton(descending) { descending = !descending } }
                itemsIndexed(members) { _, (position, member) ->
                    Row(CARD.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$position.", fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp))
                        AsyncImage(
                            model = BrawlApi.iconUrl(member.iconId),
                            contentDescription = "Profil ikonu",
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            val color = memberColor(member.nameColor)
                            Name(AnnotatedString(member.name), color, color != null)
                            Text(roleName(member.role), fontSize = 12.sp, color = Color.Gray)
                        }
                        Text("🏆 ${member.trophies}", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

/** En yüksek / en düşük üye satırı, sağda rolü. */
@Composable
private fun Extreme(label: String, member: Member) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("$label: ${member.trophies} (${member.name})", modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(roleName(member.role), fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

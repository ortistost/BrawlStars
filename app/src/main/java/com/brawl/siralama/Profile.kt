package com.brawl.siralama

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

data class Brawler(val id: Int, val name: String)

data class OwnedBrawler(
    val id: Int,
    val name: String,
    val trophies: Int,
    val highest: Int,
    val power: Int,
    val rank: Int,
    val prestige: Int?,
    val maxStreak: Int?,
)

data class Profile(
    val tag: String,
    val name: String,
    val iconId: Int,
    val trophies: Int,
    val highest: Int,
    val prestige: Int?,
    val showdown: Int,
    val team: Int,
    val maxStreak: Int?,
    val recordPoints: Int?,
    val clubTag: String?,
    val clubName: String?,
    val brawlers: List<OwnedBrawler>,
    val fields: String,
)

/** API'de olmayan alan 0 sayılmasın diye null döner. */
private fun JSONObject.intOrNull(vararg names: String): Int? =
    names.firstOrNull { has(it) }?.let { optInt(it) }

private fun parseProfile(body: String): Profile {
    val o = JSONObject(body)
    val array = o.getJSONArray("brawlers")
    val owned = (0 until array.length()).map { i ->
        val b = array.getJSONObject(i)
        OwnedBrawler(
            b.getInt("id"), b.optString("name"), b.optInt("trophies"), b.optInt("highestTrophies"),
            b.optInt("power"), b.optInt("rank"),
            b.intOrNull("prestigeLevel"), b.intOrNull("maxWinStreak"),
        )
    }
    val club = o.optJSONObject("club")?.takeIf { it.has("tag") }
    return Profile(
        tag = o.getString("tag"),
        name = o.optString("name"),
        iconId = o.optJSONObject("icon")?.optInt("id") ?: 0,
        trophies = o.optInt("trophies"),
        highest = o.optInt("highestTrophies"),
        prestige = o.intOrNull("totalPrestigeLevel"),
        showdown = o.optInt("soloVictories") + o.optInt("duoVictories"),
        team = o.optInt("3vs3Victories"),
        maxStreak = o.intOrNull("maxWinStreak") ?: owned.mapNotNull { it.maxStreak }.maxOrNull(),
        recordPoints = o.intOrNull("recordPoints", "totalRecordPoints"),
        clubTag = club?.optString("tag"),
        clubName = club?.optString("name"),
        brawlers = owned,
        fields = o.keys().asSequence().joinToString(", "),
    )
}

/** Yazılan etiketi temizler: # ve boşluklar atılır, O harfi 0 yapılır. */
fun cleanTag(text: String): String =
    text.uppercase().replace('O', '0').filter { it in 'A'..'Z' || it in '0'..'9' }

class ProfileViewModel : ViewModel() {
    var searching by mutableStateOf(false)
    var tag by mutableStateOf<String?>(null)
        private set
    var profile by mutableStateOf<Profile?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var brawlers by mutableStateOf<List<Brawler>>(emptyList())
        private set
    var brawlerError by mutableStateOf<String?>(null)
        private set

    val active: Boolean get() = searching || tag != null

    private var job: Job? = null

    fun loadBrawlers(apiKey: String, proxy: Boolean) {
        if (brawlers.isNotEmpty()) return
        val key = apiKey.filterNot { it.isWhitespace() }
        if (key.isEmpty()) {
            brawlerError = "Önce API key gir"
            return
        }
        brawlerError = null
        viewModelScope.launch {
            try {
                val items = JSONObject(BrawlApi.get(key, proxy, "brawlers")).getJSONArray("items")
                brawlers = (0 until items.length()).map { i ->
                    val b = items.getJSONObject(i)
                    Brawler(b.getInt("id"), b.optString("name"))
                }.sortedBy { it.name }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                brawlerError = e.message ?: "Bağlantı hatası"
            }
        }
    }

    fun open(apiKey: String, proxy: Boolean, rawTag: String) {
        val clean = cleanTag(rawTag)
        if (clean.isEmpty()) return
        loadBrawlers(apiKey, proxy)
        job?.cancel()
        tag = clean
        profile = null
        error = null
        val key = apiKey.filterNot { it.isWhitespace() }
        if (key.isEmpty()) {
            error = "Önce API key gir"
            return
        }
        job = viewModelScope.launch {
            try {
                profile = parseProfile(BrawlApi.get(key, proxy, "players/%23$clean"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Bağlantı hatası"
            }
        }
    }

    fun back() {
        if (tag != null) {
            job?.cancel()
            tag = null
        } else {
            searching = false
        }
    }
}

@Composable
fun ProfileScreens(vm: MainViewModel, profiles: ProfileViewModel, clubs: ClubViewModel) {
    if (profiles.tag != null) ProfileScreen(vm, profiles, clubs) else SearchScreen(vm, profiles, clubs)
}

@Composable
private fun SearchScreen(vm: MainViewModel, profiles: ProfileViewModel, clubs: ClubViewModel) {
    var text by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        TextButton(onClick = { profiles.back() }) { Text("← Geri") }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Etiket (#XXXX)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { profiles.open(vm.apiKey, vm.useProxy, text) },
                modifier = Modifier.weight(1f),
            ) { Text("Hesap ara") }
            Button(
                onClick = {
                    val clean = cleanTag(text)
                    if (clean.isNotEmpty()) clubs.openByTag(vm.apiKey, vm.useProxy, "#$clean")
                },
                modifier = Modifier.weight(1f),
            ) { Text("Kulüp ara") }
        }
    }
}

@Composable
fun BrawlerIcon(id: Int, size: Int) {
    AsyncImage(
        model = "https://cdn.brawlify.com/brawlers/borders/$id.png",
        contentDescription = "Karakter",
        modifier = Modifier.size(size.dp),
    )
}

@Composable
private fun BrawlerCell(brawler: Brawler, line: String?, faded: Boolean, onClick: (() -> Unit)?) {
    Column(
        Modifier
            .border(1.dp, Color(0xFFCCCCCC), RoundedCornerShape(8.dp))
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .alpha(if (faded) 0.35f else 1f)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrawlerIcon(brawler.id, 56)
        Text(brawler.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line != null) Text(line, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** Ana ekrandaki Karakterler sekmesi. */
@Composable
fun BrawlerList(vm: MainViewModel, profiles: ProfileViewModel) {
    LaunchedEffect(vm.apiKey.isBlank()) { profiles.loadBrawlers(vm.apiKey, vm.useProxy) }
    val error = profiles.brawlerError
    if (profiles.brawlers.isEmpty()) {
        Column {
            Text(error ?: "Karakterler yükleniyor…")
            if (error != null) {
                TextButton(onClick = { profiles.loadBrawlers(vm.apiKey, vm.useProxy) }) { Text("Tekrar dene") }
            }
        }
    } else {
        Text("${profiles.brawlers.size} karakter", fontWeight = FontWeight.Bold)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(84.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(profiles.brawlers) { BrawlerCell(it, null, false, null) }
        }
    }
}

@Composable
private fun ProfileScreen(vm: MainViewModel, profiles: ProfileViewModel, clubs: ClubViewModel) {
    var picked by remember { mutableStateOf<OwnedBrawler?>(null) }
    var showFields by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Header("Profil", { profiles.back() }, { profiles.open(vm.apiKey, vm.useProxy, profiles.tag.orEmpty()) })
        val p = profiles.profile
        val error = profiles.error
        if (error != null) {
            Text(error, color = Color.Red)
        } else if (p == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val owned = p.brawlers.associateBy { it.id }
            // Karakter listesi henüz gelmediyse sadece sahip olunanlar gösterilir.
            val all = profiles.brawlers.ifEmpty { p.brawlers.map { Brawler(it.id, it.name) } }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(84.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = BrawlApi.iconUrl(p.iconId),
                                contentDescription = "Profil ikonu",
                                modifier = Modifier.size(64.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(p.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text(p.tag, fontSize = 12.sp, color = Color.Gray)
                            }
                        }
                        val clubTag = p.clubTag
                        if (clubTag != null) {
                            OutlinedButton(onClick = { clubs.openByTag(vm.apiKey, vm.useProxy, clubTag) }) {
                                Text("Kulüp: ${p.clubName} ›")
                            }
                        } else {
                            Text("Kulüpte değil")
                        }
                        Stat("Toplam kupa", "${p.trophies}")
                        Stat("En yüksek kupa", "${p.highest}")
                        Stat("Prestij", p.prestige?.toString())
                        Stat("Hesaplaşma zaferi", "${p.showdown}")
                        Stat("3'e 3 zaferi", "${p.team}")
                        Stat("Maks. kazanma serisi", p.maxStreak?.toString())
                        Stat("Rekor puanı", p.recordPoints?.toString())
                        val max = p.brawlers.maxByOrNull { it.trophies }
                        val min = p.brawlers.minByOrNull { it.trophies }
                        if (max != null) Stat("En çok kupalı", "${max.name} · ${max.trophies}")
                        if (min != null) Stat("En az kupalı", "${min.name} · ${min.trophies}")
                        TextButton(onClick = { showFields = !showFields }) { Text("API alanları") }
                        if (showFields) Text(p.fields, fontSize = 11.sp, color = Color.Gray)
                        Text("Karakterler: ${p.brawlers.size}/${all.size}", fontWeight = FontWeight.Bold)
                    }
                }
                items(all) { brawler ->
                    val mine = owned[brawler.id]
                    BrawlerCell(
                        brawler,
                        mine?.let { "🏆 ${it.trophies}" },
                        mine == null,
                        mine?.let { { picked = it } },
                    )
                }
            }
        }
    }

    val brawler = picked
    if (brawler != null) {
        AlertDialog(
            onDismissRequest = { picked = null },
            confirmButton = { TextButton(onClick = { picked = null }) { Text("Kapat") } },
            title = { Text(brawler.name) },
            text = {
                Column {
                    BrawlerIcon(brawler.id, 72)
                    Stat("Kupa", "${brawler.trophies}")
                    Stat("En yüksek", "${brawler.highest}")
                    Stat("Güç", "${brawler.power}")
                    Stat("Kademe", "${brawler.rank}")
                    Stat("Prestij", brawler.prestige?.toString())
                    Stat("Maks. seri", brawler.maxStreak?.toString())
                }
            },
        )
    }
}

@Composable
private fun Stat(label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = Color.Gray, modifier = Modifier.weight(1f))
        Text(value ?: "API'de yok", fontWeight = FontWeight.Bold)
    }
}

/** Global sıralamalarda ülke seçimi. "Sadece o" açıksa seçilen ülkeyi döndürür. */
@Composable
fun countryFilter(): Region? {
    var text by rememberSaveable { mutableStateOf("") }
    var only by rememberSaveable { mutableStateOf(false) }
    val found = if (text.isBlank()) emptyList() else REGIONS.filter { matches(it, text) }
    val q = normalizeText(text.trim())
    val exact = found.firstOrNull { normalizeText(it.en) == q || normalizeText(it.tr) == q }
    val chosen = exact ?: found.firstOrNull()

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("Ülke ara") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        FilterChip(selected = only, onClick = { only = !only }, label = { Text("Sadece o") })
    }
    if (exact == null && found.size > 1) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            found.take(8).forEach { r -> AssistChip(onClick = { text = r.en }, label = { Text(r.en) }) }
        }
    }
    if (chosen != null) Text("Seçili: ${chosen.en} / ${chosen.tr}", fontSize = 12.sp)
    return if (only) chosen else null
}

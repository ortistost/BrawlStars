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
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.OffsetDateTime
import java.time.Instant
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items as columnItems
import java.util.Locale
import org.json.JSONArray
import okhttp3.Request
import okhttp3.OkHttpClient
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.LazyColumn
import android.content.Context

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
    val gadgets: List<String>,
    val starPowers: List<String>,
    val gears: List<String>,
    val hypers: List<String>,
    val buffies: List<String>,
)

data class Profile(
    val tag: String,
    val name: String,
    val iconId: Int,
    val trophies: Int,
    val highest: Int,
    val prestige: Int?,
    val solo: Int,
    val duo: Int,
    val team: Int,
    val seasonRank: String?,
    val bestRank: String?,
    val maxStreak: Int?,
    val clubTag: String?,
    val clubName: String?,
    val brawlers: List<OwnedBrawler>,
    val fields: String,
    val bestElo: Int?,
    val seasonElo: Int?,
    val expLevel: Int?,
    val expPoints: Int?,
    val fame: String?,
    val nowRank: String?,
)

data class Rarity(val order: Int, val name: String)

/** Oyuna henüz gelmemiş karakterler gösterilmez. */
private val HIDDEN = setOf("RUBY", "REY")

private val ROLES = mapOf(
    "tank" to "Tank", "damage dealer" to "Yüksek Hasar", "assassin" to "Suikastçı",
    "marksman" to "Keskin Nişancı", "artillery" to "Atıcı", "support" to "Destek", "controller" to "Kontrol",
)

private val RARITIES = mapOf(
    "common" to Rarity(0, "Başlangıç"),
    "starting" to Rarity(0, "Başlangıç"),
    "rare" to Rarity(1, "Nadir"),
    "super rare" to Rarity(2, "Süper Nadir"),
    "epic" to Rarity(3, "Epik"),
    "mythic" to Rarity(4, "Gizemli"),
    "legendary" to Rarity(5, "Efsanevi"),
    "ultra legendary" to Rarity(6, "Ultra Efsanevi"),
)

private suspend fun fetchRarities(): Map<Int, Rarity> = withContext(Dispatchers.IO) {
    val client = OkHttpClient()
    for (url in listOf("https://api.brawlapi.com/v1/brawlers", "https://api.brawlify.com/v1/brawlers")) {
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val array = JSONObject(response.body?.string().orEmpty()).getJSONArray("list")
                val result = HashMap<Int, Rarity>()
                for (i in 0 until array.length()) {
                    val b = array.getJSONObject(i)
                    val name = b.optJSONObject("rarity")?.optString("name").orEmpty()
                    val rarity = RARITIES[name.lowercase(Locale.ROOT)]
                    val role = b.optJSONObject("class")?.optString("name").orEmpty()
                    val roleTr = ROLES[role.lowercase(Locale.ROOT)] ?: role
                    if (rarity != null) {
                        result[b.getInt("id")] =
                            if (roleTr.isBlank() || roleTr == "Unknown") rarity
                            else rarity.copy(name = "${rarity.name} · $roleTr")
                    }
                }
                if (result.isNotEmpty()) return@withContext result
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sıradaki adresi dene.
        }
    }
    emptyMap<Int, Rarity>()
}

private fun JSONObject.names(field: String): List<String> {
    val array = optJSONArray(field) ?: return emptyList()
    return (0 until array.length()).mapNotNull { array.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
}

/** "buffies" alanı varsa açık olanların adları. */
private fun JSONObject.buffies(): List<String> {
    val o = optJSONObject("buffies") ?: return names("buffies")
    return o.keys().asSequence().filter { o.optBoolean(it) }.map {
        when (it) {
            "gadget" -> "Aksesuar"
            "starPower" -> "Yıldız Gücü"
            "hyperCharge" -> "Hiperşarj"
            else -> it
        }
    }.toList()
}

private val RANK_WORDS = listOf(
    "bronze" to "Bronz", "silver" to "Gümüş", "gold" to "Altın", "diamond" to "Elmas",
    "mythic" to "Gizemli", "legendary" to "Efsanevi", "masters" to "Ustalar",
)

/** Ranked adı ve elosu, örn. "Efsanevi I · 4800 elo". Alan yoksa null. */
private fun JSONObject.ranked(prefix: String): String? {
    var name = optString("${prefix}RankName")
    RANK_WORDS.forEach { (en, tr) -> name = name.replace(en, tr, ignoreCase = true) }
    val elo = intOrNull("${prefix}Elo")
    if (name.isBlank() && elo == null) return null
    return listOfNotNull(name.ifBlank { null }, elo?.let { "$it elo" }).joinToString(" · ")
}

/** Savaş günlüğündeki bir maç: ne zaman, hangi karakterle, hangi tür zafer. */
data class Battle(val time: Instant, val brawlerIds: List<Int>, val win: String?)

private val BATTLE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss.SSSX")

private fun parseBattles(body: String, tag: String): List<Battle> {
    val items = JSONObject(body).getJSONArray("items")
    return (0 until items.length()).mapNotNull { i ->
        val item = items.getJSONObject(i)
        val battle = item.optJSONObject("battle") ?: return@mapNotNull null
        val time = try {
            OffsetDateTime.parse(item.getString("battleTime"), BATTLE_TIME).toInstant()
        } catch (e: Exception) {
            return@mapNotNull null
        }
        val players = mutableListOf<JSONObject>()
        val teams = battle.optJSONArray("teams")
        if (teams != null) {
            for (t in 0 until teams.length()) {
                val team = teams.getJSONArray(t)
                for (p in 0 until team.length()) players.add(team.getJSONObject(p))
            }
        }
        val solo = battle.optJSONArray("players")
        if (solo != null) for (p in 0 until solo.length()) players.add(solo.getJSONObject(p))
        val me = players.firstOrNull { it.optString("tag") == tag } ?: return@mapNotNull null

        val ids = mutableListOf<Int>()
        me.optJSONObject("brawler")?.let { ids.add(it.optInt("id")) }
        val many = me.optJSONArray("brawlers")
        if (many != null) for (b in 0 until many.length()) ids.add(many.getJSONObject(b).optInt("id"))

        val mode = battle.optString("mode")
        val rank = battle.optInt("rank", 99)
        val won = battle.optString("result") == "victory"
        val win = when {
            mode == "soloShowdown" -> if (rank <= 4) "solo" else null
            mode == "duoShowdown" -> if (rank <= 2) "duo" else null
            won && teams?.optJSONArray(0)?.length() == 3 -> "team"
            else -> null
        }
        Battle(time, ids, win)
    }.sortedByDescending { it.time }
}

/** "29.11.2026 17:30 (2 gün 3 saat 5 dk önce)" */
private fun whenText(time: Instant?): String {
    if (time == null) return "son maçlarda yok"
    val zone = ZoneId.systemDefault()
    var from = time.atZone(zone)
    val now = Instant.now().atZone(zone)
    val parts = mutableListOf<String>()
    listOf(
        ChronoUnit.YEARS to "yıl", ChronoUnit.MONTHS to "ay", ChronoUnit.DAYS to "gün",
        ChronoUnit.HOURS to "saat", ChronoUnit.MINUTES to "dk",
    ).forEach { (unit, label) ->
        val n = unit.between(from, now)
        if (n > 0) {
            parts.add("$n $label")
            from = from.plus(n, unit)
        }
    }
    val date = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").format(time.atZone(zone))
    val ago = if (parts.isEmpty()) "az önce" else parts.joinToString(" ") + " önce"
    return "$date\n($ago)"
}

/** API'de olmayan alan 0 sayılmasın diye null döner. */
private fun JSONObject.intOrNull(vararg names: String): Int? =
    names.firstOrNull { has(it) }?.let { optInt(it) }

fun parseProfile(body: String): Profile {
    val o = JSONObject(body)
    val array = o.getJSONArray("brawlers")
    val owned = (0 until array.length()).map { i ->
        val b = array.getJSONObject(i)
        OwnedBrawler(
            b.getInt("id"), b.optString("name"), b.optInt("trophies"), b.optInt("highestTrophies"),
            b.optInt("power"), b.optInt("rank"),
            b.intOrNull("prestigeLevel"), b.intOrNull("maxWinStreak"),
            b.names("gadgets"), b.names("starPowers"), b.names("gears"), b.names("hyperCharges"), b.buffies(),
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
        solo = o.optInt("soloVictories"),
        duo = o.optInt("duoVictories"),
        team = o.optInt("3vs3Victories"),
        seasonRank = o.ranked("highestSeasonRanked"),
        bestRank = o.ranked("highestAllTimeRanked"),
        maxStreak = o.intOrNull("maxWinStreak") ?: owned.mapNotNull { it.maxStreak }.maxOrNull(),
        clubTag = club?.optString("tag"),
        clubName = club?.optString("name"),
        brawlers = owned,
        fields = o.keys().asSequence().joinToString(", "),
        bestElo = o.intOrNull("highestAllTimeRankedElo"),
        seasonElo = o.intOrNull("highestSeasonRankedElo"),
        expLevel = o.intOrNull("expLevel"),
        expPoints = o.intOrNull("expPoints"),
        fame = listOfNotNull(
            o.optString("fameTierName").ifBlank { null },
            o.intOrNull("fame")?.toString(),
        ).joinToString(" · ").ifBlank { null },
        nowRank = o.ranked("ranked"),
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

    var brawler by mutableStateOf<Brawler?>(null)

    val active: Boolean get() = searching || tag != null || brawler != null

    /** Resmi API enderlik vermiyor; BrawlAPI'den (üçüncü taraf, key gönderilmez) alınır. */
    var rarities by mutableStateOf<Map<Int, Rarity>>(emptyMap())
        private set

    fun loadRarities() {
        if (rarities.isNotEmpty()) return
        viewModelScope.launch {
            rarities = fetchRarities()
        }
    }

    private var job: Job? = null

    /** Son maçlar (API yaklaşık son 25 maçı verir). Gelmediyse null. */
    var battles by mutableStateOf<List<Battle>?>(null)
        private set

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
                }.filterNot { it.name.uppercase(Locale.ROOT) in HIDDEN }.sortedBy { it.name }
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
        battles = null
        error = null
        loadRarities()
        val key = apiKey.filterNot { it.isWhitespace() }
        if (key.isEmpty()) {
            error = "Önce API key gir"
            return
        }
        job = viewModelScope.launch {
            try {
                val found = parseProfile(BrawlApi.get(key, proxy, "players/%23$clean"))
                profile = found
                battles = try {
                    parseBattles(BrawlApi.get(key, proxy, "players/%23$clean/battlelog"), found.tag)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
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
        } else if (brawler != null) {
            brawler = null
        } else {
            searching = false
        }
    }
}

@Composable
fun ProfileScreens(vm: MainViewModel, profiles: ProfileViewModel, clubs: ClubViewModel) {
    val brawler = profiles.brawler
    when {
        profiles.tag != null -> ProfileScreen(vm, profiles, clubs)
        brawler != null -> BrawlerScreen(vm, profiles, brawler)
        else -> SearchScreen(vm, profiles, clubs)
    }
}

private data class Past(val club: Boolean, val tag: String, val name: String, val icon: Int, val trophies: Int)

private fun readHistory(context: Context): List<Past> = try {
    val array = JSONArray(context.getSharedPreferences("gecmis", Context.MODE_PRIVATE).getString("liste", "[]"))
    (0 until array.length()).map { i ->
        val o = array.getJSONObject(i)
        Past(o.getBoolean("club"), o.getString("tag"), o.getString("name"), o.getInt("icon"), o.getInt("trophies"))
    }
} catch (e: Exception) {
    emptyList()
}

private fun saveHistory(context: Context, item: Past) {
    val list = (listOf(item) + readHistory(context).filterNot { it.tag == item.tag && it.club == item.club }).take(30)
    val array = JSONArray()
    list.forEach {
        array.put(
            JSONObject().put("club", it.club).put("tag", it.tag).put("name", it.name)
                .put("icon", it.icon).put("trophies", it.trophies),
        )
    }
    context.getSharedPreferences("gecmis", Context.MODE_PRIVATE).edit().putString("liste", array.toString()).apply()
}

/** Arama ekranından açılan hesap ve kulüpleri geçmişe yazar. */
@Composable
fun HistoryRecorder(profiles: ProfileViewModel, clubs: ClubViewModel) {
    val context = LocalContext.current
    val p = profiles.profile
    LaunchedEffect(p) {
        if (p != null && profiles.searching) saveHistory(context, Past(false, p.tag, p.name, p.iconId, p.trophies))
    }
    val c = clubs.club
    LaunchedEffect(c) {
        if (c != null && profiles.searching && profiles.tag == null && clubs.clubTag != null) {
            saveHistory(context, Past(true, c.tag, c.name, c.badgeId, c.trophies))
        }
    }
}

@Composable
private fun SearchScreen(vm: MainViewModel, profiles: ProfileViewModel, clubs: ClubViewModel) {
    var text by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val history = remember { readHistory(context) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        TextButton(onClick = { profiles.back() }) { Text("← Geri") }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Etiket") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { profiles.open(vm.apiKey, vm.useProxy, text) },
                modifier = Modifier.weight(1f),
            ) { Text("Hesap") }
            Button(
                onClick = {
                    val clean = cleanTag(text)
                    if (clean.isNotEmpty()) clubs.openByTag(vm.apiKey, vm.useProxy, "#$clean")
                },
                modifier = Modifier.weight(1f),
            ) { Text("Kulüp") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
            columnItems(history) { past ->
                Row(
                    Modifier.fillMaxWidth()
                        .card()
                        .clickable {
                            if (past.club) clubs.openByTag(vm.apiKey, vm.useProxy, past.tag)
                            else profiles.open(vm.apiKey, vm.useProxy, past.tag)
                        }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = if (past.club) "https://cdn.brawlify.com/club-badges/regular/${past.icon}.png"
                        else BrawlApi.iconUrl(past.icon),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(past.name.replace(Regex("<[^>]*>"), ""), fontWeight = FontWeight.Bold)
                        Text("${past.tag} · ${if (past.club) "Kulüp" else "Hesap"}", fontSize = 12.sp, color = Color.Gray)
                    }
                    Text("🏆 ${past.trophies}", fontSize = 13.sp)
                }
            }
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
            .card()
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

/** Ana ekrandaki Karakter sekmesi. */
@Composable
fun BrawlerList(vm: MainViewModel, profiles: ProfileViewModel) {
    LaunchedEffect(vm.apiKey.isBlank()) { profiles.loadBrawlers(vm.apiKey, vm.useProxy) }
    LaunchedEffect(Unit) { profiles.loadRarities() }
    var byName by rememberSaveable { mutableStateOf(false) }
    var ascending by rememberSaveable { mutableStateOf(true) }

    val error = profiles.brawlerError
    if (profiles.brawlers.isEmpty()) {
        Column {
            Text(error ?: "Karakterler yükleniyor…")
            if (error != null) {
                TextButton(onClick = { profiles.loadBrawlers(vm.apiKey, vm.useProxy) }) { Text("Tekrar dene") }
            }
        }
        return
    }
    val rarities = profiles.rarities
    val base = if (byName) {
        profiles.brawlers.sortedBy { it.name }
    } else {
        profiles.brawlers.sortedWith(compareBy<Brawler> { rarities[it.id]?.order ?: 99 }.thenBy { it.name })
    }
    val wanted = nameSearch("Savaşçı")
    val list = (if (ascending) base else base.asReversed()).filter { normalizeText(it.name).contains(wanted) }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = !byName, onClick = { byName = false }, label = { Text("Enderlik") })
        FilterChip(selected = byName, onClick = { byName = true }, label = { Text("A–Z") })
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = { ascending = !ascending }) {
            Text(
                if (byName) (if (ascending) "A → Z" else "Z → A")
                else (if (ascending) "↑ Düşükten" else "↓ Yüksekten"),
            )
        }
    }
    Text("${list.size} karakter", fontWeight = FontWeight.Bold)
    if (!byName && rarities.isEmpty()) {
        Text("Enderlik bilgisi alınamadı ya da yükleniyor.", fontSize = 12.sp, color = Color.Gray)
        TextButton(onClick = { profiles.loadRarities() }) { Text("Tekrar dene") }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(84.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(list) { BrawlerCell(it, rarities[it.id]?.name, false) { profiles.brawler = it } }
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
                                val (name, colored) = colorName(p.clubName.orEmpty())
                                Text("Kulüp: ")
                                Name(name, null, colored)
                                Text(" ›")
                            }
                        } else {
                            Text("Kulüpte değil")
                        }
                        Stat("Toplam kupa", "${p.trophies}")
                        Stat("En yüksek kupa", "${p.highest}")
                        Stat("Prestij", p.prestige?.toString())
                        Stat("EXP seviyesi", p.expLevel?.toString())
                        Stat("EXP puanı", p.expPoints?.toString())
                        Stat("Solo zaferi", "${p.solo}")
                        Stat("Duo zaferi", "${p.duo}")
                        Stat("3'e 3 zaferi", "${p.team}")
                        val battles = profiles.battles
                        listOf("solo" to "Son solo zaferi", "duo" to "Son duo zaferi", "team" to "Son 3'e 3 zaferi")
                            .forEach { (kind, label) ->
                                Stat(label, if (battles == null) "yükleniyor / alınamadı"
                                else whenText(battles.firstOrNull { it.win == kind }?.time))
                            }
                        Stat("Ranked: şu an", p.nowRank)
                        Stat("Fame", p.fame)
                        Stat("Ranked: bu sezonun en yükseği", p.seasonRank)
                        Stat("Ranked: tüm zamanların en yükseği", p.bestRank)
                        Stat("Maks. kazanma serisi", p.maxStreak?.toString())
                        val max = p.brawlers.maxByOrNull { it.trophies }
                        val min = p.brawlers.minByOrNull { it.trophies }
                        listOf("En çok kupalı" to max, "En az kupalı" to min).forEach { (label, b) ->
                            if (b != null) {
                                Stat(label, "${b.name} · ${b.trophies}")
                                Stat("  En yüksek kupası", "${b.highest}")
                                Stat("  Nadirliği", profiles.rarities[b.id]?.name ?: "bilinmiyor")
                                Stat("  Son oynama", lastPlayed(profiles.battles, b.id))
                            }
                        }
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
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    BrawlerIcon(brawler.id, 72)
                    Stat("Nadirlik", profiles.rarities[brawler.id]?.name ?: "bilinmiyor")
                    Stat("Kupa", "${brawler.trophies}")
                    Stat("En yüksek", "${brawler.highest}")
                    Stat("Güç", "${brawler.power}")
                    Items("Aksesuarlar", brawler.gadgets)
                    Items("Yıldız güçleri", brawler.starPowers)
                    Items("Eşyalar", brawler.gears)
                    Items("Hiperşarj", brawler.hypers)
                    if (brawler.buffies.isNotEmpty()) Items("Buffie", brawler.buffies)
                    Stat("Son oynama", lastPlayed(profiles.battles, brawler.id))
                    Stat("Kademe", "${brawler.rank}")
                    Stat("Prestij", brawler.prestige?.toString())
                    Stat("Maks. seri", brawler.maxStreak?.toString())
                }
            },
        )
    }
}

private fun lastPlayed(battles: List<Battle>?, id: Int): String =
    if (battles == null) "yükleniyor / alınamadı" else whenText(battles.firstOrNull { id in it.brawlerIds }?.time)

@Composable
private fun Items(label: String, values: List<String>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = Color.Gray)
        Text(if (values.isEmpty()) "yok" else values.joinToString(", "), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Stat(label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = Color.Gray, modifier = Modifier.weight(1f))
        Text(value ?: "API'de yok", fontWeight = FontWeight.Bold)
    }
}

/** Global sıralamalarda ülke seçimi. "Sadece o" ancak bir ülke tam seçiliyken basılabilir. */
@Composable
fun countryFilter(): Region? {
    var text by rememberSaveable { mutableStateOf("") }
    var only by rememberSaveable { mutableStateOf(false) }
    val q = normalizeText(text.trim())
    val found = if (q.isEmpty()) emptyList() else REGIONS.filter { matches(it, text) }
    val exact = found.firstOrNull { normalizeText(it.en) == q || normalizeText(it.tr) == q }

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it; only = false },
            placeholder = { Text("🔍 Bul") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        FilterChip(
            selected = only && exact != null,
            enabled = exact != null,
            onClick = { only = !only },
            label = { Text("Sadece o") },
        )
    }
    if (exact == null && found.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            found.take(8).forEach { r -> AssistChip(onClick = { text = r.en }, label = { Text(r.en) }) }
        }
    }
    if (exact != null) Text("Seçili: ${exact.en} / ${exact.tr}", fontSize = 12.sp)
    return if (only) exact else null
}

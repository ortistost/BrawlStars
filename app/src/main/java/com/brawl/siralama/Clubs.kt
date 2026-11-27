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
import kotlinx.coroutines.launch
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
    private var key = ""
    private var proxy = true

    fun openRegion(apiKey: String, useProxy: Boolean, target: Region) {
        key = apiKey.filterNot { it.isWhitespace() }
        proxy = useProxy
        listJob?.cancel()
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
                rows = parseClubRows(BrawlApi.get(key, proxy, "rankings/${target.code}/clubs?limit=200"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Bağlantı hatası"
            }
            loading = false
        }
    }

    fun refreshList() {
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
        } else {
            listJob?.cancel()
            region = null
        }
    }
}

/** Bölge adı araması (İngilizce ve Türkçe). */
@Composable
fun regionSearch(): String {
    var query by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Ülke ara (English – Türkçe)") },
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
    val region = clubs.region ?: return
    if (clubs.clubTag == null) {
        holder.SaveableStateProvider("liste-${region.code}") { ClubRanking(clubs, region) }
    } else {
        ClubDetail(clubs)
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
        val filtered = if (range == null) emptyList() else clubs.rows.filter { it.rank in range }
        val shown = if (descending) filtered else filtered.asReversed()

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
                    Row(
                        CARD.clickable { clubs.openClub(row.tag) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${row.rank}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
                        ClubBadge(row.badgeId, 44)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            val (name, colored) = colorName(row.name)
                            Name(name, null, colored)
                            Text("🏆 ${row.trophies}", fontSize = 13.sp)
                            Text("${row.memberCount} üye", fontSize = 12.sp, color = Color.Gray)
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
                            Text("En yüksek: ${sorted.first().trophies} (${sorted.first().name})")
                            Text("En düşük: ${sorted.last().trophies} (${sorted.last().name})")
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

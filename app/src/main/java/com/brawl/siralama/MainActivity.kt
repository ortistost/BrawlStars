package com.brawl.siralama

import android.graphics.Paint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF111111))) {
                Surface(Modifier.fillMaxSize(), color = Color.White) {
                    Box(Modifier.safeDrawingPadding()) { App(vm) }
                }
            }
        }
    }
}

@Composable
private fun App(vm: MainViewModel) {
    // Liste durumu burada tutulur: sıralamadan geri dönünce aynı yerde kalınır.
    var tab by rememberSaveable { mutableStateOf(2) }
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val region = vm.selected
    if (region == null) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            ApiKeyBar(vm)
            RegionList(vm, tab, { tab = it }, query, { query = it }, listState)
        }
    } else {
        BackHandler { vm.back() }
        Ranking(vm, region)
    }
}

@Composable
private fun ApiKeyBar(vm: MainViewModel) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = vm.apiKey,
                onValueChange = { vm.apiKey = it },
                label = { Text("API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { vm.saveKey() }, enabled = !vm.checkingKey) { Text("Kaydet") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = vm.useProxy, onCheckedChange = { vm.useProxy = it })
            Text("RoyaleAPI proxy (key IP: 45.79.218.79)", fontSize = 12.sp)
        }
        Text(vm.keyStatus, fontSize = 12.sp)
    }
}

@Composable
private fun RegionList(
    vm: MainViewModel,
    tab: Int,
    onTab: (Int) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
) {
    val scope = rememberCoroutineScope()
    val countries = remember { REGIONS.count { !it.isTerritory } }
    val labels = listOf(
        "Ülkeler ($countries)",
        "Bölgeler (${REGIONS.size - countries})",
        "Hepsi (${REGIONS.size}+1)",
    )
    val shown = remember(tab, query) {
        val q = normalizeText(query.trim())
        val base = when (tab) {
            0 -> REGIONS.filter { !it.isTerritory }
            1 -> REGIONS.filter { it.isTerritory }
            else -> listOf(GLOBAL) + REGIONS // Global her zaman en üstte
        }
        base.filter { q.isEmpty() || normalizeText(it.en).contains(q) || normalizeText(it.tr).contains(q) }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        labels.forEachIndexed { i, label ->
            FilterChip(
                selected = tab == i,
                onClick = { onTab(i); scope.launch { listState.scrollToItem(0) } },
                label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                modifier = Modifier.weight(1f),
            )
        }
    }
    OutlinedTextField(
        value = query,
        onValueChange = { onQuery(it); scope.launch { listState.scrollToItem(0) } },
        placeholder = { Text("Ara / Search (English – Türkçe)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Text("${shown.size} sonuç", fontSize = 12.sp, color = Color.Gray)

    Row(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(shown, key = { it.code }) { region ->
                Row(
                    Modifier.fillMaxWidth()
                        .border(2.dp, Color(0xFF111111), RoundedCornerShape(6.dp))
                        .clickable { vm.open(region) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(region.en, fontWeight = FontWeight.Bold)
                        Text(region.tr, fontSize = 13.sp, color = Color.Gray)
                    }
                    Flag(region)
                }
            }
        }
        LetterIndex { letter ->
            // Harf yoksa sonraki, o da yoksa önceki dolu harfe gider.
            fun first(r: Region) = normalizeText(r.en).first().uppercaseChar()
            var index = shown.indexOfFirst { it != GLOBAL && first(it) >= letter }
            if (index < 0) index = shown.lastIndex
            if (index >= 0) scope.launch { listState.scrollToItem(index) }
        }
    }
}

@Composable
private fun LetterIndex(onLetter: (Char) -> Unit) {
    val current by rememberUpdatedState(onLetter)
    fun letterAt(y: Float, height: Int) = 'A' + (y / height * 26).toInt().coerceIn(0, 25)
    Column(
        Modifier.width(24.dp).fillMaxHeight()
            .pointerInput(Unit) { detectTapGestures { current(letterAt(it.y, size.height)) } }
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, _ -> current(letterAt(change.position.y, size.height)) }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (c in 'A'..'Z') {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(c.toString(), fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Global için 🌍, kendi bayrağı olan bölge için bayrak, yoksa içinde ? olan bayrak. */
@Composable
private fun Flag(region: Region?) {
    val emoji = remember(region) {
        when {
            region == GLOBAL -> "🌍"
            region != null && region.hasFlag ->
                flagEmoji(region.code).takeIf { Paint().hasGlyph(it) } // telefon çizemiyorsa ?
            else -> null
        }
    }
    if (emoji != null) {
        Text(emoji, fontSize = 24.sp)
    } else {
        Box(
            Modifier.size(32.dp, 22.dp).border(2.dp, Color.Gray, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", fontSize = 14.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
        }
    }
}

@Composable
private fun Ranking(vm: MainViewModel, region: Region) {
    var useCustom by rememberSaveable(region.code) { mutableStateOf(false) }
    var customText by rememberSaveable { mutableStateOf("10") }
    val custom = customText.toIntOrNull()
    val limit = if (useCustom) custom ?: 200 else 200
    val shown = vm.players.take(limit)

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.back() }) { Text("← Geri") }
            Text(
                "${region.en} / ${region.tr}",
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = { vm.open(region) }) { Text("Yenile") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !useCustom, onClick = { useCustom = false }, label = { Text("İlk 200") })
            FilterChip(
                selected = useCustom,
                onClick = { useCustom = true },
                label = { Text("İlk ${custom ?: "x"}") },
            )
            OutlinedTextField(
                value = customText,
                onValueChange = { text ->
                    // Sadece 1–200 arası (1 ve 200 dahil) yazılabilir.
                    if (text.isEmpty() || (text.all { it in '0'..'9' } && text.toIntOrNull() in 1..200)) {
                        customText = text
                        useCustom = true
                    }
                },
                label = { Text("x (1–200)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(110.dp),
            )
        }

        if (region == GLOBAL && vm.players.isNotEmpty()) {
            if (vm.scanning) {
                Text("Oyuncu bölgeleri aranıyor: ${vm.scanned}/${REGIONS.size}", fontSize = 12.sp)
                LinearProgressIndicator(
                    progress = { vm.scanned.toFloat() / REGIONS.size },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (vm.scanFailed > 0) {
                Text("${vm.scanFailed} bölge okunamadı. Yenile ile tekrar dene.", fontSize = 12.sp, color = Color.Red)
            }
        }

        when {
            vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            vm.error != null -> Text(vm.error!!, color = Color.Red, modifier = Modifier.padding(top = 24.dp))
            shown.isEmpty() -> Text("Bu bölgede sıralama yok.", modifier = Modifier.padding(top = 24.dp))
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                items(shown, key = { it.tag }) { player ->
                    val home = if (region == GLOBAL) vm.playerRegions[player.tag] else region
                    PlayerRow(player, home, vm.scanning)
                }
            }
        }
    }
}

@Composable
private fun PlayerRow(player: Player, home: Region?, searching: Boolean) {
    Row(
        Modifier.fillMaxWidth()
            .border(2.dp, Color(0xFF111111), RoundedCornerShape(6.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${player.rank}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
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
        }
        Spacer(Modifier.width(6.dp))
        Flag(home)
    }
}

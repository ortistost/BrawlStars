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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val clubs: ClubViewModel by viewModels()
    private val profiles: ProfileViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF111111))) {
                Surface(Modifier.fillMaxSize(), color = Color.White) {
                    Box(Modifier.safeDrawingPadding()) { App(vm, clubs, profiles) }
                }
            }
        }
    }
}

@Composable
private fun App(vm: MainViewModel, clubs: ClubViewModel, profiles: ProfileViewModel) {
    // Liste durumu burada tutulur: sıralamadan geri dönünce aynı yerde kalınır.
    var section by rememberSaveable { mutableStateOf(0) }
    var showKey by rememberSaveable { mutableStateOf(vm.apiKey.isBlank()) }
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val region = vm.selected
    when {
        clubs.active -> {
            BackHandler { clubs.back() }
            ClubScreen(vm, clubs)
        }
        profiles.active -> {
            BackHandler { profiles.back() }
            ProfileScreens(vm, profiles, clubs)
        }
        vm.comparing -> {
            BackHandler { vm.back() }
            CompareScreen(vm)
        }
        region != null -> {
            BackHandler { vm.back() }
            RankingScreen(vm, region)
        }
        else -> Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Toplam Kupa", "Kulüpler", "Karakterler").forEachIndexed { i, label ->
                    FilterChip(
                        selected = section == i,
                        onClick = { section = i },
                        label = { Text(label, fontSize = 12.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            TextButton(onClick = { showKey = !showKey }) {
                Text(if (showKey) "🔑 API key ▲" else "🔑 API key ▼")
            }
            if (showKey) ApiKeyBar(vm)
            OutlinedButton(onClick = { profiles.searching = true }, modifier = Modifier.fillMaxWidth()) {
                Text("🔎 Hesap / kulüp ara (#etiket)")
            }
            when (section) {
                0 -> {
                    Button(onClick = { vm.openCompare() }, modifier = Modifier.fillMaxWidth()) {
                        Text("🏆 Bölge kıyaslaması (1.'ler / 200.'ler)")
                    }
                    RegionList({ vm.open(it) }, query, { query = it }, listState)
                }
                1 -> {
                    Button(
                        onClick = { clubs.openCompare(vm.apiKey, vm.useProxy) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("🏆 Kulüp kıyaslaması (1.'ler / 200.'ler)")
                    }
                    RegionList(
                        { clubs.openRegion(vm.apiKey, vm.useProxy, it) },
                        query, { query = it }, listState,
                    )
                }
                else -> BrawlerList(vm, profiles)
            }
        }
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
    onOpen: (Region) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
) {
    val scope = rememberCoroutineScope()
    val shown = remember(query) {
        val all = listOf(GLOBAL) + REGIONS // Global her zaman en üstte
        all.filter { matches(it, query) }
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Hepsi", fontSize = 13.sp, color = Color.Gray)
        Text("${REGIONS.size + 1}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("(1+${REGIONS.size})", fontSize = 12.sp, color = Color.Gray)
    }
    OutlinedTextField(
        value = query,
        onValueChange = { onQuery(it); scope.launch { listState.scrollToItem(0) } },
        placeholder = { Text("Ara / Search (English – Türkçe)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (query.isNotBlank()) Text("${shown.size} sonuç", fontSize = 12.sp, color = Color.Gray)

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
                        .clickable { onOpen(region) }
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
fun Flag(region: Region?) {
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

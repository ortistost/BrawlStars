package com.brawl.siralama

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

data class Strength(val region: Region, val total: Long, val average: Double, val count: Int)

/** Her bölgenin ilk 200 oyuncusunun toplam ve ortalama kupası. Boş bölgeler alınmaz. */
fun strengths(boards: Map<String, List<Player>>): List<Strength> =
    REGIONS.mapNotNull { region ->
        val list = boards[region.code]
        if (list.isNullOrEmpty()) {
            null
        } else {
            val total = list.sumOf { it.trophies.toLong() }
            Strength(region, total, total.toDouble() / list.size, list.size)
        }
    }

@Composable
fun PowerScreen(vm: MainViewModel) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun toTop() {
        scope.launch { listState.scrollToItem(0) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Header("Ülke Gücü", { vm.back() }, { vm.openCompare(refresh = true) })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = !vm.powerAverage,
                onClick = { vm.powerAverage = false; toTop() },
                label = { Text("Toplam") },
            )
            FilterChip(
                selected = vm.powerAverage,
                onClick = { vm.powerAverage = true; toTop() },
                label = { Text("Ortalama") },
            )
            Spacer(Modifier.weight(1f))
            SortButton(vm.powerDescending) { vm.powerDescending = !vm.powerDescending; toTop() }
        }
        val range = rankFilter(max = REGIONS.size, showAll = true)

        // Sıra numarası büyükten küçüğe verilir, ok sadece gösterim yönünü değiştirir.
        val average = vm.powerAverage
        val ranked = remember(vm.boards, average) {
            val all = strengths(vm.boards)
            val sorted = if (average) all.sortedByDescending { it.average } else all.sortedByDescending { it.total }
            sorted.mapIndexed { i, s -> (i + 1) to s }
        }
                val query = regionSearch()
        val filtered = if (range == null) emptyList() else ranked.filter { it.first in range && matches(it.second.region, query) }
        val shown = if (vm.powerDescending) filtered else filtered.asReversed()
        val empty = vm.boards.values.count { it.isEmpty() }

        ScanStatus(vm)
        Text(
            "${ranked.size} bölge sıralandı" + if (empty > 0) " · $empty bölgede oyuncu yok" else "",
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
                items(shown) { (position, s) -> StrengthRow(position, s, average) { vm.open(s.region) } }
            }
        }
    }
}

@Composable
private fun StrengthRow(position: Int, s: Strength, average: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .border(2.dp, Color(0xFF111111), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$position.", fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
        Column(Modifier.weight(1f)) {
            Text("${s.region.en} / ${s.region.tr}", fontWeight = FontWeight.Bold)
            Text("Toplam: ${s.total}", fontSize = 13.sp, fontWeight = if (average) FontWeight.Normal else FontWeight.Bold)
            Text(
                "Ortalama: ${s.average.roundToLong()}",
                fontSize = 13.sp,
                fontWeight = if (average) FontWeight.Bold else FontWeight.Normal,
            )
            Text("${s.count} oyuncu", fontSize = 12.sp, color = Color.Gray)
        }
        Spacer(Modifier.width(6.dp))
        Flag(s.region)
    }
}

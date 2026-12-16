package com.genius.urpita

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

val Bg = Color(0xFF050B1E)
val Surf = Color(0xFF0B1A3A)
val Edge = Color(0xFF1B3A7A)
val Blue = Color(0xFF2F7BFF)
val Cyan = Color(0xFF37D5FF)
val Dim = Color(0xFF8FA6D6)
val Bad = Color(0xFFFF6B6B)
val Good = Color(0xFF3DDC97)

@Composable
fun UrpitaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue, secondary = Cyan, background = Bg, surface = Surf, surfaceVariant = Surf,
            onPrimary = Color.White, onBackground = Color.White, onSurface = Color.White,
        ),
        content = content,
    )
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Surf), border = BorderStroke(1.dp, Edge),
    ) { Column(Modifier.padding(16.dp), content = content) }
}

@Composable fun Title(t: String) = Text(t, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Cyan)
@Composable fun Sub(t: String) = Text(t, color = Dim, fontSize = 13.sp)

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Panel(modifier) {
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.Black, color = Cyan)
        Sub(label)
    }
}

@Composable
fun <T> Load(load: suspend () -> T, key: Any? = null, content: @Composable (T, () -> Unit) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var st by remember { mutableStateOf<Result<T>?>(null) }
    LaunchedEffect(tick, key) { st = null; st = runCatching { load() } }
    val cur = st
    when {
        cur == null -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = Cyan) }
        cur.isFailure -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(errMsg(cur.exceptionOrNull()!!), color = Bad)
            Button({ tick++ }) { Text("Retry") }
        }
        else -> content(cur.getOrThrow()) { tick++ }
    }
}

fun CoroutineScope.act(ctx: Context, done: () -> Unit = {}, block: suspend () -> Unit) {
    launch {
        try { block(); done() } catch (e: Exception) { Toast.makeText(ctx, errMsg(e), Toast.LENGTH_LONG).show() }
    }
}

@Composable
fun TierChips(selected: String, onSelect: (String) -> Unit, withTrial: Boolean = false) {
    val ids = (if (withTrial) listOf("TRIAL") else emptyList()) + listOf("VIP", "VIP_PLUS", "CIP", "ULTRA_PRO_MAX")
    Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ids.forEach { FilterChip(selected == it, { onSelect(it) }, label = { Text(it.replace('_', ' ')) }) }
    }
}

@Composable
fun Modifier.horizontalScrollCompat(): Modifier =
    this.then(Modifier.horizontalScroll(rememberScrollState()))

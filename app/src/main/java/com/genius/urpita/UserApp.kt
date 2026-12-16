@file:OptIn(ExperimentalMaterial3Api::class)

package com.genius.urpita

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class UTab(val label: String, val icon: ImageVector) {
    Chat("AI Chat", Icons.Default.Chat), Dashboard("Dashboard", Icons.Default.Dashboard),
    Tools("Tools", Icons.Default.Build), Memory("Memory", Icons.Default.Psychology),
    Team("AI Team", Icons.Default.Groups), History("Task History", Icons.Default.History),
    Membership("Membership", Icons.Default.WorkspacePremium), Settings("Settings", Icons.Default.Settings),
    Profile("Profile", Icons.Default.Person),
}

@Composable
fun UserApp(vm: AppVM, s: Sess) {
    var tab by remember { mutableStateOf(UTab.Chat) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    ModalNavigationDrawer(drawerState = drawer, drawerContent = {
        ModalDrawerSheet(drawerContainerColor = Surf) {
            Text("URPITA AI", Modifier.padding(24.dp), fontSize = 22.sp, fontWeight = FontWeight.Black, color = Cyan)
            UTab.values().forEach { t ->
                NavigationDrawerItem(
                    label = { Text(t.label) }, icon = { Icon(t.icon, null) }, selected = tab == t,
                    onClick = { tab = t; scope.launch { drawer.close() } },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }) {
        Scaffold(containerColor = Bg, topBar = {
            TopAppBar(
                title = { Text(tab.label) },
                navigationIcon = { IconButton({ scope.launch { drawer.open() } }) { Icon(Icons.Default.Menu, "Menu") } },
                actions = { AccessChip(s); Spacer(Modifier.width(8.dp)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Surf, titleContentColor = Color.White,
                    navigationIconContentColor = Color.White),
            )
        }) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    UTab.Chat -> ChatScreen(vm, s)
                    UTab.Dashboard -> DashboardScreen(s) { tab = UTab.Chat }
                    UTab.Tools -> ToolsScreen(vm, s) { tab = UTab.Chat }
                    UTab.Memory -> MemoryScreen()
                    UTab.Team -> TeamScreen(vm, s) { tab = UTab.Chat }
                    UTab.History -> HistoryScreen()
                    UTab.Membership -> MembershipScreen(s)
                    UTab.Settings -> SettingsScreen(vm, s)
                    UTab.Profile -> ProfileScreen(s)
                }
            }
        }
    }
}

@Composable
fun AccessChip(s: Sess) {
    val rem by produceState(s.trialRemainingSec(), s) { while (true) { value = s.trialRemainingSec(); delay(1000) } }
    val (text, color) = when {
        s.isOwner -> "OWNER ∞" to Cyan
        s.memberActive() -> (s.tierLabel ?: "MEMBER") to Good
        rem > 0 -> "Trial ${fmtClock(rem)}" to Cyan
        else -> "Trial ended" to Bad
    }
    Text(text, color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
}

// ---------------- Chat ----------------
@Composable
fun ChatScreen(vm: AppVM, s: Sess) {
    var input by remember { mutableStateOf("") }
    val state = rememberLazyListState()
    LaunchedEffect(vm.autoSend) { vm.autoSend?.let { vm.autoSend = null; vm.send(it.second, it.first) } }
    LaunchedEffect(vm.chat.size, vm.sending) { if (vm.chat.isNotEmpty()) state.animateScrollToItem(vm.chat.size - 1) }
    Column(Modifier.fillMaxSize()) {
        val agentName = s.config.m("agents").m(vm.agent).s("name").ifEmpty { "Urpita AI" }
        Text("Agent: $agentName", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Dim, fontSize = 12.sp)
        if (s.config.b("maintenance") && !s.isOwner) Text(s.config.s("maintenanceMessage"), Modifier.padding(16.dp), color = Bad)
        LazyColumn(
            Modifier.weight(1f).padding(horizontal = 12.dp), state = state,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (vm.chat.isEmpty()) item { Panel { Text("Hi, I'm Urpita AI. Ask me anything, or open Tools for ready-made helpers.") } }
            items(vm.chat) { Bubble(it) }
            if (vm.sending) item { Text("Urpita AI is thinking…", color = Dim) }
        }
        Row(Modifier.fillMaxWidth().background(Surf).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("Message Urpita AI") }, maxLines = 4)
            IconButton(onClick = { vm.send(input.trim()); input = "" }, enabled = !vm.sending && input.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Cyan)
            }
        }
    }
}

@Composable
fun Bubble(m: ChatMsg) {
    val mine = m.role == "user"
    val bg = when (m.role) { "user" -> Blue; "error" -> Color(0xFF4A1620); else -> Surf }
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        SelectionContainer {
            Text(
                m.text, Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(16.dp)).background(bg).padding(12.dp),
                color = if (m.role == "error") Bad else Color.White,
            )
        }
    }
}

// ---------------- Dashboard ----------------
@Composable
fun DashboardScreen(s: Sess, openChat: () -> Unit) = Page {
    if (s.config.b("maintenance")) Panel { Text(s.config.s("maintenanceMessage"), color = Bad) }
    Title("Welcome, ${s.name.substringBefore(' ')}")
    val rem by produceState(s.trialRemainingSec(), s) { while (true) { value = s.trialRemainingSec(); delay(1000) } }
    Panel {
        Sub("Access")
        when {
            s.isOwner -> Text("Owner — unlimited access", fontSize = 18.sp, color = Cyan)
            s.memberActive() -> { Text(s.tierLabel ?: "", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Good); Sub("Active until ${fmtDate(s.memberUntil)}") }
            rem > 0 -> { Text("Free trial: ${fmtClock(rem)} remaining", fontSize = 18.sp, color = Cyan); Sub("Trial is tracked on the server and cannot be restarted.") }
            else -> { Text("Free trial ended", fontSize = 18.sp, color = Bad); Sub(s.config.s("paymentInstructions")) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat("Messages today", s.usedToday.toString(), Modifier.weight(1f))
        Stat("Daily limit", s.dailyLimit?.toString() ?: "∞", Modifier.weight(1f))
    }
    Button(openChat, Modifier.fillMaxWidth()) { Text("Chat with Urpita AI") }
}

// ---------------- Tools ----------------
@Composable
fun ToolsScreen(vm: AppVM, s: Sess, openChat: () -> Unit) = Page {
    var pick by remember { mutableStateOf<Pair<String, String>?>(null) }
    var text by remember { mutableStateOf("") }
    val tools = s.config.m("tools")
    if (tools.isEmpty()) Sub("No tools are enabled.")
    tools.forEach { (id, v) ->
        val t = v as M
        Panel(Modifier.clickable { pick = id to t.s("name"); text = "" }) {
            Text(t.s("name"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Sub("Requires: " + t.s("minTier").replace('_', ' ').let { if (it == "TRIAL") "free trial" else it })
        }
    }
    pick?.let { (id, name) ->
        AlertDialog(
            onDismissRequest = { pick = null }, containerColor = Surf, title = { Text(name) },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text("Your input") }, minLines = 3) },
            confirmButton = { TextButton({ vm.autoSend = id to text.trim(); pick = null; openChat() }, enabled = text.isNotBlank()) { Text("Run") } },
            dismissButton = { TextButton({ pick = null }) { Text("Cancel") } },
        )
    }
}

// ---------------- Memory (stored under users/{uid}/memory; the AI reads it on every chat) ----------------
@Composable
fun MemoryScreen() {
    val uid = Firebase.auth.currentUser!!.uid
    val col = Firebase.firestore.collection("users/$uid/memory")
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    Load({ col.orderBy("createdAt", Query.Direction.DESCENDING).limit(50).get().await().documents.map { it.id to (it.getString("text") ?: "") } }) { items, reload ->
        Page {
            Sub("Things Urpita AI should always remember about you.")
            OutlinedTextField(text, { text = it.take(500) }, Modifier.fillMaxWidth(), placeholder = { Text("e.g. I prefer short answers") })
            Button({ scope.act(ctx, { text = ""; reload() }) { col.add(mapOf("text" to text.trim(), "createdAt" to FieldValue.serverTimestamp())).await() } },
                enabled = text.isNotBlank()) { Text("Save memory") }
            items.forEach { (id, t) ->
                Panel { Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t, Modifier.weight(1f))
                    IconButton({ scope.act(ctx, reload) { col.document(id).delete().await() } }) { Icon(Icons.Default.Delete, "Delete", tint = Bad) }
                } }
            }
        }
    }
}

// ---------------- AI Team ----------------
@Composable
fun TeamScreen(vm: AppVM, s: Sess, openChat: () -> Unit) = Page {
    Sub("Pick the specialist Urpita AI should act as in chat.")
    s.config.m("agents").forEach { (id, v) ->
        val sel = vm.agent == id
        Panel(Modifier.clickable { vm.agent = id; openChat() }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((v as M).s("name"), Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                if (sel) Text("ACTIVE", color = Good, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ---------------- History ----------------
@Composable
fun HistoryScreen() {
    Load({ Api.call("getHistory").list("items") }) { items, _ ->
        Page {
            if (items.isEmpty()) Sub("No tasks yet.")
            items.forEach { h ->
                var open by remember { mutableStateOf(false) }
                Panel(Modifier.clickable { open = !open }) {
                    Sub(fmtDate(h.l("at")) + (h.s("tool").takeIf { it.isNotEmpty() && it != "null" }?.let { " · $it" } ?: ""))
                    Text(h.s("prompt"), fontWeight = FontWeight.Bold, maxLines = if (open) 50 else 2)
                    if (open) { Spacer(Modifier.height(8.dp)); SelectionContainer { Text(h.s("reply")) } }
                }
            }
        }
    }
}

// ---------------- Membership ----------------
@Composable
fun MembershipScreen(s: Sess) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var tier by remember { mutableStateOf("VIP") }; var ref by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }
    Load({ Api.call("myPayments").list("items") }) { mine, reload ->
        Page {
            Panel {
                Sub("Your membership")
                Text(if (s.memberActive()) "${s.tierLabel} · until ${fmtDate(s.memberUntil)}" else "None", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            s.config.m("tiers").forEach { (_, v) ->
                val t = v as M
                Panel { Text(t.s("label"), fontWeight = FontWeight.Black, color = Cyan)
                    Sub(if (t.i("dailyMessages") > 0) "${t.i("dailyMessages")} messages/day · ${t.i("defaultDays")} days" else "Unlimited messages · ${t.i("defaultDays")} days") }
            }
            Panel {
                Title("Request activation")
                Sub(s.config.s("paymentInstructions")); Spacer(Modifier.height(8.dp))
                TierChips(tier, { tier = it })
                OutlinedTextField(ref, { ref = it }, Modifier.fillMaxWidth(), label = { Text("Payment reference / transaction ID") })
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") })
                Button({ scope.act(ctx, { ref = ""; note = ""; reload(); toast(ctx, "Request sent") }) { Api.call("requestPremium", mapOf("tier" to tier, "reference" to ref, "note" to note)) } },
                    Modifier.fillMaxWidth()) { Text("Submit request") }
            }
            mine.forEach { p ->
                Panel { Text("${p.s("tier").replace('_', ' ')} — ${p.s("status").uppercase()}", fontWeight = FontWeight.Bold,
                    color = when (p.s("status")) { "approved" -> Good; "rejected" -> Bad; else -> Cyan })
                    Sub("${fmtDate(p.l("createdAt"))} · ref ${p.s("reference")}") }
            }
        }
    }
}

fun toast(ctx: android.content.Context, m: String) = android.widget.Toast.makeText(ctx, m, android.widget.Toast.LENGTH_SHORT).show()

// ---------------- Settings / Profile ----------------
@Composable
fun SettingsScreen(vm: AppVM, s: Sess) = Page {
    val act = LocalContext.current as Activity
    Panel { Sub("Signed in as"); Text(s.email, fontWeight = FontWeight.Bold) }
    Button({ vm.signOut(act) }, Modifier.fillMaxWidth()) { Text("Switch account") }
    OutlinedButton({ vm.signOut(act) }, Modifier.fillMaxWidth()) { Text("Log out") }
    Panel { Sub("About"); Text("GENIUS URPITA AI 1.0.0"); Sub("Created and customized by Safayet Rahman Junaid from Bangladesh") }
}

@Composable
fun ProfileScreen(s: Sess) = Page {
    Box(Modifier.size(84.dp).clip(CircleShape).background(Blue).align(Alignment.CenterHorizontally), Alignment.Center) {
        Text(s.name.take(1).uppercase().ifEmpty { "U" }, fontSize = 36.sp, fontWeight = FontWeight.Black)
    }
    Panel { Sub("Name"); Text(s.name, fontWeight = FontWeight.Bold); Spacer(Modifier.height(8.dp))
        Sub("Email"); Text(s.email); Spacer(Modifier.height(8.dp))
        Sub("Role"); Text("User"); Spacer(Modifier.height(8.dp))
        Sub("Member since"); Text(fmtDate(s.createdAt)) }
}

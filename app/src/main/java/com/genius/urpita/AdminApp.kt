@file:OptIn(ExperimentalMaterial3Api::class)

package com.genius.urpita

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class ATab(val label: String, val full: String, val icon: ImageVector) {
    Overview("Overview", "Overview", Icons.Default.Dashboard),
    Users("Users", "User Management", Icons.Default.People),
    AI("AI Control", "AI Control Center", Icons.Default.Psychology),
    Members("Members", "Membership Management", Icons.Default.WorkspacePremium),
    Trial("Trial", "Trial Management", Icons.Default.Timer),
    Payments("Payments", "Payment Requests", Icons.Default.Payments),
    Tools("AI Tools", "AI Tools Management", Icons.Default.Build),
    Monitor("Monitor", "System Monitor", Icons.Default.Speed),
    Security("Security", "Security Settings", Icons.Default.Security),
    Config("Config", "App Configuration", Icons.Default.Settings),
}

@Composable
fun AdminApp(vm: AppVM, s: Sess) {
    var tab by remember { mutableStateOf(ATab.Overview) }
    val act = LocalContext.current as Activity
    var showKey by remember { mutableStateOf(false) }
    if (showKey) KeyDialog { showKey = false }
    Scaffold(containerColor = Bg, topBar = {
        TopAppBar(
            title = { Column { Text("ADMIN DESKTOP · ${tab.full}", fontSize = 15.sp, fontWeight = FontWeight.Bold); Text(s.email, fontSize = 11.sp, color = Dim) } },
            actions = { IconButton({ showKey = true }) { Icon(Icons.Default.VpnKey, "AI key") }; IconButton({ vm.signOut(act) }) { Icon(Icons.AutoMirrored.Filled.Logout, "Log out") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Surf, titleContentColor = androidx.compose.ui.graphics.Color.White,
                actionIconContentColor = Cyan),
        )
    }) { pad ->
        Row(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.width(74.dp).fillMaxHeight().background(Surf).verticalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                ATab.values().forEach { t ->
                    val sel = t == tab
                    Column(Modifier.fillMaxWidth().clickable { tab = t }.background(if (sel) Edge else Surf).padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(t.icon, t.label, tint = if (sel) Cyan else Dim)
                        Text(t.label, fontSize = 10.sp, color = if (sel) Cyan else Dim, maxLines = 1)
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (tab) {
                    ATab.Overview -> OverviewPane(false)
                    ATab.Users -> UsersPane()
                    ATab.AI -> AiPane()
                    ATab.Members -> MembersPane()
                    ATab.Trial -> TrialPane()
                    ATab.Payments -> PaymentsPane()
                    ATab.Tools -> MapEditor("tools")
                    ATab.Monitor -> OverviewPane(true)
                    ATab.Security -> SecurityPane()
                    ATab.Config -> ConfigPane()
                }
            }
        }
    }
}

@Composable
fun ActivityList(items: List<M>) {
    items.forEach { a ->
        Panel { Text(a.s("type"), fontWeight = FontWeight.Bold, color = Cyan, fontSize = 13.sp)
            Text("${a.s("actor")} — ${a.s("detail")}", fontSize = 13.sp); Sub(fmtDate(a.l("at"))) }
    }
}

@Composable
fun OverviewPane(monitor: Boolean) {
    Load({ Api.call("adminOverview") }) { o, reload ->
        Page {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Users", o.i("users").toString(), Modifier.weight(1f)); Stat("Active members", o.i("members").toString(), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Pending payments", o.i("pending").toString(), Modifier.weight(1f)); Stat("Trial (min)", o.i("trialMinutes").toString(), Modifier.weight(1f))
            }
            if (monitor) Panel {
                Title("System"); Sub("Server time: ${fmtDate(o.l("serverNow"))}"); Sub("AI model: ${o.s("model")}")
                Sub("Maintenance mode: ${if (o.b("maintenance")) "ON" else "off"}")
                Sub("Trial: ${if (o.b("trialEnabled")) "${o.i("trialMinutes")} min" else "disabled"}")
            }
            OutlinedButton(reload) { Text("Refresh") }
            Title("Recent activity"); ActivityList(o.list("activity"))
        }
    }
}

@Composable
fun UsersPane() {
    var q by remember { mutableStateOf("") }
    var sel by remember { mutableStateOf<M?>(null) }
    Load({ Api.call("adminListUsers").list("items") }) { users, reload ->
        Page {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("Search by email or name") })
            users.filter { q.isBlank() || it.s("email").contains(q, true) || it.s("name").contains(q, true) }.forEach { u ->
                Panel(Modifier.clickable { sel = u }) {
                    Text(u.s("name").ifEmpty { u.s("email") }, fontWeight = FontWeight.Bold)
                    Sub(u.s("email"))
                    Sub(buildString {
                        append(if (u.s("role") == "owner") "OWNER" else "USER")
                        if (u.s("tierLabel").isNotEmpty()) append(" · ${u.s("tierLabel")} until ${fmtDate(u.l("memberUntil"))}")
                        if (u.b("disabled")) append(" · DISABLED")
                    })
                    Sub("Last seen ${fmtDate(u.l("lastSeen"))}")
                }
            }
        }
        sel?.let { UserDialog(it, { sel = null }, reload) }
    }
}

@Composable
fun UserDialog(u: M, close: () -> Unit, reload: () -> Unit) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var tier by remember { mutableStateOf("VIP") }; var days by remember { mutableStateOf("") }
    val uid = u.s("uid")
    fun doAct(action: String, extra: Map<String, Any?> = emptyMap()) =
        scope.act(ctx, { reload(); close() }) { Api.call("adminUpdateUser", mapOf("uid" to uid, "action" to action) + extra) }
    AlertDialog(
        onDismissRequest = close, containerColor = Surf, title = { Text(u.s("email"), fontSize = 16.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Sub("Membership"); TierChips(tier, { tier = it })
                OutlinedTextField(days, { days = it.filter(Char::isDigit) }, label = { Text("Days (blank = tier default)") }, singleLine = true)
                Button({ doAct("setMembership", mapOf("tier" to tier, "days" to (days.toIntOrNull() ?: 0))) }, Modifier.fillMaxWidth()) { Text("Activate / change membership") }
                if (u.s("tier").isNotEmpty()) OutlinedButton({ doAct("clearMembership") }, Modifier.fillMaxWidth()) { Text("Remove membership") }
                if (u.s("role") != "owner") {
                    if (u.b("disabled")) Button({ doAct("enable") }, Modifier.fillMaxWidth()) { Text("Enable account") }
                    else OutlinedButton({ doAct("disable") }, Modifier.fillMaxWidth()) { Text("Disable account", color = Bad) }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("Close") } },
    )
}

// Generic config editor: fields use dotted paths, server validates every key and value.
data class F(val path: String, val label: String, val kind: Char = 't') // t text, m multiline, n number, b bool

@Composable
fun ConfigEditor(fields: List<F>, note: String? = null) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    Load({ Api.call("adminGetConfig").m("config") }) { cfg, reload ->
        val vals = remember(cfg) { mutableStateMapOf<String, String>().apply { fields.forEach { this[it.path] = dig(cfg, it.path.split('.'))?.toString() ?: "" } } }
        Page {
            note?.let { Sub(it) }
            fields.forEach { f ->
                when (f.kind) {
                    'b' -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(f.label, Modifier.weight(1f)); Switch(vals[f.path] == "true", { vals[f.path] = it.toString() })
                    }
                    else -> OutlinedTextField(vals[f.path] ?: "", { vals[f.path] = it }, Modifier.fillMaxWidth(), label = { Text(f.label) }, minLines = if (f.kind == 'm') 4 else 1)
                }
            }
            Button({
                val patch = fields.associate { f ->
                    val v = vals[f.path] ?: ""
                    f.path to when (f.kind) { 'n' -> v.toDoubleOrNull()?.let { d -> if (d % 1.0 == 0.0) d.toLong() else d } ?: v; 'b' -> v == "true"; else -> v }
                }
                scope.act(ctx, { toast(ctx, "Saved"); reload() }) { Api.call("adminSetConfig", mapOf("patch" to patch)) }
            }, Modifier.fillMaxWidth()) { Text("Save changes") }
        }
    }
}

@Composable
fun AiPane() {
    var sub by remember { mutableStateOf("settings") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(sub == "settings", { sub = "settings" }, label = { Text("Model & prompt") })
            FilterChip(sub == "agents", { sub = "agents" }, label = { Text("AI Team agents") })
        }
        Box(Modifier.weight(1f)) {
            if (sub == "settings") ConfigEditor(listOf(F("model", "AI model ID"), F("maxTokens", "Max reply tokens", 'n'), F("systemPrompt", "System prompt", 'm')))
            else MapEditor("agents")
        }
    }
}

@Composable
fun TrialPane() = ConfigEditor(
    listOf(F("trialEnabled", "Free trial enabled for new users", 'b'), F("trialMinutes", "Trial length (minutes)", 'n')),
    "Applies to users who start their trial after you save. Existing trials keep the length they started with. The trial is calculated and enforced on the server.",
)

@Composable
fun ConfigPane() = ConfigEditor(listOf(
    F("appName", "App name"), F("maintenance", "Maintenance mode (blocks AI for users)", 'b'),
    F("maintenanceMessage", "Maintenance message", 'm'), F("paymentInstructions", "Payment instructions shown to users", 'm'),
))

@Composable
fun MembersPane() {
    val tiers = listOf("VIP", "VIP_PLUS", "CIP", "ULTRA_PRO_MAX")
    ConfigEditor(
        tiers.flatMap { t -> listOf(F("tiers.$t.label", "$t · display name"), F("tiers.$t.dailyMessages", "$t · messages/day (0 = unlimited)", 'n'), F("tiers.$t.defaultDays", "$t · default days", 'n')) },
        "Limits apply immediately. Activate or remove memberships from Users or Payments.",
    )
}

@Composable
fun PaymentsPane() {
    var status by remember { mutableStateOf("pending") }
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    Load({ Api.call("adminListPayments", mapOf("status" to status)).list("items") }, status) { items, reload ->
        Page {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("pending", "approved", "rejected").forEach { FilterChip(status == it, { status = it }, label = { Text(it) }) }
            }
            if (items.isEmpty()) Sub("Nothing here.")
            items.forEach { p ->
                var days by remember { mutableStateOf("") }
                Panel {
                    Text("${p.s("tier").replace('_', ' ')} — ${p.s("email")}", fontWeight = FontWeight.Bold)
                    Sub("Ref: ${p.s("reference")}"); if (p.s("note").isNotEmpty()) Sub("Note: ${p.s("note")}")
                    Sub(fmtDate(p.l("createdAt")))
                    if (p.s("status") == "pending") {
                        OutlinedTextField(days, { days = it.filter(Char::isDigit) }, label = { Text("Days (blank = default)") }, singleLine = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ scope.act(ctx, reload) { Api.call("adminReviewPayment", mapOf("id" to p.s("id"), "approve" to true, "days" to (days.toIntOrNull() ?: 0))) } }) { Text("Approve") }
                            OutlinedButton({ scope.act(ctx, reload) { Api.call("adminReviewPayment", mapOf("id" to p.s("id"), "approve" to false)) } }) { Text("Reject", color = Bad) }
                        }
                    } else Sub("Reviewed ${fmtDate(p.l("reviewedAt"))} by ${p.s("reviewedBy")}")
                }
            }
        }
    }
}

// Edit tools or agents stored in server config.
@Composable
fun MapEditor(kind: String) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var newName by remember { mutableStateOf("") }; var newPrompt by remember { mutableStateOf("") }
    Load({ Api.call("adminGetConfig").m("config").m(kind) }) { entries, reload ->
        Page {
            entries.forEach { (id, v) ->
                val e = v as M
                var name by remember(e) { mutableStateOf(e.s("name")) }; var prompt by remember(e) { mutableStateOf(e.s("prompt")) }
                var enabled by remember(e) { mutableStateOf(e.b("enabled")) }; var minTier by remember(e) { mutableStateOf(e.s("minTier").ifEmpty { "TRIAL" }) }
                Panel {
                    Sub(id)
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") })
                    OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth(), label = { Text("Prompt") }, minLines = 3)
                    if (kind == "tools") {
                        Row(verticalAlignment = Alignment.CenterVertically) { Text("Enabled", Modifier.weight(1f)); Switch(enabled, { enabled = it }) }
                        Sub("Minimum access"); TierChips(minTier, { minTier = it }, withTrial = true)
                    }
                    Button({
                        val body = mutableMapOf<String, Any?>("name" to name, "prompt" to prompt)
                        if (kind == "tools") { body["enabled"] = enabled; body["minTier"] = minTier }
                        scope.act(ctx, { toast(ctx, "Saved"); reload() }) { Api.call("adminSetConfig", mapOf("patch" to mapOf("$kind.$id" to body))) }
                    }) { Text("Save") }
                }
            }
            Panel {
                Title(if (kind == "tools") "Add tool" else "Add agent")
                OutlinedTextField(newName, { newName = it }, Modifier.fillMaxWidth(), label = { Text("Name") })
                OutlinedTextField(newPrompt, { newPrompt = it }, Modifier.fillMaxWidth(), label = { Text("Prompt") }, minLines = 3)
                Button({
                    val id = newName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(30)
                    val body = mutableMapOf<String, Any?>("name" to newName.trim(), "prompt" to newPrompt.trim())
                    if (kind == "tools") { body["enabled"] = true; body["minTier"] = "VIP" }
                    scope.act(ctx, { newName = ""; newPrompt = ""; reload() }) { Api.call("adminSetConfig", mapOf("patch" to mapOf("$kind.$id" to body))) }
                }, enabled = newName.isNotBlank() && newPrompt.isNotBlank()) { Text("Add") }
            }
        }
    }
}

@Composable
fun SecurityPane() {
    Load({ Api.call("adminOverview") }) { o, _ ->
        Page {
            Panel {
                Title("Owner identity"); Sub("Set in your Firestore Rules (never in the APK)"); Text(o.s("ownerMasked"), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Sub("Admin access requires a verified Google sign-in whose email matches this identity. Firestore rules check it on every admin read and write. Users cannot choose a role.")
            }
            Panel {
                Title("Blocking users"); Sub("Disable an account in Users. A disabled user is blocked from the app and the AI immediately.")
            }
            Title("Security events")
            ActivityList(o.list("activity").filter { it.s("type").let { t -> t.startsWith("user.") || t.startsWith("security") || t == "owner.login" } })
        }
    }
}

@Composable
fun KeyDialog(close: () -> Unit) {
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var key by remember { mutableStateOf("") }
    Load({ Api.call("adminKeyStatus") }) { st, reload ->
        AlertDialog(
            onDismissRequest = close, containerColor = Surf, title = { Text("AI key (Gemini)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (st.b("set")) "Key is set (ends with ${st.s("tail")})" else "No key saved yet", color = if (st.b("set")) Good else Bad)
                    Sub("1. Open aistudio.google.com/apikey and create a free key.\n2. Copy it and paste it below.\n3. Tap Save. Users get AI only while their trial or membership is active.")
                    OutlinedTextField(key, { key = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Paste API key") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = { TextButton({ scope.act(ctx, { key = ""; toast(ctx, "Key saved"); reload() }) { Api.call("adminSetKey", mapOf("key" to key)) } }, enabled = key.length >= 20) { Text("Save") } },
            dismissButton = { TextButton(close) { Text("Close") } },
        )
    }
}

package com.genius.urpita

import com.google.firebase.Timestamp
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

/**
 * Free-plan backend: talks to Firestore directly (Firestore Security Rules enforce who can do what)
 * and to Gemini directly (the key lives in Firestore keys/ai, readable only with an active trial/membership/owner). No client-side role is trusted: the Owner role comes from the
 * rules-protected meta/owner probe, and every admin write is accepted only if the rules say the
 * signed-in Google account is the owner.
 */
object Api {
    private val db get() = Firebase.firestore
    private val user get() = Firebase.auth.currentUser ?: throw IllegalStateException("Not signed in")
    private fun ms(v: Any?) = (v as? Timestamp)?.toDate()?.time
    private val TIERS = listOf("VIP", "VIP_PLUS", "CIP", "ULTRA_PRO_MAX")

    suspend fun call(name: String, d: Map<String, Any?> = emptyMap()): M = when (name) {
        "bootstrapUser" -> bootstrap()
        "getStatus" -> status()
        "chat" -> chat(d)
        "getHistory" -> history()
        "requestPremium" -> requestPremium(d)
        "myPayments" -> myPayments()
        "adminOverview" -> adminOverview()
        "adminListUsers" -> adminListUsers()
        "adminUpdateUser" -> adminUpdateUser(d)
        "adminListPayments" -> adminListPayments(d)
        "adminReviewPayment" -> adminReviewPayment(d)
        "adminGetConfig" -> mapOf("config" to config())
        "adminSetConfig" -> adminSetConfig(d)
        "adminSetKey" -> adminSetKey(d)
        "adminKeyStatus" -> adminKeyStatus()
        else -> throw IllegalArgumentException("Unknown call $name")
    }

    // The rules only let the owner Gmail read meta/owner (a missing doc is fine, a denied read is not).
    private suspend fun isOwner(): Boolean = try { db.document("meta/owner").get().await(); true }
    catch (e: FirebaseFirestoreException) { if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) false else throw e }

    private suspend fun config(): M {
        val s = db.document("config/app").get().await()
        return mergeDefaults(Defaults.CONFIG, s.data ?: emptyMap())
    }

    private fun publicConfig(c: M): M {
        val tools = c.m("tools").filterValues { (it as M).b("enabled") }.mapValues { mapOf("name" to (it.value as M).s("name"), "minTier" to (it.value as M).s("minTier")) }
        val agents = c.m("agents").mapValues { mapOf("name" to (it.value as M).s("name")) }
        return mapOf("appName" to c["appName"], "maintenance" to c["maintenance"], "maintenanceMessage" to c["maintenanceMessage"],
            "paymentInstructions" to c["paymentInstructions"], "trialMinutes" to c["trialMinutes"], "tiers" to c["tiers"], "tools" to tools, "agents" to agents)
    }

    private suspend fun log(type: String, detail: String) {
        runCatching { db.collection("activity").add(mapOf("type" to type, "actor" to (user.email ?: ""), "detail" to detail.take(300), "at" to FieldValue.serverTimestamp())).await() }
    }

    private suspend fun bootstrap(): M {
        val u = user; val email = u.email ?: throw Exception("Your Google account has no email.")
        val owner = isOwner()
        val cfgRef = db.document("config/app")
        if (owner && !cfgRef.get().await().exists()) cfgRef.set(Defaults.CONFIG).await()
        val cfg = config()
        val ref = db.document("users/${u.uid}")
        val snap = ref.get().await()
        if (!snap.exists()) {
            ref.set(mapOf("email" to email, "name" to (u.displayName ?: email.substringBefore('@')), "photo" to u.photoUrl?.toString(),
                "role" to (if (owner) "owner" else "user"), "createdAt" to FieldValue.serverTimestamp(), "lastSeen" to FieldValue.serverTimestamp(),
                "membership" to null, "disabled" to false)).await()
        } else {
            if (snap.getBoolean("disabled") == true && !owner) throw Exception("This account has been disabled by the owner.")
            ref.update("lastSeen", FieldValue.serverTimestamp()).await()
        }
        if (!owner && cfg.b("trialEnabled")) {
            val tr = db.document("trials/$email")
            if (!tr.get().await().exists()) tr.set(mapOf("startedAt" to FieldValue.serverTimestamp(), "minutes" to (cfg.l("trialMinutes") ?: 20L))).await()
        }
        if (owner) log("owner.login", "Owner signed in")
        return status()
    }

    private suspend fun status(): M {
        val u = user; val email = u.email ?: ""
        val owner = isOwner(); val cfg = config()
        val data = db.document("users/${u.uid}").get().await().data ?: throw Exception("Account not initialised")
        if (data["disabled"] == true && !owner) throw Exception("This account has been disabled by the owner.")
        val mem = data["membership"] as? Map<*, *>
        val exp = ms(mem?.get("expiresAt"))
        val tier = if (mem != null && exp != null && exp > System.currentTimeMillis()) mem["tier"] as? String else null
        var trialEnds: Long? = null
        if (!owner) {
            val t = db.document("trials/$email").get().await()
            if (t.exists()) trialEnds = (ms(t.get("startedAt")) ?: System.currentTimeMillis()) + (t.getLong("minutes") ?: 20L) * 60000
        }
        val now = System.currentTimeMillis()
        val used = (db.document("users/${u.uid}/usage/${dayKey()}").get().await().getLong("count") ?: 0L).toInt()
        val limit = tier?.let { cfg.m("tiers").m(it).i("dailyMessages") }?.takeIf { it > 0 }
        return mapOf("role" to (if (owner) "owner" else "user"), "email" to email, "name" to (data["name"] ?: ""),
            "tier" to (tier ?: ""), "tierLabel" to (tier?.let { cfg.m("tiers").m(it).s("label") } ?: ""),
            "memberUntil" to (if (tier != null) exp else null), "trialEndsAt" to trialEnds, "serverNow" to now,
            "usedToday" to used, "dailyLimit" to limit, "createdAt" to ms(data["createdAt"]), "config" to publicConfig(cfg))
    }

    private val RANK = mapOf("TRIAL" to 0, "VIP" to 1, "VIP_PLUS" to 2, "CIP" to 3, "ULTRA_PRO_MAX" to 4)
    private fun dayKey(): String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(Date())

    private suspend fun gemini(key: String, model: String, system: String, contents: org.json.JSONArray, maxTokens: Int): String =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", system))))
                .put("contents", contents).put("generationConfig", JSONObject().put("maxOutputTokens", maxTokens))
            val c = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 15000; readTimeout = 90000
                setRequestProperty("x-goog-api-key", key); setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
            if (code !in 200..299) throw Exception(when (code) {
                429 -> "The free AI quota is busy right now. Try again in a minute."
                400, 403 -> "The AI key is invalid or not allowed. Owner: re-save a valid Gemini key (key icon)."
                404 -> "AI model not found. Owner: set a valid model ID in AI Control."
                else -> "The AI service is unavailable right now ($code)."
            })
            val parts = JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            val reply = (0 until (parts?.length() ?: 0)).joinToString("") { parts!!.getJSONObject(it).optString("text") }.trim()
            if (reply.isEmpty()) throw Exception("The AI returned no answer. Try rephrasing.")
            reply
        }

    private suspend fun chat(d: M): M {
        val u = user; val s = status(); val cfg = config()
        val owner = s.s("role") == "owner"
        if (cfg.b("maintenance") && !owner) throw Exception(cfg.s("maintenanceMessage"))
        val tier = s.s("tier").ifEmpty { null }
        if (!owner && tier == null && (s.l("trialEndsAt") ?: 0L) <= System.currentTimeMillis())
            throw Exception("Your free trial has ended. Activate a premium membership to continue.")
        var text = d.s("message").trim()
        if (text.isEmpty() || text.length > 4000) throw Exception("Message must be 1–4000 characters")
        val toolId = d["tool"]?.toString()?.takeIf { it.isNotEmpty() && it != "null" }
        if (toolId != null) {
            val t = cfg.m("tools").m(toolId)
            if (!t.b("enabled")) throw Exception("Tool unavailable")
            val need = RANK[t.s("minTier")] ?: 0; val have = if (owner) 99 else (RANK[tier] ?: 0)
            if (have < need) throw Exception("This tool needs " + (if (need == 0) "an active trial" else cfg.m("tiers").m(t.s("minTier")).s("label")) + " or higher.")
            text = t.s("prompt") + "\n\n" + text
        }
        val limit = s.l("dailyLimit")?.toInt() ?: 0
        if (!owner && limit > 0 && s.i("usedToday") >= limit) throw Exception("Daily limit of $limit messages reached. Try again tomorrow.")
        // The key is readable ONLY while the Firestore rules see an active trial / membership / owner.
        val key = try { db.document("keys/ai").get().await().getString("gemini") }
        catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) throw Exception("Your free trial has ended. Activate a premium membership to continue.") else throw e
        }
        if (key.isNullOrBlank()) throw Exception("The owner has not added the AI key yet.")

        var system = cfg.s("systemPrompt")
        cfg.m("agents").m(d.s("agent")).s("prompt").takeIf { it.isNotEmpty() }?.let { system += "\n\nRole: $it" }
        val mem = runCatching { db.collection("users/${u.uid}/memory").orderBy("createdAt", Query.Direction.DESCENDING).limit(20).get().await().documents.mapNotNull { it.getString("text") } }.getOrDefault(emptyList())
        if (mem.isNotEmpty()) system += "\n\nThings the user asked you to remember:\n- " + mem.joinToString("\n- ")

        val contents = org.json.JSONArray(); var last = "model"
        (d["history"] as? List<*>)?.takeLast(10)?.forEach { h ->
            val m = h as? Map<*, *> ?: return@forEach
            val r = when (m["role"]) { "user" -> "user"; "assistant" -> "model"; else -> return@forEach }
            if (r == last) return@forEach
            contents.put(JSONObject().put("role", r).put("parts", org.json.JSONArray().put(JSONObject().put("text", m["content"].toString().take(4000)))))
            last = r
        }
        if (last == "user") contents.remove(contents.length() - 1)
        contents.put(JSONObject().put("role", "user").put("parts", org.json.JSONArray().put(JSONObject().put("text", text))))

        val uref = db.document("users/${u.uid}/usage/${dayKey()}")
        uref.set(mapOf("count" to FieldValue.increment(1), "day" to dayKey()), SetOptions.merge()).await()
        val reply = try { gemini(key, cfg.s("model"), system, contents, cfg.i("maxTokens").takeIf { it > 0 } ?: 2048) }
        catch (e: Exception) { runCatching { uref.set(mapOf("count" to FieldValue.increment(-1), "day" to dayKey()), SetOptions.merge()).await() }; throw e }
        runCatching {
            db.collection("users/${u.uid}/history").add(mapOf("prompt" to d.s("message").take(1000), "reply" to reply.take(8000),
                "agent" to d.s("agent").ifEmpty { "general" }, "tool" to toolId, "at" to FieldValue.serverTimestamp())).await()
        }
        return mapOf("reply" to reply)
    }

    private suspend fun adminSetKey(d: M): M {
        val k = d.s("key").trim()
        if (k.length < 20 || k.any { it.isWhitespace() }) throw Exception("That does not look like a valid API key.")
        db.document("keys/ai").set(mapOf("gemini" to k, "updatedAt" to FieldValue.serverTimestamp())).await()
        log("ai.key.update", "AI key updated")
        return mapOf("ok" to true)
    }

    private suspend fun adminKeyStatus(): M {
        val k = db.document("keys/ai").get().await().getString("gemini")
        return mapOf("set" to !k.isNullOrBlank(), "tail" to (k?.takeLast(4) ?: ""))
    }

    private suspend fun history(): M {
        val s = db.collection("users/${user.uid}/history").orderBy("at", Query.Direction.DESCENDING).limit(50).get().await()
        return mapOf("items" to s.documents.map { (it.data ?: emptyMap()) + mapOf("id" to it.id, "at" to ms(it.get("at"))) })
    }

    private suspend fun requestPremium(d: M): M {
        val tier = d.s("tier"); val ref = d.s("reference").trim()
        if (tier !in TIERS) throw Exception("Choose a membership tier")
        if (ref.length !in 3..100) throw Exception("Enter your payment reference (3–100 characters)")
        val u = user
        val pend = db.collection("payments").whereEqualTo("uid", u.uid).whereEqualTo("status", "pending").limit(1).get().await()
        if (!pend.isEmpty) throw Exception("You already have a pending request.")
        db.collection("payments").add(mapOf("uid" to u.uid, "email" to (u.email ?: ""), "tier" to tier, "reference" to ref,
            "note" to d.s("note").take(300), "status" to "pending", "createdAt" to FieldValue.serverTimestamp())).await()
        return mapOf("ok" to true)
    }

    private fun payRow(id: String, m: Map<String, Any?>): M = m + mapOf("id" to id, "createdAt" to ms(m["createdAt"]), "reviewedAt" to ms(m["reviewedAt"]))

    private suspend fun myPayments(): M {
        val s = db.collection("payments").whereEqualTo("uid", user.uid).limit(30).get().await()
        return mapOf("items" to s.documents.map { payRow(it.id, it.data ?: emptyMap()) }.sortedByDescending { it.l("createdAt") ?: 0L })
    }

    // ---------- owner only (Firestore rules reject everything below for non-owners) ----------
    private suspend fun adminOverview(): M {
        val cfg = config()
        val users = db.collection("users").count().get(AggregateSource.SERVER).await().count
        val members = db.collection("users").whereGreaterThan("membership.expiresAt", Timestamp.now()).count().get(AggregateSource.SERVER).await().count
        val pending = db.collection("payments").whereEqualTo("status", "pending").count().get(AggregateSource.SERVER).await().count
        val act = db.collection("activity").orderBy("at", Query.Direction.DESCENDING).limit(40).get().await()
        val e = user.email ?: ""
        return mapOf("users" to users, "members" to members, "pending" to pending, "serverNow" to System.currentTimeMillis(),
            "model" to cfg["model"], "maintenance" to cfg["maintenance"], "trialMinutes" to cfg["trialMinutes"], "trialEnabled" to cfg["trialEnabled"],
            "ownerMasked" to (e.substringBefore('@').take(2) + "***@" + e.substringAfter('@')),
            "activity" to act.documents.map { (it.data ?: emptyMap()) + mapOf("at" to ms(it.get("at"))) })
    }

    private suspend fun adminListUsers(): M {
        val cfg = config()
        val s = db.collection("users").orderBy("createdAt", Query.Direction.DESCENDING).limit(300).get().await()
        return mapOf("items" to s.documents.map { doc ->
            val u = doc.data ?: emptyMap(); val mem = u["membership"] as? Map<*, *>; val exp = ms(mem?.get("expiresAt"))
            val tier = if (mem != null && exp != null && exp > System.currentTimeMillis()) mem["tier"] as? String else null
            mapOf("uid" to doc.id, "email" to u["email"], "name" to u["name"], "role" to u["role"], "disabled" to (u["disabled"] == true),
                "tier" to (tier ?: ""), "tierLabel" to (tier?.let { cfg.m("tiers").m(it).s("label") } ?: ""), "memberUntil" to (if (tier != null) exp else null),
                "createdAt" to ms(u["createdAt"]), "lastSeen" to ms(u["lastSeen"]))
        })
    }

    private fun expiry(days: Int): Timestamp = Timestamp(Date(System.currentTimeMillis() + days * 86400000L))

    private suspend fun adminUpdateUser(d: M): M {
        val ref = db.document("users/${d.s("uid")}"); val s = ref.get().await()
        if (!s.exists()) throw Exception("User not found")
        val email = s.getString("email") ?: ""; val cfg = config()
        when (d.s("action")) {
            "setMembership" -> {
                val tier = d.s("tier"); if (tier !in TIERS) throw Exception("Invalid tier")
                val days = d.i("days").takeIf { it > 0 } ?: cfg.m("tiers").m(tier).i("defaultDays")
                if (days !in 1..3650) throw Exception("Days must be 1–3650")
                ref.update("membership", mapOf("tier" to tier, "expiresAt" to expiry(days))).await(); log("membership.set", "$email → $tier for ${days}d")
            }
            "clearMembership" -> { ref.update("membership", null).await(); log("membership.clear", email) }
            "disable" -> { if (s.getString("role") == "owner") throw Exception("The owner account cannot be disabled."); ref.update("disabled", true).await(); log("user.disable", email) }
            "enable" -> { ref.update("disabled", false).await(); log("user.enable", email) }
            else -> throw Exception("Unknown action")
        }
        return mapOf("ok" to true)
    }

    private suspend fun adminListPayments(d: M): M {
        val st = d.s("status").takeIf { it in listOf("pending", "approved", "rejected") } ?: "pending"
        val s = db.collection("payments").whereEqualTo("status", st).limit(200).get().await()
        return mapOf("items" to s.documents.map { payRow(it.id, it.data ?: emptyMap()) }.sortedByDescending { it.l("createdAt") ?: 0L })
    }

    private suspend fun adminReviewPayment(d: M): M {
        val pref = db.document("payments/${d.s("id")}"); val p = pref.get().await()
        if (!p.exists()) throw Exception("Request not found")
        if (p.getString("status") != "pending") throw Exception("Already reviewed")
        val approve = d.b("approve"); val batch = db.batch()
        if (approve) {
            val tier = p.getString("tier") ?: ""; val cfg = config()
            val days = d.i("days").takeIf { it > 0 } ?: cfg.m("tiers").m(tier).i("defaultDays")
            if (days !in 1..3650) throw Exception("Days must be 1–3650")
            batch.update(db.document("users/${p.getString("uid")}"), "membership", mapOf("tier" to tier, "expiresAt" to expiry(days)))
        }
        batch.update(pref, mapOf("status" to (if (approve) "approved" else "rejected"), "reviewedAt" to FieldValue.serverTimestamp(), "reviewedBy" to (user.email ?: "")))
        batch.commit().await()
        log(if (approve) "payment.approve" else "payment.reject", p.getString("email") ?: "")
        return mapOf("ok" to true)
    }

    private suspend fun adminSetConfig(d: M): M {
        val flat = d.m("patch"); if (flat.isEmpty()) throw Exception("Nothing to save")
        val nested = LinkedHashMap<String, Any?>()
        for ((k, v) in flat) {
            if (v is String && v.isBlank()) throw Exception("Fields cannot be empty")
            if (v is Number && v.toDouble() < 0) throw Exception("Numbers cannot be negative")
            if (k == "trialMinutes" && (v !is Number || v.toLong() !in 1..1440)) throw Exception("Trial minutes must be 1–1440")
            val p = k.split('.')
            var cur: MutableMap<String, Any?> = nested
            for (seg in p.dropLast(1)) {
                @Suppress("UNCHECKED_CAST")
                val nx = cur.getOrPut(seg) { LinkedHashMap<String, Any?>() } as MutableMap<String, Any?>
                cur = nx
            }
            cur[p.last()] = if (v is Number && v.toDouble() % 1.0 == 0.0) v.toLong() else v
        }
        db.document("config/app").set(nested, SetOptions.merge()).await()
        log("config.update", flat.keys.joinToString(", "))
        return mapOf("ok" to true)
    }
}

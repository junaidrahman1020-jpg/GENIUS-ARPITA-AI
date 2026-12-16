package com.genius.urpita

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

typealias M = Map<String, Any?>

fun M.s(k: String) = this[k]?.toString() ?: ""
fun M.l(k: String): Long? = (this[k] as? Number)?.toLong()
fun M.i(k: String): Int = (this[k] as? Number)?.toInt() ?: 0
fun M.b(k: String) = (this[k] as? Boolean) ?: false
@Suppress("UNCHECKED_CAST") fun M.m(k: String): M = (this[k] as? M) ?: emptyMap()
@Suppress("UNCHECKED_CAST") fun M.list(k: String): List<M> = (this[k] as? List<M>) ?: emptyList()

fun dig(m: M, path: List<String>): Any? {
    var cur: Any? = m
    for (k in path) cur = (cur as? Map<*, *>)?.get(k)
    return cur
}

fun fmtDate(ms: Long?): String =
    if (ms == null) "—" else SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))
fun fmtClock(sec: Long) = "%02d:%02d".format(sec / 60, sec % 60)
fun errMsg(e: Throwable) = e.message ?: "Something went wrong"

data class ChatMsg(val role: String, val text: String)

data class Sess(
    val role: String, val email: String, val name: String,
    val tier: String?, val tierLabel: String?, val memberUntil: Long?,
    val trialEndsAt: Long?, val skew: Long, val usedToday: Int, val dailyLimit: Int?,
    val config: M, val createdAt: Long?,
) {
    val isOwner get() = role == "owner"
    private fun now() = System.currentTimeMillis() + skew
    fun trialRemainingSec(): Long = maxOf(0L, ((trialEndsAt ?: 0L) - now()) / 1000)
    fun memberActive() = tier != null && memberUntil != null && memberUntil > now()
}

fun parseSess(r: M): Sess {
    val local = System.currentTimeMillis()
    return Sess(
        role = r.s("role"), email = r.s("email"), name = r.s("name"),
        tier = r.s("tier").ifEmpty { null }, tierLabel = r.s("tierLabel").ifEmpty { null },
        memberUntil = r.l("memberUntil"), trialEndsAt = r.l("trialEndsAt"),
        skew = (r.l("serverNow") ?: local) - local, usedToday = r.i("usedToday"),
        dailyLimit = r.l("dailyLimit")?.toInt(), config = r.m("config"), createdAt = r.l("createdAt"),
    )
}

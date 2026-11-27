package com.example.pengingat

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

val CATS = listOf("💼 Pekerjaan", "🤝 Meeting", "👨‍👩‍👧 Keluarga", "💰 Keuangan", "🎂 Acara", "🏥 Kesehatan", "📚 Pendidikan", "✈️ Perjalanan", "🛒 Belanja", "✅ Lainnya")
val CAT_COLORS = intArrayOf(0xFF4F46E5.toInt(), 0xFF0EA5E9.toInt(), 0xFFEC4899.toInt(), 0xFF16A34A.toInt(), 0xFFF59E0B.toInt(),
    0xFFEF4444.toInt(), 0xFF8B5CF6.toInt(), 0xFF14B8A6.toInt(), 0xFFF97316.toInt(), 0xFF6B7280.toInt())
val PRIO = listOf("🟢 Rendah", "🟡 Sedang", "🔴 Tinggi")
val PRIO_COLORS = intArrayOf(0xFF16A34A.toInt(), 0xFFF59E0B.toInt(), 0xFFDC2626.toInt())
val REPEATS = listOf("Tidak berulang", "Setiap hari", "Hari kerja (Sen–Jum)", "Setiap minggu")

// state: 0 aktif, 1 selesai, 2 dibatalkan, 3 arsip
data class Item(
    var id: Long, var title: String, var desc: String = "", var loc: String = "", var notes: String = "",
    var time: Long, var end: Long = 0, var repeat: Int = 0, var state: Int = 0, var lead: Int = 0,
    var prio: Int = 1, var cat: Int = 9, var alarm: Boolean = true, var vibrate: Boolean = true,
    var sound: String = "", var doneAt: Long = 0
)

object Store {
    private fun sp(c: Context) = c.getSharedPreferences("pengingat", Context.MODE_PRIVATE)

    private fun toJson(i: Item) = JSONObject().put("id", i.id).put("title", i.title).put("desc", i.desc).put("loc", i.loc)
        .put("notes", i.notes).put("time", i.time).put("end", i.end).put("repeat", i.repeat).put("state", i.state)
        .put("lead", i.lead).put("prio", i.prio).put("cat", i.cat).put("alarm", i.alarm).put("vibrate", i.vibrate)
        .put("sound", i.sound).put("doneAt", i.doneAt)

    private fun fromJson(o: JSONObject) = Item(
        o.getLong("id"), o.getString("title"), o.optString("desc", ""), o.optString("loc", ""), o.optString("notes", ""),
        o.getLong("time"), o.optLong("end", 0), o.optInt("repeat", 0),
        o.optInt("state", if (o.optBoolean("done", false)) 1 else 0), o.optInt("lead", 0), o.optInt("prio", 1),
        o.optInt("cat", 9), o.optBoolean("alarm", true), o.optBoolean("vibrate", true), o.optString("sound", ""), o.optLong("doneAt", 0)
    )

    fun parse(s: String): List<Item> { val a = JSONArray(s); return List(a.length()) { fromJson(a.getJSONObject(it)) } }
    fun raw(c: Context): String = sp(c).getString("items", "[]") ?: "[]"
    fun load(c: Context): MutableList<Item> = parse(raw(c)).toMutableList()

    fun save(c: Context, list: List<Item>) {
        val a = JSONArray(); list.forEach { a.put(toJson(it)) }
        sp(c).edit().putString("items", a.toString()).apply()
        PengingatWidget.refresh(c)
    }

    fun importJson(c: Context, s: String): Int {
        val l = parse(s); load(c).forEach { cancel(c, it) }; save(c, l); rescheduleAll(c); return l.size
    }

    fun clearAll(c: Context) { load(c).forEach { cancel(c, it) }; save(c, emptyList()) }

    fun next(it: Item, after: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance().apply { timeInMillis = it.time }
        do {
            c.add(Calendar.DAY_OF_YEAR, if (it.repeat == 3) 7 else 1)
            if (it.repeat == 2) while (c.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) c.add(Calendar.DAY_OF_YEAR, 1)
        } while (c.timeInMillis <= after)
        return c.timeInMillis
    }

    // slot 0 = alarm utama, 1 = alarm tunda (berulang), 2 = pengingat awal
    private fun pending(c: Context, it: Item, slot: Int): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java).putExtra("id", it.id).putExtra("title", it.title).putExtra("pre", slot == 2)
        return PendingIntent.getBroadcast(c, it.id.toInt() * 3 + slot, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun set(c: Context, it: Item, at: Long, slot: Int) {
        if (at <= System.currentTimeMillis()) return
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        c.getSystemService(AlarmManager::class.java).setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pending(c, it, slot))
    }

    fun schedule(c: Context, it: Item, at: Long = it.time, slot: Int = 0) {
        set(c, it, at, slot)
        if (slot == 0) {
            if (it.lead > 0) set(c, it, it.time - it.lead * 60_000L, 2)
            else c.getSystemService(AlarmManager::class.java).cancel(pending(c, it, 2))
        }
    }

    fun cancel(c: Context, it: Item) {
        val am = c.getSystemService(AlarmManager::class.java)
        for (s in 0..2) am.cancel(pending(c, it, s))
    }

    fun rescheduleAll(c: Context) {
        val list = load(c); val now = System.currentTimeMillis()
        list.filter { it.state == 0 }.forEach {
            if (it.time <= now && it.repeat != 0) it.time = next(it)
            if (it.time > now) schedule(c, it)
        }
        save(c, list)
    }
}

object Hist {
    private fun sp(c: Context) = c.getSharedPreferences("hist", Context.MODE_PRIVATE)
    fun list(c: Context): List<Pair<String, Long>> {
        val a = JSONArray(sp(c).getString("h", "[]"))
        return List(a.length()) { val o = a.getJSONObject(it); o.getString("t") to o.getLong("w") }
    }
    fun add(c: Context, t: String, w: Long) {
        val a = JSONArray(sp(c).getString("h", "[]")); val n = JSONArray()
        n.put(JSONObject().put("t", t).put("w", w))
        for (i in 0 until minOf(a.length(), 99)) n.put(a.get(i))
        sp(c).edit().putString("h", n.toString()).apply()
    }
    fun clear(c: Context) = sp(c).edit().putString("h", "[]").apply()
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun sound(c: Context): String? = sp(c).getString("sound", null)
    fun setSound(c: Context, s: String?) = sp(c).edit().putString("sound", s).apply()
    fun snooze(c: Context) = sp(c).getInt("snooze", 5)
    fun setSnooze(c: Context, n: Int) = sp(c).edit().putInt("snooze", n).apply()
    fun vibrate(c: Context) = sp(c).getBoolean("vibrate", true)
    fun setVibrate(c: Context, v: Boolean) = sp(c).edit().putBoolean("vibrate", v).apply()
    fun duration(c: Context) = sp(c).getInt("duration", 2)
    fun setDuration(c: Context, n: Int) = sp(c).edit().putInt("duration", n).apply()
    fun theme(c: Context) = sp(c).getInt("theme", 0)
    fun setTheme(c: Context, n: Int) = sp(c).edit().putInt("theme", n).apply()
    fun target(c: Context) = sp(c).getInt("target", 20)
    fun setTarget(c: Context, n: Int) = sp(c).edit().putInt("target", n).apply()
    fun asked(c: Context) = sp(c).getBoolean("fsAsked", false)
    fun setAsked(c: Context) = sp(c).edit().putBoolean("fsAsked", true).apply()
    fun askedOverlay(c: Context) = sp(c).getBoolean("ovAsked", false)
    fun setAskedOverlay(c: Context) = sp(c).edit().putBoolean("ovAsked", true).apply()
}

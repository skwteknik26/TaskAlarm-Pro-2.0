package com.example.pengingat

import android.Manifest
import android.app.*
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfDocument
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : Activity() {
    private val loc = Locale("id", "ID")
    private val fDay = SimpleDateFormat("EEE, d MMM yyyy", loc)
    private val fShort = SimpleDateFormat("EEE, d MMM", loc)
    private val fTime = SimpleDateFormat("HH:mm", loc)
    private val fMonth = SimpleDateFormat("MMMM yyyy", loc)
    private val DAY = 86_400_000L
    private var cBg = 0; private var cCard = 0; private var cTx = 0; private var cMut = 0; private var cPri = 0; private var cOn = 0
    private val cRed = Color.parseColor("#DC2626")
    private var night = false
    private lateinit var scroll: ScrollView
    private lateinit var nav: LinearLayout
    private var tab = 0
    private var sub: String? = null
    private var calMode = 0; private var calCat = -1
    private var selDay: Calendar = Calendar.getInstance()
    private var calMonth: Calendar = Calendar.getInstance()
    private var taskTab = 0; private var fPrio = -1; private var fCat = -1; private var sortPrio = false
    private var histTab = 0
    private var onPicked: ((Uri?) -> Unit)? = null
    private var pendingBytes: ByteArray? = null

    // ---------- Helper UI ----------
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun round(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun btn(t: String, bg: Int, fg: Int, f: () -> Unit) = tv(t, 15f, fg, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(14), dp(12), dp(14), dp(12)); background = round(bg, 12); setOnClickListener { f() }
    }
    private fun chip(t: String, f: () -> Unit) = tv(t, 13f, cTx).apply {
        setPadding(dp(12), dp(8), dp(12), dp(8)); background = round(cCard, 20); setOnClickListener { f() }
    }
    private fun sec(col: LinearLayout, t: String) = col.addView(tv(t, 12f, cMut, true).apply { setPadding(dp(4), dp(18), 0, dp(2)) })
    private fun head(col: LinearLayout, t: String) {
        val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        if (sub != null) r.addView(tv("←", 24f, cTx).apply { setPadding(0, 0, dp(12), 0); setOnClickListener { sub = null; show() } })
        r.addView(tv(t, 24f, cTx, true)); col.addView(r)
    }
    private fun line(label: String, value: String, f: (() -> Unit)? = null): View {
        val r = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; background = round(cCard, 14); setPadding(dp(14), dp(14), dp(14), dp(14))
            if (f != null) setOnClickListener { f() }
        }
        r.addView(tv(label, 15f, cTx), LinearLayout.LayoutParams(0, -2, 1f)); r.addView(tv(value, 14f, cMut)); return r
    }
    private fun infoCard(t: String) = tv(t, 15f, cTx).apply { background = round(cCard, 14); setPadding(dp(14), dp(12), dp(14), dp(12)) }
    private fun bar(pct: Int, color: Int): View {
        val r = LinearLayout(this).apply { background = round(Color.argb(60, 128, 128, 128), 4) }
        r.addView(View(this).apply { background = round(color, 4) }, LinearLayout.LayoutParams(0, dp(8), pct.coerceIn(0, 100).toFloat()))
        r.addView(View(this), LinearLayout.LayoutParams(0, dp(8), (100 - pct.coerceIn(0, 100)).toFloat()))
        return r
    }
    private fun choiceRow(opts: List<String>, sel: Int, set: (Int) -> Unit): View {
        val row = LinearLayout(this); val views = ArrayList<TextView>(); var cur = sel
        fun paint() = views.forEachIndexed { i, v -> v.background = round(if (i == cur) cPri else cCard, 20); v.setTextColor(if (i == cur) cOn else cTx) }
        opts.forEachIndexed { i, o ->
            val v = tv(o, 13f, cTx).apply { setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { cur = i; set(i); paint() } }
            views.add(v); row.addView(v, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
        }
        paint()
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }
    private fun pick(title: String, opts: List<String>, cb: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setItems(opts.toTypedArray()) { _, i -> cb(i) }.show()
    }
    private fun pickCat(cb: (Int) -> Unit) = pick("Kategori", listOf("Semua") + CATS) { cb(it - 1) }
    private fun cycle(list: List<Int>, cur: Int) = list[(list.indexOf(cur) + 1) % list.size]
    private fun info(title: String, msg: String) = AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("Tutup", null).show()

    // ---------- Tanggal ----------
    private fun dayStart(c: Calendar): Long {
        val x = c.clone() as Calendar
        x.set(Calendar.HOUR_OF_DAY, 0); x.set(Calendar.MINUTE, 0); x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0)
        return x.timeInMillis
    }
    private fun dayStart(ms: Long) = dayStart(Calendar.getInstance().apply { timeInMillis = ms })
    private fun weekStart(ms: Long) = dayStart(ms) - ((Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.DAY_OF_WEEK) + 5) % 7) * DAY
    private fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    // ---------- Lifecycle ----------
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        night = when (Prefs.theme(this)) {
            1 -> false; 2 -> true
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        cBg = Color.parseColor(if (night) "#0F1220" else "#F4F5FA")
        cCard = Color.parseColor(if (night) "#1A1F36" else "#FFFFFF")
        cTx = Color.parseColor(if (night) "#EEF0F7" else "#1B1F2A")
        cMut = Color.parseColor(if (night) "#9AA1B5" else "#6B7280")
        cPri = Color.parseColor(if (night) "#818CF8" else "#4F46E5")
        cOn = Color.parseColor(if (night) "#0F1220" else "#FFFFFF")
        window.statusBarColor = cBg; window.navigationBarColor = cBg
        if (!night) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(cBg) }
        val frame = FrameLayout(this)
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        frame.addView(tv("＋", 30f, cOn).apply {
            gravity = Gravity.CENTER; background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cPri) }
            setOnClickListener { openEditor(null) }
        }, FrameLayout.LayoutParams(dp(58), dp(58), Gravity.END or Gravity.BOTTOM).apply { rightMargin = dp(20); bottomMargin = dp(20) })
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        nav = LinearLayout(this).apply { setBackgroundColor(cCard); setPadding(0, dp(6), 0, dp(6)) }
        listOf("🏠\nHome", "📅\nKalender", "✅\nTugas", "📊\nStatistik", "⚙️\nPengaturan").forEachIndexed { i, t ->
            nav.addView(tv(t, 11f, cMut).apply { gravity = Gravity.CENTER; setOnClickListener { tab = i; sub = null; show() } },
                LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav)
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() {
        super.onResume()
        if (!Settings.canDrawOverlays(this) && !Prefs.askedOverlay(this)) {
            Prefs.setAskedOverlay(this)
            AlertDialog.Builder(this).setTitle("Tampil di atas aplikasi lain")
                .setMessage("Agar pengingat langsung muncul di atas aplikasi apa pun (juga saat layar terkunci), aktifkan izin \"Tampil di atas aplikasi lain\" untuk TaskAlarm Pro.")
                .setPositiveButton("Buka Pengaturan") { _, _ -> openOverlaySettings() }.setNegativeButton("Nanti", null).show()
        } else if (Build.VERSION.SDK_INT >= 34 && !Prefs.asked(this) &&
            !getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
            Prefs.setAsked(this)
            startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
        }
        show()
    }

    private fun openOverlaySettings() = startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (sub != null) { sub = null; show() } else super.onBackPressed() }

    private fun show() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(20), dp(16), dp(96)) }
        when (sub) {
            "alarm" -> alarmScreen(col); "riwayat" -> histScreen(col); "data" -> dataScreen(col)
            else -> when (tab) { 0 -> home(col); 1 -> calendar(col); 2 -> tasks(col); 3 -> stats(col); else -> settings(col) }
        }
        scroll.removeAllViews(); scroll.addView(col)
        for (i in 0 until nav.childCount) (nav.getChildAt(i) as TextView).setTextColor(if (sub == null && i == tab) cPri else cMut)
    }

    // ---------- Kartu kegiatan ----------
    private fun card(m: Item): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; background = round(cCard, 16); setPadding(dp(10), dp(12), dp(12), dp(12))
            setOnClickListener { if (m.state == 0) openEditor(m) else histActions(m) }
        }
        row.addView(View(this).apply { background = round(PRIO_COLORS[m.prio.coerceIn(0, 2)], 3) }, LinearLayout.LayoutParams(dp(4), dp(44)).apply { rightMargin = dp(10) })
        row.addView(tv(if (m.state == 0) "○" else "●", 26f, cPri).apply { setPadding(0, 0, dp(12), 0); setOnClickListener { toggle(m) } })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(CATS[m.cat.coerceIn(0, 9)].substringBefore(' ') + " " + m.title, 16f, if (m.state == 0) cTx else cMut, true)
            .apply { if (m.state != 0) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG })
        val d = Date(m.time)
        col.addView(tv(fShort.format(d) + " · " + fTime.format(d) + (if (m.end > 0) "–" + fTime.format(Date(m.end)) else "") +
            (if (m.loc.isNotBlank()) " · 📍 " + m.loc else "") + (if (m.repeat != 0) " · 🔁" else "") +
            (if (m.lead > 0) " · ⏳${m.lead}m" else "") + (if (!m.alarm) " · 🔕" else ""), 13f, cMut))
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        return row
    }

    private fun toggle(m: Item) {
        val all = Store.load(this); val t = all.find { it.id == m.id } ?: return; val now = System.currentTimeMillis()
        if (t.state == 0 && t.repeat != 0) {
            val old = t.time; t.time = Store.next(t); if (t.end > 0) t.end += t.time - old
            Store.cancel(this, t); Store.schedule(this, t)
        } else if (t.state == 0) { t.state = 1; t.doneAt = now; Store.cancel(this, t) }
        else { t.state = 0; t.doneAt = 0; if (t.time > now) Store.schedule(this, t) }
        Store.save(this, all); show()
    }

    private fun setState(m: Item, st: Int) {
        val all = Store.load(this); val t = all.find { it.id == m.id } ?: return
        t.state = st
        if (st == 0) { t.doneAt = 0; if (t.time > System.currentTimeMillis()) Store.schedule(this, t) } else Store.cancel(this, t)
        Store.save(this, all); show()
    }

    private fun delete(m: Item) {
        Store.cancel(this, m); Store.save(this, Store.load(this).filter { it.id != m.id }); show()
    }

    private fun histActions(m: Item) {
        val ops = ArrayList<String>(); ops.add("Jadikan aktif"); if (m.state == 1) ops.add("Arsipkan"); ops.add("Hapus")
        pick(m.title, ops) { i ->
            when (ops[i]) { "Jadikan aktif" -> setState(m, 0); "Arsipkan" -> setState(m, 3); else -> delete(m) }
        }
    }

    private fun persist(item: Item) {
        val all = Store.load(this); all.removeAll { it.id == item.id }; all.add(item)
        Store.save(this, all); Store.cancel(this, item); if (item.state == 0) Store.schedule(this, item); show()
    }

    // ---------- Input cepat & suara ----------
    private fun quickAdd(raw: String): Boolean {
        val p = Quick.parse(raw)
        if (p.title.isBlank()) { toast("Tulis nama kegiatan dulu"); return false }
        if (p.time == null) { openEditor(null, p.title); return true }
        val cat = Quick.cat(p.title)
        persist(Item(System.currentTimeMillis(), p.title, time = p.time, cat = cat, lead = if (cat == 1 || cat == 0) 15 else 0))
        toast("Alarm diset: " + fShort.format(Date(p.time)) + " " + fTime.format(Date(p.time)))
        return true
    }

    private fun voice() {
        try {
            startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID").putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan kegiatan Anda…"), 8)
        } catch (e: ActivityNotFoundException) { toast("Input suara tidak tersedia di perangkat ini") }
    }

    private fun quickBar(): View {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val q = EditText(this).apply {
            hint = "🤖 mis. Meeting dengan tim besok jam 8 pagi"; setHintTextColor(cMut); setTextColor(cTx); textSize = 15f
            setSingleLine(); background = round(cCard, 14); setPadding(dp(14), dp(12), dp(14), dp(12)); imeOptions = EditorInfo.IME_ACTION_DONE
        }
        q.setOnEditorActionListener { _, _, _ -> if (quickAdd(q.text.toString())) q.text.clear(); true }
        row.addView(q, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(btn("＋", cPri, cOn) { if (quickAdd(q.text.toString())) q.text.clear() }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        row.addView(btn("🎤", cCard, cTx) { voice() }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        return row
    }

    // ---------- HOME ----------
    private fun home(col: LinearLayout) {
        val all = Store.load(this); val now = System.currentTimeMillis()
        val act = all.filter { it.state == 0 }
        val ts = dayStart(now); val te = ts + DAY - 1
        val today = act.filter { it.time in ts..te }.sortedBy { it.time }
        val doneToday = all.count { it.state == 1 && it.doneAt in ts..te }
        val total = doneToday + today.size
        val pct = if (total == 0) 0 else doneToday * 100 / total
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greet = when { h < 11 -> "Selamat Pagi"; h < 15 -> "Selamat Siang"; h < 18 -> "Selamat Sore"; else -> "Selamat Malam" }
        val hero = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(cPri, 20); setPadding(dp(18), dp(16), dp(18), dp(16)) }
        hero.addView(tv("Halo, $greet", 20f, cOn, true))
        hero.addView(tv("${act.size} Tugas Aktif", 15f, cOn).apply { setPadding(0, dp(6), 0, 0) })
        hero.addView(tv("${today.size} Deadline Hari Ini", 15f, cOn))
        hero.addView(tv("Progress Hari Ini $pct%", 13f, cOn).apply { setPadding(0, dp(10), 0, dp(4)) })
        hero.addView(bar(pct, cOn))
        col.addView(hero)
        col.addView(quickBar(), lp(12))
        val qa = LinearLayout(this)
        listOf("🔔 Alarm" to "alarm", "📂 Riwayat" to "riwayat", "☁️ Data" to "data").forEach { (t, s) ->
            qa.addView(btn(t, cCard, cTx) { sub = s; show() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        }
        col.addView(qa, lp(10))
        sec(col, "JADWAL HARI INI")
        if (today.isEmpty()) col.addView(tv("Tidak ada jadwal hari ini 🎉", 14f, cMut)) else today.take(5).forEach { col.addView(card(it), lp(8)) }
        sec(col, "ALARM TERDEKAT")
        val na = act.filter { it.alarm && it.time > now }.minByOrNull { it.time }
        col.addView(infoCard(na?.let { "Alarm berikutnya:\n${it.title}\n${fTime.format(Date(it.time))} · ${fShort.format(Date(it.time))}" } ?: "Tidak ada alarm aktif"))
        sec(col, "DEADLINE TERDEKAT")
        val dl = act.filter { it.time >= now && it.prio == 2 }.minByOrNull { it.time } ?: act.filter { it.time >= now }.minByOrNull { it.time }
        col.addView(infoCard(dl?.let { "${PRIO[it.prio.coerceIn(0, 2)]}  ${it.title}\n${fShort.format(Date(it.time))} · ${fTime.format(Date(it.time))}" } ?: "Tidak ada deadline"))
        val ws = weekStart(now); val wd = all.count { (it.state == 1 || it.state == 3) && it.doneAt in ws until ws + 7 * DAY }
        sec(col, "TARGET MINGGUAN")
        col.addView(tv("$wd/${Prefs.target(this)} tugas selesai", 15f, cTx, true))
        col.addView(bar(wd * 100 / maxOf(1, Prefs.target(this)), cPri), lp(6))
    }

    // ---------- KALENDER ----------
    private fun calendar(col: LinearLayout) {
        val all = Store.load(this).filter { it.state == 0 && (calCat < 0 || it.cat == calCat) }
        head(col, "📅 Kalender")
        col.addView(choiceRow(listOf("Bulan", "Minggu", "Agenda"), calMode) { calMode = it; show() }, lp(10))
        col.addView(chip("Kategori: " + (if (calCat < 0) "Semua" else CATS[calCat]) + " ▾") { pickCat { calCat = it; show() } }, lp(8))
        when (calMode) {
            0 -> { monthGrid(col, all); dayList(col, all) }
            1 -> weekView(col, all)
            else -> agenda(col, all)
        }
    }

    private fun navRow(title: String, prev: () -> Unit, next: () -> Unit): View {
        val n = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        n.addView(tv("◀", 20f, cTx).apply { setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { prev() } })
        n.addView(tv(title, 17f, cTx, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
        n.addView(tv("▶", 20f, cTx).apply { setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { next() } })
        return n
    }

    private fun monthGrid(col: LinearLayout, all: List<Item>) {
        val first = calMonth.clone() as Calendar; first.set(Calendar.DAY_OF_MONTH, 1)
        col.addView(navRow(fMonth.format(first.time), { calMonth.add(Calendar.MONTH, -1); show() }, { calMonth.add(Calendar.MONTH, 1); show() }), lp(10))
        val hd = LinearLayout(this)
        listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min").forEach { hd.addView(tv(it, 12f, cMut).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f)) }
        col.addView(hd, lp(4))
        val firstDow = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val days = first.getActualMaximum(Calendar.DAY_OF_MONTH)
        val rows = (firstDow + days + 6) / 7
        val today = Calendar.getInstance()
        for (r in 0 until rows) {
            val row = LinearLayout(this)
            for (c in 0..6) {
                val d = r * 7 + c - firstDow + 1
                if (d < 1 || d > days) { row.addView(View(this), LinearLayout.LayoutParams(0, dp(54), 1f)); continue }
                val cell = Calendar.getInstance().apply { set(first.get(Calendar.YEAR), first.get(Calendar.MONTH), d, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
                val cs = cell.timeInMillis
                val its = all.filter { it.time in cs until cs + DAY }
                val isSel = sameDay(cell, selDay); val isToday = sameDay(cell, today)
                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(4), 0, 0)
                    if (isSel) background = round(cPri, 12)
                    setOnClickListener { selDay = cell; show() }
                }
                box.addView(tv("$d", 14f, if (isSel) cOn else if (isToday) cPri else cTx, isToday || isSel))
                val ss = SpannableStringBuilder()
                its.map { it.cat }.distinct().take(3).forEach { k ->
                    val st = ss.length; ss.append("●"); ss.setSpan(ForegroundColorSpan(CAT_COLORS[k.coerceIn(0, 9)]), st, ss.length, 0)
                }
                box.addView(TextView(this).apply { text = ss; textSize = 9f })
                row.addView(box, LinearLayout.LayoutParams(0, dp(54), 1f))
            }
            col.addView(row)
        }
    }

    private fun dayList(col: LinearLayout, all: List<Item>) {
        val s = dayStart(selDay)
        sec(col, fDay.format(selDay.time).uppercase())
        val l = all.filter { it.time in s until s + DAY }.sortedBy { it.time }
        if (l.isEmpty()) col.addView(tv("Tidak ada kegiatan", 14f, cMut)) else l.forEach { col.addView(card(it), lp(8)) }
    }

    private fun weekView(col: LinearLayout, all: List<Item>) {
        val ws = weekStart(selDay.timeInMillis)
        col.addView(navRow(fShort.format(Date(ws)) + " – " + fShort.format(Date(ws + 6 * DAY)),
            { selDay = (selDay.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }; show() },
            { selDay = (selDay.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 7) }; show() }), lp(10))
        val todayS = dayStart(System.currentTimeMillis())
        for (i in 0..6) {
            val s = ws + i * DAY
            sec(col, fShort.format(Date(s)).uppercase() + if (s == todayS) "  • HARI INI" else "")
            val l = all.filter { it.time in s until s + DAY }.sortedBy { it.time }
            if (l.isEmpty()) col.addView(tv("—", 14f, cMut)) else l.forEach { col.addView(card(it), lp(8)) }
        }
    }

    private fun agenda(col: LinearLayout, all: List<Item>) {
        var last = -1L
        val l = all.filter { it.time >= dayStart(System.currentTimeMillis()) }.sortedBy { it.time }.take(60)
        if (l.isEmpty()) col.addView(tv("Belum ada agenda", 14f, cMut).apply { setPadding(0, dp(16), 0, 0) })
        for (m in l) {
            val ds = dayStart(m.time)
            if (ds != last) { sec(col, fDay.format(Date(m.time)).uppercase()); last = ds }
            col.addView(card(m), lp(8))
        }
    }

    // ---------- TUGAS ----------
    private fun tasks(col: LinearLayout) {
        head(col, "✅ Tugas")
        col.addView(choiceRow(listOf("Semua", "Hari Ini", "Besok", "Minggu Ini", "Selesai"), taskTab) { taskTab = it; show() }, lp(10))
        val fr = LinearLayout(this)
        fun add(v: View) = fr.addView(v, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
        add(chip("Prioritas: " + (if (fPrio < 0) "Semua" else PRIO[fPrio]) + " ▾") { pick("Prioritas", listOf("Semua") + PRIO) { fPrio = it - 1; show() } })
        add(chip("Kategori: " + (if (fCat < 0) "Semua" else CATS[fCat].substringBefore(' ')) + " ▾") { pickCat { fCat = it; show() } })
        add(chip("Urut: " + (if (sortPrio) "Prioritas" else "Deadline")) { sortPrio = !sortPrio; show() })
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(fr) }, lp(8))
        val all = Store.load(this); val now = System.currentTimeMillis()
        val ts = dayStart(now); val te = ts + DAY - 1; val we = weekStart(now) + 7 * DAY - 1
        var l = when (taskTab) {
            0 -> all.filter { it.state == 0 }
            1 -> all.filter { it.state == 0 && it.time in ts..te }
            2 -> all.filter { it.state == 0 && it.time in te + 1..te + DAY }
            3 -> all.filter { it.state == 0 && it.time in ts..we }
            else -> all.filter { it.state == 1 }
        }
        if (fPrio >= 0) l = l.filter { it.prio == fPrio }
        if (fCat >= 0) l = l.filter { it.cat == fCat }
        l = if (sortPrio) l.sortedWith(compareByDescending<Item> { it.prio }.thenBy { it.time }) else l.sortedBy { it.time }
        if (l.isEmpty()) col.addView(tv("Tidak ada tugas.", 14f, cMut).apply { setPadding(0, dp(24), 0, 0); gravity = Gravity.CENTER })
        l.forEach { col.addView(card(it), lp(8)) }
    }

    // ---------- STATISTIK ----------
    private inner class Bars(c: Context, val vals: List<Int>, val labels: List<String>) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), dp(150))
        override fun onDraw(cv: Canvas) {
            val mx = maxOf(1, vals.maxOrNull() ?: 1); val n = vals.size; val w = width.toFloat() / n
            val top = dp(18).toFloat(); val h = height - top - dp(22)
            p.textAlign = Paint.Align.CENTER; p.textSize = dp(11).toFloat()
            for (i in 0 until n) {
                val bh = h * vals[i] / mx; val x = i * w + w * 0.2f
                p.color = cPri; cv.drawRoundRect(x, top + h - bh, x + w * 0.6f, top + h, 8f, 8f, p)
                p.color = cTx; cv.drawText("${vals[i]}", x + w * 0.3f, top + h - bh - 6f, p)
                p.color = cMut; cv.drawText(labels[i], x + w * 0.3f, height - 6f, p)
            }
        }
    }

    private fun stats(col: LinearLayout) {
        head(col, "📊 Statistik")
        val all = Store.load(this); val now = System.currentTimeMillis()
        val done = all.count { it.state == 1 || it.state == 3 }
        val late = all.count { it.state == 0 && it.time < now }
        val active = all.count { it.state == 0 }
        val boxes = LinearLayout(this)
        fun box(n: Int, label: String, color: Int) {
            val b = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = round(cCard, 14); setPadding(0, dp(14), 0, dp(14)) }
            b.addView(tv("$n", 26f, color, true)); b.addView(tv(label, 12f, cMut))
            boxes.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        }
        box(done, "Selesai", CAT_COLORS[3]); box(late, "Tertunda", cRed); box(active, "Aktif", cPri)
        col.addView(boxes, lp(12))
        sec(col, "PRODUKTIVITAS 7 HARI")
        val vals = ArrayList<Int>(); val labels = ArrayList<String>(); val f = SimpleDateFormat("EEE", loc)
        for (i in 6 downTo 0) {
            val s = dayStart(now) - i * DAY
            vals.add(all.count { (it.state == 1 || it.state == 3) && it.doneAt in s until s + DAY }); labels.add(f.format(Date(s)))
        }
        col.addView(Bars(this, vals, labels), LinearLayout.LayoutParams(-1, -2))
        sec(col, "JAM TERSIBUK")
        val hrs = IntArray(24)
        all.forEach { hrs[Calendar.getInstance().apply { timeInMillis = it.time }.get(Calendar.HOUR_OF_DAY)]++ }
        val bh = hrs.indices.maxByOrNull { hrs[it] } ?: 0
        col.addView(infoCard(if (hrs[bh] == 0) "Belum ada data" else "%02d:00–%02d:59  (%d kegiatan)".format(bh, bh, hrs[bh])))
        val ws = weekStart(now); val wd = all.count { (it.state == 1 || it.state == 3) && it.doneAt in ws until ws + 7 * DAY }
        sec(col, "TARGET MINGGUAN")
        col.addView(tv("$wd/${Prefs.target(this)} tugas selesai", 15f, cTx, true))
        col.addView(bar(wd * 100 / maxOf(1, Prefs.target(this)), cPri), lp(6))
        sec(col, "PENCAPAIAN")
        listOf(Triple("🌱 Langkah Pertama", "Selesaikan 1 tugas", done >= 1), Triple("⭐ Rajin", "Selesaikan 10 tugas", done >= 10),
            Triple("🏅 Konsisten", "Selesaikan 50 tugas", done >= 50), Triple("🏆 Produktif", "Selesaikan 100 tugas", done >= 100),
            Triple("🎯 Target Tercapai", "Capai target mingguan", wd >= Prefs.target(this))).forEach { (n, d, ok) ->
            col.addView(line("$n\n$d", if (ok) "✓" else "🔒"), lp(8))
        }
    }

    // ---------- PENGATURAN ----------
    private fun soundName(s: String?): String = try {
        RingtoneManager.getRingtone(this, if (s.isNullOrBlank()) RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) else Uri.parse(s)).getTitle(this)
    } catch (e: Exception) { "Bawaan" }

    private fun pickSound(cur: String?, cb: (String?) -> Unit) {
        onPicked = { u -> cb(u?.toString()) }
        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        if (!cur.isNullOrBlank()) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(cur))
        startActivityForResult(i, 7)
    }

    private fun settings(col: LinearLayout) {
        head(col, "⚙️ Pengaturan")
        sec(col, "TAMPILAN")
        col.addView(line("Tema", listOf("Ikuti sistem", "Terang", "Gelap")[Prefs.theme(this)]) { Prefs.setTheme(this, (Prefs.theme(this) + 1) % 3); recreate() }, lp(8))
        col.addView(line("Bahasa", "Indonesia"), lp(8))
        sec(col, "ALARM & NOTIFIKASI")
        col.addView(line("Tampil di atas aplikasi lain", if (Settings.canDrawOverlays(this)) "Aktif ✓" else "Aktifkan ›") { openOverlaySettings() }, lp(8))
        col.addView(line("Notifikasi layar penuh", "Buka ›") {
            startActivity(if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))
            else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }, lp(8))
        col.addView(line("Nada alarm", soundName(Prefs.sound(this))) { pickSound(Prefs.sound(this)) { Prefs.setSound(this, it); show() } }, lp(8))
        col.addView(line("Durasi alarm", "${Prefs.duration(this)} menit") { Prefs.setDuration(this, cycle(listOf(1, 2, 5, 10), Prefs.duration(this))); show() }, lp(8))
        col.addView(line("Getar", if (Prefs.vibrate(this)) "Aktif" else "Mati") { Prefs.setVibrate(this, !Prefs.vibrate(this)); show() }, lp(8))
        col.addView(line("Tunda bawaan", "${Prefs.snooze(this)} menit") { Prefs.setSnooze(this, cycle(listOf(5, 10, 15, 30), Prefs.snooze(this))); show() }, lp(8))
        col.addView(line("Tes alarm (10 detik lagi)", "Coba ›") {
            val t = System.currentTimeMillis() + 10_000
            persist(Item(t, "Tes alarm TaskAlarm Pro", desc = "Ini contoh tampilan pengingat", time = t, prio = 2, cat = 1))
            toast("Kunci layar atau buka aplikasi lain, alarm muncul 10 detik lagi")
        }, lp(8))
        sec(col, "TARGET")
        col.addView(line("Target mingguan", "${Prefs.target(this)} tugas") { Prefs.setTarget(this, cycle(listOf(10, 20, 30, 40, 50), Prefs.target(this))); show() }, lp(8))
        sec(col, "DATA")
        col.addView(line("Backup, restore & ekspor", "Buka ›") { sub = "data"; show() }, lp(8))
        col.addView(line("Hapus semua data", "Hapus") {
            AlertDialog.Builder(this).setTitle("Hapus semua data?").setMessage("Semua kegiatan dan riwayat akan dihapus permanen.")
                .setPositiveButton("Hapus") { _, _ -> Store.clearAll(this); Hist.clear(this); show() }.setNegativeButton("Batal", null).show()
        }, lp(8))
        sec(col, "AKUN")
        col.addView(line("Login Google", "Belum tersedia"), lp(8))
        sec(col, "TENTANG")
        col.addView(line("Versi aplikasi", "TaskAlarm Pro 2.0"), lp(8))
        col.addView(line("Kebijakan privasi", "Lihat ›") { info("Kebijakan privasi", "Semua data kegiatan disimpan hanya di perangkat Anda. Aplikasi tidak mengirim data ke server mana pun.") }, lp(8))
        col.addView(line("Bantuan", "Lihat ›") {
            info("Bantuan", "• Ketik di kolom 🤖 di Home, mis. \"rapat besok jam 14:00\", lalu tekan ＋.\n• Tekan 🎤 untuk input suara.\n• Tombol ＋ bulat membuka formulir lengkap.\n• Aktifkan izin \"Tampil di atas aplikasi lain\" agar pengingat muncul di atas aplikasi apa pun dan layar terkunci.\n• Jika alarm tidak berbunyi, matikan penghemat baterai untuk aplikasi ini.")
        }, lp(8))
    }

    // ---------- ALARM ----------
    private fun alarmScreen(col: LinearLayout) {
        head(col, "🔔 Alarm")
        val all = Store.load(this); val now = System.currentTimeMillis()
        sec(col, "ALARM AKTIF")
        val l = all.filter { it.state == 0 && it.time >= now }.sortedBy { it.time }.take(30)
        if (l.isEmpty()) col.addView(tv("Tidak ada alarm mendatang", 14f, cMut))
        l.forEach { m ->
            col.addView(line(m.title + "\n" + fShort.format(Date(m.time)) + " · " + fTime.format(Date(m.time)), if (m.alarm) "🔔 Aktif" else "🔕 Mati") {
                val a = Store.load(this); a.find { it.id == m.id }?.let { it.alarm = !it.alarm }; Store.save(this, a); show()
            }, lp(8))
        }
        sec(col, "SNOOZE")
        col.addView(choiceRow(listOf("5 menit", "10 menit", "15 menit", "30 menit"), listOf(5, 10, 15, 30).indexOf(Prefs.snooze(this)).coerceAtLeast(0)) {
            Prefs.setSnooze(this, listOf(5, 10, 15, 30)[it])
        })
        sec(col, "RIWAYAT ALARM")
        val h = Hist.list(this)
        if (h.isEmpty()) col.addView(tv("Belum ada alarm yang berbunyi", 14f, cMut))
        h.take(30).forEach { (t, w) -> col.addView(line(t, fShort.format(Date(w)) + " " + fTime.format(Date(w))), lp(8)) }
        if (h.isNotEmpty()) col.addView(btn("Bersihkan riwayat alarm", cCard, cRed) { Hist.clear(this); show() }, lp(12))
    }

    // ---------- RIWAYAT ----------
    private fun histScreen(col: LinearLayout) {
        head(col, "📂 Riwayat")
        col.addView(choiceRow(listOf("Selesai", "Dibatalkan", "Arsip"), histTab) { histTab = it; show() }, lp(10))
        val st = listOf(1, 2, 3)[histTab]
        val l = Store.load(this).filter { it.state == st }.sortedByDescending { maxOf(it.doneAt, it.time) }
        if (histTab == 0 && l.isNotEmpty()) col.addView(btn("Arsipkan semua yang selesai", cCard, cTx) {
            val a = Store.load(this); a.filter { it.state == 1 }.forEach { it.state = 3 }; Store.save(this, a); show()
        }, lp(10))
        if (l.isEmpty()) col.addView(tv("Belum ada data.", 14f, cMut).apply { setPadding(0, dp(24), 0, 0); gravity = Gravity.CENTER })
        l.forEach { col.addView(card(it), lp(8)) }
    }

    // ---------- DATA & SINKRONISASI ----------
    private fun dataScreen(col: LinearLayout) {
        head(col, "☁️ Sinkronisasi & Data")
        sec(col, "EKSPOR")
        col.addView(line("Ekspor Excel (CSV)", "›") { exportCsv() }, lp(8))
        col.addView(line("Ekspor PDF", "›") { exportPdf() }, lp(8))
        sec(col, "CADANGAN")
        col.addView(line("Backup ke file (JSON)", "›") { saveFile("taskalarm-backup.json", "application/json", Store.raw(this).toByteArray()) }, lp(8))
        col.addView(line("Restore dari file", "›") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 10)
        }, lp(8))
        col.addView(tv("Tips: saat menyimpan backup, pilih Google Drive sebagai lokasi untuk mencadangkan ke Drive.", 12f, cMut).apply { setPadding(dp(4), dp(8), 0, 0) })
        sec(col, "AKUN GOOGLE")
        col.addView(line("Google Calendar", "Segera hadir"), lp(8))
        col.addView(line("Login Google", "Segera hadir"), lp(8))
    }

    private fun saveFile(name: String, mime: String, bytes: ByteArray) {
        pendingBytes = bytes
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE, name), 9)
    }

    private fun exportCsv() {
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("\uFEFFJudul,Deskripsi,Lokasi,Kategori,Prioritas,Mulai,Selesai,Status,Berulang\n")
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm", loc)
        Store.load(this).sortedBy { it.time }.forEach {
            sb.append(listOf(q(it.title), q(it.desc), q(it.loc), q(CATS[it.cat.coerceIn(0, 9)].substringAfter(' ')), q(PRIO[it.prio.coerceIn(0, 2)].substringAfter(' ')),
                q(f.format(Date(it.time))), q(if (it.end > 0) f.format(Date(it.end)) else ""),
                q(listOf("Aktif", "Selesai", "Dibatalkan", "Arsip")[it.state.coerceIn(0, 3)]), q(REPEATS[it.repeat.coerceIn(0, 3)])).joinToString(",")).append("\n")
        }
        saveFile("taskalarm.csv", "text/csv", sb.toString().toByteArray())
    }

    private fun exportPdf() {
        val doc = PdfDocument(); val p = Paint()
        var n = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create())
        var y = 50f
        p.textSize = 16f; p.isFakeBoldText = true
        page.canvas.drawText("TaskAlarm Pro - Daftar Kegiatan", 40f, y, p)
        y += 30f; p.textSize = 11f; p.isFakeBoldText = false
        for (m in Store.load(this).filter { it.state == 0 }.sortedBy { it.time }) {
            if (y > 800f) { doc.finishPage(page); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create()); y = 50f }
            val l = fDay.format(Date(m.time)) + " " + fTime.format(Date(m.time)) + "  |  " + m.title + "  [" + CATS[m.cat.coerceIn(0, 9)].substringAfter(' ') + "]"
            page.canvas.drawText(l.take(95), 40f, y, p); y += 18f
        }
        doc.finishPage(page)
        val bo = java.io.ByteArrayOutputStream(); doc.writeTo(bo); doc.close()
        saveFile("taskalarm.pdf", "application/pdf", bo.toByteArray())
    }

    // ---------- FORMULIR KEGIATAN ----------
    private fun leadText(n: Int) = when (n) { 0 -> "Tepat waktu"; 60 -> "1 jam sebelumnya"; else -> "$n menit sebelumnya" }

    private fun openEditor(ex: Item?, preTitle: String = "") {
        val st = Calendar.getInstance()
        if (ex != null) st.timeInMillis = ex.time else { st.add(Calendar.HOUR_OF_DAY, 1); st.set(Calendar.MINUTE, 0) }
        st.set(Calendar.SECOND, 0); st.set(Calendar.MILLISECOND, 0)
        var endMin = -1
        if (ex != null && ex.end > 0) { val e = Calendar.getInstance().apply { timeInMillis = ex.end }; endMin = e.get(Calendar.HOUR_OF_DAY) * 60 + e.get(Calendar.MINUTE) }
        var rep = ex?.repeat ?: 0; var lead = ex?.lead ?: 0; var prio = ex?.prio ?: 1
        var cat = ex?.cat ?: Quick.cat(preTitle)
        var alarm = ex?.alarm ?: true; var vib = ex?.vibrate ?: true; var snd = ex?.sound ?: ""
        fun et(h: String, t: String) = EditText(this).apply { hint = h; setText(t); setHintTextColor(cMut); setTextColor(cTx) }
        val titleEt = et("Judul kegiatan", ex?.title ?: preTitle); val descEt = et("Deskripsi", ex?.desc ?: "")
        val locEt = et("📍 Lokasi", ex?.loc ?: ""); val notesEt = et("Catatan", ex?.notes ?: "")
        val dayB = btn("", cBg, cTx) {}; val startB = btn("", cBg, cTx) {}; val endB = btn("", cBg, cTx) {}
        val remB = btn("", cBg, cTx) {}; val repB = btn("", cBg, cTx) {}; val alarmB = btn("", cBg, cTx) {}
        val vibB = btn("", cBg, cTx) {}; val sndB = btn("", cBg, cTx) {}
        fun refresh() {
            dayB.text = "📅 " + fDay.format(st.time); startB.text = "🕒 Mulai " + fTime.format(st.time)
            endB.text = if (endMin >= 0) "🏁 Selesai %02d:%02d".format(endMin / 60, endMin % 60) else "🏁 Selesai —"
            remB.text = "⏰ Pengingat: " + leadText(lead); repB.text = "🔁 " + REPEATS[rep]
            alarmB.text = "🔔 Alarm: " + (if (alarm) "Aktif" else "Mati"); vibB.text = "📳 Getar: " + (if (vib) "Aktif" else "Mati")
            sndB.text = "🎵 " + (if (snd.isBlank()) "Nada bawaan" else soundName(snd))
        }
        dayB.setOnClickListener { DatePickerDialog(this, { _, y, m, d -> st.set(y, m, d); refresh() }, st.get(Calendar.YEAR), st.get(Calendar.MONTH), st.get(Calendar.DAY_OF_MONTH)).show() }
        startB.setOnClickListener { TimePickerDialog(this, { _, h, m -> st.set(Calendar.HOUR_OF_DAY, h); st.set(Calendar.MINUTE, m); refresh() }, st.get(Calendar.HOUR_OF_DAY), st.get(Calendar.MINUTE), true).show() }
        endB.setOnClickListener { TimePickerDialog(this, { _, h, m -> endMin = h * 60 + m; refresh() }, if (endMin >= 0) endMin / 60 else st.get(Calendar.HOUR_OF_DAY) + 1, if (endMin >= 0) endMin % 60 else 0, true).show() }
        endB.setOnLongClickListener { endMin = -1; refresh(); true }
        remB.setOnClickListener {
            pick("Pengingat", listOf("Tepat waktu", "5 menit sebelumnya", "15 menit sebelumnya", "30 menit sebelumnya", "1 jam sebelumnya", "Custom…")) { i ->
                if (i < 5) { lead = listOf(0, 5, 15, 30, 60)[i]; refresh() } else {
                    val inp = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = "menit sebelumnya" }
                    AlertDialog.Builder(this).setTitle("Custom (menit)").setView(inp)
                        .setPositiveButton("OK") { _, _ -> lead = inp.text.toString().toIntOrNull()?.coerceIn(0, 10080) ?: 0; refresh() }
                        .setNegativeButton("Batal", null).show()
                }
            }
        }
        repB.setOnClickListener { rep = (rep + 1) % 4; refresh() }
        alarmB.setOnClickListener { alarm = !alarm; refresh() }
        vibB.setOnClickListener { vib = !vib; refresh() }
        sndB.setOnClickListener { pickSound(if (snd.isBlank()) null else snd) { snd = it ?: ""; refresh() } }
        refresh()

        fun label(t: String) = tv(t, 11f, cMut, true).apply { setPadding(0, dp(14), 0, dp(4)) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(8)); setBackgroundColor(cCard) }
        box.addView(titleEt); box.addView(descEt); box.addView(locEt); box.addView(notesEt)
        box.addView(label("JADWAL")); box.addView(dayB)
        val r2 = LinearLayout(this)
        r2.addView(startB, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) }); r2.addView(endB, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
        box.addView(r2, lp(8))
        box.addView(label("ALARM")); box.addView(alarmB)
        val r3 = LinearLayout(this)
        r3.addView(vibB, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) }); r3.addView(sndB, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
        box.addView(r3, lp(8)); box.addView(repB, lp(8))
        box.addView(label("PENGINGAT")); box.addView(remB)
        box.addView(label("PRIORITAS")); box.addView(choiceRow(PRIO, prio) { prio = it })
        box.addView(label("KATEGORI")); box.addView(choiceRow(CATS, cat) { cat = it })
        val holder = arrayOfNulls<AlertDialog>(1)
        if (ex != null) {
            val r4 = LinearLayout(this)
            r4.addView(btn("Batalkan kegiatan", cBg, cTx) { setState(ex, 2); holder[0]?.dismiss() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
            r4.addView(btn("Hapus", cBg, cRed) { delete(ex); holder[0]?.dismiss() }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
            box.addView(r4, lp(18))
        }
        val dlg = AlertDialog.Builder(this).setTitle(if (ex == null) "Kegiatan baru" else "Ubah kegiatan")
            .setView(ScrollView(this).apply { addView(box) }).setPositiveButton("Simpan", null).setNegativeButton("Batal", null).create()
        holder[0] = dlg; dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val title = titleEt.text.toString().trim()
            if (title.isEmpty()) { toast("Isi judul kegiatan dulu"); return@setOnClickListener }
            val item = ex ?: Item(System.currentTimeMillis(), title, time = 0)
            item.title = title; item.desc = descEt.text.toString().trim(); item.loc = locEt.text.toString().trim(); item.notes = notesEt.text.toString().trim()
            item.time = st.timeInMillis
            item.end = if (endMin >= 0) {
                val e = st.clone() as Calendar; e.set(Calendar.HOUR_OF_DAY, endMin / 60); e.set(Calendar.MINUTE, endMin % 60)
                if (e.timeInMillis <= item.time) e.add(Calendar.DAY_OF_YEAR, 1); e.timeInMillis
            } else 0
            item.repeat = rep; item.lead = lead; item.prio = prio; item.cat = cat; item.alarm = alarm; item.vibrate = vib; item.sound = snd
            if (item.state == 0 && item.time <= System.currentTimeMillis()) {
                if (rep == 0) { toast("Waktu sudah lewat"); return@setOnClickListener }
                item.time = Store.next(item)
            }
            persist(item); dlg.dismiss()
            toast("Tersimpan: " + fShort.format(Date(item.time)) + " " + fTime.format(Date(item.time)))
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (res != RESULT_OK) return
        when (req) {
            7 -> onPicked?.invoke(data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI))
            8 -> data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { quickAdd(it) }
            9 -> {
                val u = data?.data; val b = pendingBytes
                if (u != null && b != null) try { contentResolver.openOutputStream(u)?.use { o -> o.write(b) }; toast("Tersimpan") } catch (e: Exception) { toast("Gagal menyimpan") }
            }
            10 -> {
                val u = data?.data
                if (u != null) try {
                    val t = contentResolver.openInputStream(u)?.bufferedReader()?.use { r -> r.readText() } ?: ""
                    toast("${Store.importJson(this, t)} kegiatan dipulihkan"); show()
                } catch (e: Exception) { toast("File backup tidak valid") }
            }
        }
    }
}

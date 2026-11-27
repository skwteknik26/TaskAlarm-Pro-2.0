package com.example.pengingat

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AlarmActivity : Activity() {
    @Suppress("DEPRECATION")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // Tampil di atas layar kunci dan menyalakan layar
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        )
        val id = intent.getLongExtra("id", 0)
        val d = resources.displayMetrics.density
        val m = Store.load(this).find { it.id == id }
        val loc = Locale("id", "ID")
        fun send(a: String) {
            startService(Intent(this, AlarmService::class.java).setAction(a).putExtra("id", id))
            finish()
        }
        fun txt(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
        fun btn(t: String, bg: String, fg: String, a: String) = txt(t, 18f, true).apply {
            setTextColor(Color.parseColor(fg)); setPadding(0, (16 * d).toInt(), 0, (16 * d).toInt())
            background = GradientDrawable().apply { setColor(Color.parseColor(bg)); cornerRadius = 16 * d }
            setOnClickListener { send(a) }
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding((28 * d).toInt(), (56 * d).toInt(), (28 * d).toInt(), (32 * d).toInt())
        }
        col.addView(TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"; textSize = 60f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        })
        col.addView(txt("🔔 PENGINGAT", 13f, true).apply { alpha = .7f; setPadding(0, (4 * d).toInt(), 0, (24 * d).toInt()) })
        val emoji = m?.let { CATS[it.cat.coerceIn(0, 9)].substringBefore(' ') } ?: "⏰"
        col.addView(txt("$emoji ${intent.getStringExtra("title") ?: m?.title ?: ""}", 30f, true))
        if (m != null) {
            val hm = SimpleDateFormat("HH:mm", loc)
            col.addView(txt(SimpleDateFormat("EEEE, d MMMM yyyy", loc).format(Date(m.time)) + " · " + hm.format(Date(m.time)) +
                (if (m.end > 0) "–" + hm.format(Date(m.end)) else ""), 15f).apply { alpha = .8f; setPadding(0, (12 * d).toInt(), 0, 0) })
            if (m.loc.isNotBlank()) col.addView(txt("📍 ${m.loc}", 16f).apply { setPadding(0, (8 * d).toInt(), 0, 0) })
            if (m.desc.isNotBlank()) col.addView(txt(m.desc, 17f).apply { setPadding(0, (16 * d).toInt(), 0, 0) })
            if (m.notes.isNotBlank()) col.addView(txt("📝 ${m.notes}", 14f).apply { alpha = .8f; setPadding(0, (10 * d).toInt(), 0, 0) })
            col.addView(txt(PRIO[m.prio.coerceIn(0, 2)] + " · " + CATS[m.cat.coerceIn(0, 9)].substringAfter(' '), 13f)
                .apply { alpha = .7f; setPadding(0, (14 * d).toInt(), 0, 0) })
        }
        col.addView(btn("✔ Selesai", "#818CF8", "#0F1220", "STOP"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = (36 * d).toInt() })
        col.addView(btn("💤 Tunda ${Prefs.snooze(this)} menit", "#2A3050", "#FFFFFF", "SNOOZE"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = (14 * d).toInt() })
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#1B1F3A")); isFillViewport = true; addView(col) })
    }

    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); setIntent(i); recreate() }
}

package com.example.pengingat

import java.util.Calendar

// Input cepat berbasis aturan (tanpa internet / tanpa AI online)
object Quick {
    class Parsed(val title: String, val time: Long?)

    fun cat(t: String): Int {
        val s = t.lowercase()
        return when {
            "meeting" in s || "rapat" in s -> 1
            "listrik" in s || "bayar" in s || "tagihan" in s || "cicilan" in s -> 3
            "dokter" in s || "obat" in s || "olahraga" in s || "medical" in s -> 5
            "belanja" in s || "beli" in s -> 8
            "ulang tahun" in s || "acara" in s || "nikah" in s -> 4
            "kuliah" in s || "belajar" in s || "ujian" in s || "kelas" in s -> 6
            "tiket" in s || "liburan" in s || "pesawat" in s || "perjalanan" in s -> 7
            "keluarga" in s || "anak" in s || "ibu" in s || "ayah" in s -> 2
            "laporan" in s || "kerja" in s || "proyek" in s || "klien" in s -> 0
            else -> 9
        }
    }

    fun parse(input: String): Parsed {
        var s = input.trim(); val ic = RegexOption.IGNORE_CASE
        fun clean(): String {
            var r = s.replace(Regex("""\b(pukul|pada)\b""", ic), "")
            r = r.replace(Regex("""^\s*(tolong\s+)?(ingatkan|ingetin)(\s+(saya|aku))?\s*""", ic), "")
            r = r.replace(Regex("""\s+"""), " ").trim()
            return r.replaceFirstChar { it.uppercase() }
        }
        Regex("""(\d+)\s*(menit|mnt|jam)\s*lagi""", ic).find(s)?.let {
            val ms = it.groupValues[1].toLong() * if (it.groupValues[2].lowercase() == "jam") 3_600_000L else 60_000L
            s = s.replace(it.value, ""); return Parsed(clean(), System.currentTimeMillis() + ms)
        }
        var day = -1; var h = -1; var mi = 0; var dom = -1
        Regex("""\btanggal\s*(\d{1,2})\b""", ic).find(s)?.let { dom = it.groupValues[1].toInt(); s = s.replace(it.value, "") }
        Regex("""\b(besok|lusa)\b""", ic).find(s)?.let { day = if (it.value.lowercase() == "besok") 1 else 2; s = s.replace(it.value, "") }
        Regex("""(?:jam\s*)?(\d{1,2})[:.](\d{2})""", ic).find(s)?.let {
            h = it.groupValues[1].toInt(); mi = it.groupValues[2].toInt(); s = s.replace(it.value, "")
        }
        if (h < 0) Regex("""jam\s*(\d{1,2})""", ic).find(s)?.let { h = it.groupValues[1].toInt(); s = s.replace(it.value, "") }
        Regex("""\b(pagi|siang|sore|malam)\b""", ic).find(s)?.let {
            val w = it.value.lowercase()
            if (h < 0) { h = when (w) { "pagi" -> 8; "siang" -> 12; "sore" -> 16; else -> 20 }; mi = 0 }
            else if (w != "pagi" && h in 1..11 && !(w == "siang" && h >= 10)) h += 12
            s = s.replace(it.value, "")
        }
        if (h > 23 || mi > 59 || dom > 31) return Parsed(input.trim(), null)
        if (h < 0 && day < 0 && dom < 0) return Parsed(input.trim(), null)
        if (h < 0) h = 8
        val now = System.currentTimeMillis()
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, mi); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (dom > 0) {
            c.set(Calendar.DAY_OF_MONTH, minOf(dom, c.getActualMaximum(Calendar.DAY_OF_MONTH)))
            if (c.timeInMillis <= now) {
                c.set(Calendar.DAY_OF_MONTH, 1); c.add(Calendar.MONTH, 1)
                c.set(Calendar.DAY_OF_MONTH, minOf(dom, c.getActualMaximum(Calendar.DAY_OF_MONTH)))
            }
        } else if (day > 0) c.add(Calendar.DAY_OF_YEAR, day)
        else if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_YEAR, 1)
        return Parsed(clean(), c.timeInMillis)
    }
}

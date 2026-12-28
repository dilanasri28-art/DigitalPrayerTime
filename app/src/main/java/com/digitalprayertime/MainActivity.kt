package com.digitalprayertime

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private val p by lazy { getSharedPreferences("mihrab", MODE_PRIVATE) }
    private var lat = -5.1477
    private var lon = 119.4327
    private var city = "Makassar"
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var countdown: TextView
    private lateinit var times: TextView
    private lateinit var detail: TextView
    private val tick = object : Runnable {
        override fun run() { updateClock(); h.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lat = p.getString("lat", "-5.1477")!!.toDoubleOrNull() ?: -5.1477
        lon = p.getString("lon", "119.4327")!!.toDoubleOrNull() ?: 119.4327
        city = p.getString("city", "Makassar") ?: "Makassar"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(30, 18, 30, 12); setBackgroundColor(0xFF101820.toInt())
        }
        fun label(size: Float, color: Int) = TextView(this).apply {
            textSize = size; setTextColor(color); gravity = Gravity.CENTER
            setPadding(6, 5, 6, 5)
        }
        root.addView(label(22f, 0xFFD4AF37.toInt()).apply { text = "MIHRAB TV • KONTER DIGITAL" })
        clock = label(58f, -1); root.addView(clock)
        date = label(17f, 0xFFCFD8DC.toInt()); root.addView(date)
        countdown = label(20f, 0xFFD4AF37.toInt()); root.addView(countdown)
        times = label(19f, -1); root.addView(times)
        val nav = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun button(name: String, action: () -> Unit) {
            nav.addView(Button(this).apply {
                text = name; isFocusable = true; setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, 58, 1f))
        }
        button("Beranda") { home() }
        button("Doa") { show("DOA HARIAN", doa) }
        button("Dzikir") { show("DZIKIR PAGI & PETANG", dzikir) }
        button("Hadis") { show("HADIS SAHIH", hadis) }
        button("Lokasi") { locationDialog() }
        root.addView(nav)
        val scroll = ScrollView(this)
        detail = label(19f, 0xFFECEFF1.toInt())
        scroll.addView(detail)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        home(); updateClock(); h.post(tick)
    }

    override fun onDestroy() { h.removeCallbacks(tick); super.onDestroy() }

    private fun home() {
        detail.text = "Gunakan tombol arah dan OK pada remote TV untuk memilih menu.\n\nJadwal dihitung dari koordinat dan tanggal perangkat. Hasil hisab merupakan perkiraan dan perlu dicocokkan dengan jadwal resmi daerah."
    }
    private fun show(title: String, body: String) { detail.text = "$title\n\n$body" }

    private fun locationDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 8, 20, 8) }
        val c = EditText(this).apply { hint = "Nama kota"; setText(city) }
        val a = EditText(this).apply { hint = "Lintang"; setText(lat.toString()); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED }
        val o = EditText(this).apply { hint = "Bujur"; setText(lon.toString()); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED }
        box.addView(c); box.addView(a); box.addView(o)
        AlertDialog.Builder(this).setTitle("Atur lokasi").setView(box)
            .setNegativeButton("Batal", null).setPositiveButton("Simpan") { _, _ ->
                val la = a.text.toString().toDoubleOrNull()
                val lo = o.text.toString().toDoubleOrNull()
                if (la != null && lo != null && la in -90.0..90.0 && lo in -180.0..180.0) {
                    lat = la; lon = lo; city = c.text.toString().ifBlank { "Lokasi pilihan" }
                    p.edit().putString("lat", "$lat").putString("lon", "$lon").putString("city", city).apply()
                    updateClock()
                }
            }.show()
    }

    private fun updateClock() {
        val now = Date()
        clock.text = SimpleDateFormat("HH:mm:ss", Locale("id", "ID")).format(now)
        date.text = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale("id", "ID")).format(now) + " • " + city
        val t = prayerTimes(Calendar.getInstance())
        val names = listOf("Subuh", "Terbit", "Zuhur", "Asar", "Magrib", "Isya")
        times.text = names.zip(t).joinToString("       ") { pair -> pair.first + "\n" + fmt(pair.second) }
        val cal = Calendar.getInstance()
        val n = cal.get(Calendar.HOUR_OF_DAY) * 60.0 + cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60.0
        val ids = listOf(0, 2, 3, 4, 5)
        val prayers = listOf("Subuh", "Zuhur", "Asar", "Magrib", "Isya")
        var ix = ids.indexOfFirst { t[it] > n }
        val remain: Double
        if (ix < 0) { ix = 0; remain = 1440.0 - n + t[0] } else remain = t[ids[ix]] - n
        val seconds = (remain * 60).toInt().coerceAtLeast(0)
        countdown.text = "MENUJU " + prayers[ix].uppercase(Locale("id", "ID")) +
            " • %02d:%02d:%02d".format(seconds / 3600, (seconds / 60) % 60, seconds % 60)
    }

    // Pendekatan astronomis: Subuh -18°, Isya -17.5°, Asar faktor 1.
    private fun prayerTimes(c: Calendar): List<Double> {
        val d = c.get(Calendar.DAY_OF_YEAR)
        val days = if (c.getActualMaximum(Calendar.DAY_OF_YEAR) == 366) 366.0 else 365.0
        val g = 2.0 * PI / days * (d - 1)
        val eq = 229.18 * (0.000075 + 0.001868*cos(g) - 0.032077*sin(g) - 0.014615*cos(2*g) - 0.040849*sin(2*g))
        val dec = 0.006918 - 0.399912*cos(g) + 0.070257*sin(g) - 0.006758*cos(2*g) + 0.000907*sin(2*g) - 0.002697*cos(3*g) + 0.00148*sin(3*g)
        val r = Math.toRadians(lat)
        fun angle(alt: Double): Double {
            val v = (sin(Math.toRadians(alt)) - sin(r)*sin(dec)) / (cos(r)*cos(dec))
            return Math.toDegrees(acos(v.coerceIn(-1.0, 1.0))) * 4.0
        }
        val noon = 720.0 - 4.0*lon - eq + TimeZone.getDefault().rawOffset/60000.0
        val asrAlt = Math.toDegrees(atan(1.0/(1.0 + tan(abs(r-dec)))))
        return listOf(noon-angle(-18.0), noon-angle(-0.833), noon+2.0,
            noon+angle(asrAlt), noon+angle(-0.833), noon+angle(-17.5))
            .map { ((it % 1440.0) + 1440.0) % 1440.0 }
    }
    private fun fmt(v: Double) = "%02d:%02d".format(v.toInt()/60, v.toInt()%60)

    private val doa = """DOA SEBELUM TIDUR
بِاسْمِكَ اللَّهُمَّ أَمُوتُ وَأَحْيَا
Bismika Allahumma amuutu wa ahyaa.
Artinya: Dengan nama-Mu ya Allah, aku mati dan aku hidup. (HR. Bukhari)

DOA BANGUN TIDUR
الْحَمْدُ لِلَّهِ الَّذِي أَحْيَانَا بَعْدَ مَا أَمَاتَنَا وَإِلَيْهِ النُّشُورُ
Alhamdulillaahil-ladzi ahyaanaa ba'da maa amaatanaa wa ilaihin-nusyuur. (HR. Bukhari)"""
    private val dzikir = """DZIKIR PAGI DAN PETANG
• Ayat Kursi (QS. Al-Baqarah: 255)
• Al-Ikhlas, Al-Falaq, dan An-Naas masing-masing 3 kali.
• Sayyidul istighfar.
• Subhanallahi wa bihamdihi 100 kali.
• Bismillaahil-ladzi laa yadhurru ma'asmihi syai'un fil-ardhi wa laa fis-samaa'i wa huwas-samii'ul-'aliim 3 kali.

Catatan: bacaan lengkap beserta teks Arab dan rujukan akan dilengkapi pada tahap berikutnya."""
    private val hadis = """Rasulullah ﷺ bersabda:
“Amalan yang paling dicintai Allah adalah amalan yang kontinu meskipun sedikit.”
(HR. Bukhari no. 6464 dan Muslim no. 783 — sahih)

“Senyummu kepada saudaramu adalah sedekah.”
(HR. Tirmidzi no. 1956 — dinilai sahih oleh Al-Albani)"""
}
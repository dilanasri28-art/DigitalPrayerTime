package com.digitalprayertime

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.*
import android.webkit.WebView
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
    private lateinit var prayerRow: LinearLayout
    private lateinit var detail: TextView
    private lateinit var detailPanel: LinearLayout
    private var floatingMenu: View? = null
    private val hideFloatingMenu = Runnable { floatingMenu?.visibility = View.GONE }
    private val gold = Color.rgb(224, 183, 82)
    private val cream = Color.rgb(245, 242, 226)
    private val muted = Color.rgb(183, 202, 198)
    private val tick = object : Runnable {
        override fun run() { updateClock(); h.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lat = p.getString("lat", "-5.1477")!!.toDoubleOrNull() ?: -5.1477
        lon = p.getString("lon", "119.4327")!!.toDoubleOrNull() ?: 119.4327
        city = p.getString("city", "Makassar") ?: "Makassar"

        val root = FrameLayout(this).apply { keepScreenOn = true; isFocusableInTouchMode = true }
        val dashboard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(34, 18, 34, 16)
            background = null
        }
        fun text(value: String, size: Float, color: Int, bold: Boolean = false, gravityValue: Int = Gravity.CENTER) =
            TextView(this).apply {
                text = value; textSize = size; setTextColor(color); gravity = gravityValue
                if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setPadding(8, 4, 8, 4); setShadowLayer(2f, 1f, 1f, Color.BLACK)
            }
        fun panel(color: Int = Color.rgb(4, 35, 34), stroke: Int = gold): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(color); cornerRadius = 18f; setStroke(2, stroke)
                }
                setPadding(12, 8, 12, 8)
            }

        dashboard.addView(text("☾  MIHRAB TV • KONTER DIGITAL  ☾", 25f, gold, true),
            LinearLayout.LayoutParams(-1, 48))
        dashboard.addView(text("WAKTU ADZAN MENJADI PENGINGAT • SHALAT MENJADI KEUTAMAAN", 12f, muted),
            LinearLayout.LayoutParams(-1, 28))

        val hero = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val location = panel(Color.rgb(7, 30, 40))
        location.addView(text("⌖  LOKASI", 15f, gold, true))
        location.addView(text(city, 17f, cream, true))
        location.addView(text("%.4f° LS  •  %.4f° BT".format(Locale.US, lat, lon), 12f, muted))
        hero.addView(location, LinearLayout.LayoutParams(0, 100, 1.1f))
        val center = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        clock = text("--:--:--",  sixty(), Color.WHITE, true)
        center.addView(clock)
        date = text("", 18f, cream, true)
        center.addView(date)
        center.addView(text("JADWAL SHALAT HARI INI", 13f, gold, true))
        hero.addView(center, LinearLayout.LayoutParams(0, 145, 2.4f))
        val quote = panel(Color.rgb(7, 30, 40))
        quote.addView(text("إِنَّ الصَّلَاةَ كَانَتْ عَلَى الْمُؤْمِنِينَ كِتَابًا مَوْقُوتًا", 16f, cream, true))
        quote.addView(text("Sesungguhnya shalat itu adalah kewajiban yang ditentukan waktunya.", 12f, muted))
        quote.addView(text("(QS. An-Nisa: 103)", 12f, gold, true))
        hero.addView(quote, LinearLayout.LayoutParams(0, 100, 1.1f))
        dashboard.addView(hero, LinearLayout.LayoutParams(-1, 155))

        val schedule = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.rgb(3, 34, 31)); cornerRadius = 22f; setStroke(2, gold)
            }
            setPadding(12, 12, 12, 12)
        }
        prayerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        schedule.addView(prayerRow, LinearLayout.LayoutParams(0, -1, 2.2f))
        val countPanel = panel(Color.rgb(2, 28, 27))
        countPanel.addView(text("MENUJU WAKTU SHALAT", 16f, gold, true))
        countdown = text("", 27f, gold, true)
        countPanel.addView(countdown)
        countPanel.addView(text("Semoga Allah menerima ibadah kita", 12f, muted))
        schedule.addView(countPanel, LinearLayout.LayoutParams(0, -1, 1.0f))
        dashboard.addView(schedule, LinearLayout.LayoutParams(-1, 0, 1.0f).apply {
            setMargins(0, 8, 0, 8)
        })

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(8, 5, 8, 5)
            background = GradientDrawable().apply {
                setColor(Color.argb(232, 5, 18, 20))
                cornerRadius = 22f
                setStroke(2, gold)
            }
            elevation = 16f
        }
        fun navButton(title: String, subtitle: String, action: () -> Unit) {
            val b = Button(this).apply {
                text = "$title\n$subtitle"; textSize = 14f; isAllCaps = false
                setTextColor(cream); background = GradientDrawable().apply {
                    setColor(Color.rgb(5, 42, 40)); cornerRadius = 14f; setStroke(2, gold)
                }
                isFocusable = true; setOnClickListener {
                    h.removeCallbacks(hideFloatingMenu)
                    action()
                    nav.visibility = View.GONE
                }
            }
            nav.addView(b, LinearLayout.LayoutParams(0, 76, 1f).apply { setMargins(5, 2, 5, 2) })
        }
        navButton("☀  DOA", "Doa sehari-hari") { show("DOA HARIAN", doa) }
        navButton("۞  DZIKIR", "Pagi & petang") { show("DZIKIR PAGI & PETANG", dzikir) }
        navButton("📖  AL-QURAN", "Mushaf Madinah") { quranDialog() }
        navButton("▤  HADIS", "Hadis pilihan") { show("HADIS SAHIH", hadis) }
        navButton("⌖  LOKASI", "Atur lokasi") { locationDialog() }
        navButton("⌘  BERANDA", "Kembali") { home() }
        nav.visibility = View.GONE
        floatingMenu = nav
        root.addView(dashboard, FrameLayout.LayoutParams(-1, -1))
        root.addView(nav, FrameLayout.LayoutParams(-1, 84, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            setMargins(24, 0, 24, 18)
        })

        detailPanel = panel(Color.rgb(3, 27, 30))
        detail = text("Jadwal dihitung berdasarkan lokasi perangkat. Cocokkan dengan jadwal resmi daerah.", 13f, muted)
        detailPanel.addView(detail)
        dashboard.addView(detailPanel, LinearLayout.LayoutParams(-1, 58).apply { setMargins(0, 6, 0, 0) })
        setContentView(root)
        root.requestFocus()
        home(); updateClock(); h.post(tick)
    }

    private fun sixty() =  sixtyFloat()
    private fun sixtyFloat() =  sixtyValue()
    private fun sixtyValue() =   sixtyNum()
    private fun sixtyNum() =   sixtyFinal()
    private fun sixtyFinal() =   sixtySize()
    private fun sixtySize() =  56f

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_SETTINGS)) {
            val menu = floatingMenu
            if (menu != null) {
                if (menu.visibility == View.VISIBLE) {
                    h.removeCallbacks(hideFloatingMenu)
                    menu.visibility = View.GONE
                } else {
                    menu.visibility = View.VISIBLE
                    (menu as? LinearLayout)?.getChildAt(0)?.requestFocus()
                    h.removeCallbacks(hideFloatingMenu)
                    h.postDelayed(hideFloatingMenu, 15000)
                }
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        h.removeCallbacks(tick)
        h.removeCallbacks(hideFloatingMenu)
        super.onDestroy()
    }

    private fun quranDialog() {
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            setBackgroundColor(Color.rgb(3, 27, 30))
            loadUrl("https://quran.com")
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 8, 8, 8)
            setBackgroundColor(Color.rgb(3, 27, 30))
        }
        val heading = TextView(this).apply {
            text = "AL-QUR’AN • MUSHAF MADINAH"
            textSize = 18f
            setTextColor(gold)
            gravity = Gravity.CENTER
            setPadding(8, 10, 8, 10)
            setTypeface(null, Typeface.BOLD)
        }
        val note = TextView(this).apply {
            text = "Mode baca dan tampilan mushaf tersedia melalui pembaca Al-Qur’an."
            textSize = 12f
            setTextColor(cream)
            gravity = Gravity.CENTER
            setPadding(8, 4, 8, 8)
        }
        box.addView(heading)
        box.addView(note)
        box.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        val dialog = AlertDialog.Builder(this)
            .setView(box)
            .setNegativeButton("TUTUP", null)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.94).toInt(),
            (resources.displayMetrics.heightPixels * 0.90).toInt())
    }

    private fun home() {
        detail.text = "Jadwal shalat merupakan perkiraan hisab dari koordinat dan tanggal perangkat. Silakan cocokkan dengan jadwal resmi Kementerian Agama setempat."
    }
    private fun show(title: String, body: String) { detail.text = "$title\n$body" }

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
        val names = listOf("SUBUH", "TERBIT", "ZUHUR", "ASAR", "MAGRIB", "ISYA")
        prayerRow.removeAllViews()
        val cal = Calendar.getInstance()
        val n = cal.get(Calendar.HOUR_OF_DAY) * 60.0 + cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60.0
        val ids = listOf(0, 2, 3, 4, 5)
        val prayers = listOf("SUBUH", "ZUHUR", "ASAR", "MAGRIB", "ISYA")
        var ix = ids.indexOfFirst { t[it] > n }
        val remain: Double
        if (ix < 0) { ix = 0; remain = 1440.0 - n + t[0] } else remain = t[ids[ix]] - n
        val seconds = (remain * 60).toInt().coerceAtLeast(0)
        countdown.text = "%s\n%02d:%02d:%02d".format(prayers[ix], seconds / 3600, (seconds / 60) % 60, seconds % 60)
        names.forEachIndexed { index, name ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(if (index == ids[ix]) Color.rgb(9, 77, 48) else Color.rgb(4, 25, 29))
                    cornerRadius = 14f; setStroke(2, if (index == ids[ix]) gold else Color.rgb(87, 112, 103))
                }
                setPadding(4, 12, 4, 12)
            }
            val symbol = listOf("☾", "☀", "◉", "☼", "◒", "☾")[index]
            card.addView(TextView(this).apply { text = symbol; textSize = 27f; gravity = Gravity.CENTER; setTextColor(gold) })
            card.addView(TextView(this).apply { text = name; textSize = 13f; gravity = Gravity.CENTER; setTextColor(cream); setTypeface(null, Typeface.BOLD) })
            card.addView(TextView(this).apply { text = fmt(t[index]); textSize = 21f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD) })
            card.addView(TextView(this).apply {
                text = if (index == 1) "Terbit" else if (index == ids[ix]) "Berikutnya" else " "
                textSize = 10f; gravity = Gravity.CENTER; setTextColor(gold)
            })
            prayerRow.addView(card, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(4, 2, 4, 2) })
        }
    }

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
• Bismillaahil-ladzi laa yadhurru ma'asmihi syai'un fil-ardhi wa laa fis-samaa'i wa huwas-samii'ul-'aliim 3 kali."""
    private val hadis = """Rasulullah ﷺ bersabda:
“Amalan yang paling dicintai Allah adalah amalan yang kontinu meskipun sedikit.”
(HR. Bukhari no. 6464 dan Muslim no. 783 — sahih)

“Senyummu kepada saudaramu adalah sedekah.”
(HR. Tirmidzi no. 1956 — dinilai sahih oleh Al-Albani)"""
}
package com.digitalprayertime

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Build
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.*
import android.webkit.WebView
import fi.iki.elonen.NanoHTTPD
import java.net.NetworkInterface
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

class MainActivity : Activity() {
    private class OutlineTextView(context: android.content.Context) : TextView(context) {
        override fun onDraw(canvas: android.graphics.Canvas) {
            val originalColor = currentTextColor
            val originalStyle = paint.style
            val originalStroke = paint.strokeWidth
            paint.clearShadowLayer()
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.6f
            paint.color = Color.BLACK
            super.onDraw(canvas)
            paint.style = Paint.Style.FILL
            paint.color = originalColor
            super.onDraw(canvas)
            paint.style = originalStyle
            paint.strokeWidth = originalStroke
            paint.clearShadowLayer()
        }
    }
    private val h = Handler(Looper.getMainLooper())
    private val p by lazy { getSharedPreferences("mihrab", MODE_PRIVATE) }
    private var lat = -4.05962
    private var lon = 119.87898
    private var city = "Lajonga"
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var hijriDateText: TextView
    private lateinit var countdownName: TextView
    private lateinit var countdownTime: TextView
    private lateinit var fastingInfo: TextView
    private lateinit var prayerModeOverlay: FrameLayout
    private lateinit var prayerRow: LinearLayout
    private lateinit var detail: TextView
    private lateinit var detailPanel: LinearLayout
    private lateinit var dailyAyatArabicView: TextView
    private lateinit var dailyAyatTranslationView: TextView
    private lateinit var dailyAyatSourceView: TextView
    private lateinit var wallpaper: ImageView
    private lateinit var videoWallpaper: TextureView
    private var wallpaperPlayer: MediaPlayer? = null
    private var adhanPlayer: MediaPlayer? = null
    private var iqomahAudioPlayer: MediaPlayer? = null
    private var iqomahTone: ToneGenerator? = null
    private var reminderSpeech: TextToSpeech? = null
    private var reminderSpeechReady = false
    // SharedPreferences must not be accessed while Activity fields are being initialized.
    private var iqomahEndMillis: Long = 0L
    private var iqomahDurationMinutes: Int = 10
    private var wallpaperSurface: Surface? = null
    private var floatingMenu: View? = null
    private var remoteServer: NanoHTTPD? = null
    private val remotePin by lazy { (100000 + SecureRandom().nextInt(900000)).toString() }
    private val hideFloatingMenu = Runnable { floatingMenu?.visibility = View.GONE }
    private val gold = Color.rgb(180, 215, 238)
    private val cream = Color.rgb(241, 247, 252)
    private val muted = Color.rgb(166, 192, 211)
    private val tick = object : Runnable {
        override fun run() { updateClock(); h.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            // Load persisted values only after the Activity has an attached context.
            iqomahEndMillis = p.getLong("iqomah_end", 0L)
            iqomahDurationMinutes = p.getInt("iqomah_minutes", 10)
            lat = p.getString("lat", "-4.05962")!!.toDoubleOrNull() ?: -4.05962
            lon = p.getString("lon", "119.87898")!!.toDoubleOrNull() ?: 119.87898
            city = p.getString("city", "Lajonga") ?: "Lajonga"
            // Migrate older built-in coordinates to the mapped Lajonga village centre.
            if ((city.equals("Makassar", ignoreCase = true) &&
                    abs(lat - (-5.1477)) < 0.0002 && abs(lon - 119.4327) < 0.0002) ||
                (city.equals("Lajonga", ignoreCase = true) &&
                    abs(lat - (-4.045)) < 0.0002 && abs(lon - 119.884) < 0.0002)) {
                lat = -4.05962
                lon = 119.87898
                city = "Lajonga, Panca Lautang, Sidrap"
                p.edit().putString("lat", "$lat").putString("lon", "$lon")
                    .putString("city", city).apply()
            }
    
            val isPhoneLayout = BuildConfig.DEVICE_LAYOUT == "phone"
            requestedOrientation = if (isPhoneLayout) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            val root = FrameLayout(this).apply { keepScreenOn = true; isFocusableInTouchMode = true }
            wallpaper = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.rgb(3, 27, 30))
                setImageResource(R.drawable.mihrab_wallpaper)
                val saved = p.getString("wallpaper_uri", null)
                visibility = if (p.getString("wallpaper_video_uri", null).isNullOrBlank()) View.VISIBLE else View.GONE
                if (!saved.isNullOrBlank()) { try { setImageURI(Uri.parse(saved)) } catch (_: Exception) { setImageResource(R.drawable.mihrab_wallpaper) } }
            }
            videoWallpaper = TextureView(this).apply {
                visibility = if (p.getString("wallpaper_video_uri", null).isNullOrBlank()) View.GONE else View.VISIBLE
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        p.getString("wallpaper_video_uri", null)?.let { startVideoWallpaper(Uri.parse(it), surface) }
                    }
                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        wallpaperPlayer?.setSurface(null)
                        wallpaperSurface?.release()
                        wallpaperSurface = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                }
            }
            val dashboard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = if (isPhoneLayout) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.CENTER
                setPadding(if (isPhoneLayout) 14 else 34, if (isPhoneLayout) 14 else 18,
                    if (isPhoneLayout) 14 else 34, if (isPhoneLayout) 86 else 16)
                background = null
            }
            fun text(value: String, size: Float, color: Int, bold: Boolean = false, gravityValue: Int = Gravity.CENTER) =
                OutlineTextView(this).apply {
                    text = value; textSize = size; setTextColor(color); gravity = gravityValue
                    if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                    setPadding(6, 2, 6, 2)
                }
            fun panel(color: Int = Color.rgb(4, 35, 34), stroke: Int = gold): LinearLayout =
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(Color.rgb(15, 48, 70), color)).apply {
                        cornerRadius = 18f; setStroke(1, stroke)
                    }
                    elevation = 4f
                    setPadding(12, 8, 12, 8)
                }
    
            val brandMark = ImageView(this).apply {
                setImageResource(R.drawable.mihrab_logo)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = if (isPhoneLayout) "Logo Mihrab HP" else "Logo Mihrab TV"
            }
            if (isPhoneLayout) {
                dashboard.addView(brandMark, LinearLayout.LayoutParams(44, 44))
            }
            val brandTitle = text(
                if (isPhoneLayout) "MIHRAB HP • KONTER DIGITAL" else "MIHRAB TV",
                if (isPhoneLayout) 19f else 25f, Color.WHITE, true
            ).apply {
                setShadowLayer(5f, 0f, 2f, Color.rgb(0, 20, 38))
            }
            dashboard.addView(brandTitle,
                LinearLayout.LayoutParams(-1, if (isPhoneLayout) 34 else 36))
            val brandTagline = text(
                if (isPhoneLayout) "WAKTU ADZAN MENJADI PENGINGAT • SHALAT MENJADI KEUTAMAAN"
                else "KONTER DIGITAL SIDRAP",
                if (isPhoneLayout) 9f else 10f, Color.WHITE, true
            ).apply {
                setShadowLayer(4f, 0f, 2f, Color.rgb(0, 20, 38))
            }
            dashboard.addView(brandTagline,
                LinearLayout.LayoutParams(-1, if (isPhoneLayout) 25 else 20))

            val hero = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            val center = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            clock = text("--:--:--", if (isPhoneLayout) sixty() else 56f, Color.WHITE, true)
            center.addView(clock)
            date = text("", 18f, cream, true)
            center.addView(date)
            hijriDateText = text("", 14f, gold, true)
            center.addView(hijriDateText)
            if (isPhoneLayout) center.addView(text("JADWAL SHALAT HARI INI", 13f, gold, true))
            hero.addView(center, LinearLayout.LayoutParams(-1, -2))
            val location = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 0)
                background = null
            }
            if (!isPhoneLayout) {
                location.addView(text("📍", 11f, Color.rgb(240, 68, 68), true))
                location.addView(text("Lajonga, Panca Lautang", 9f, Color.WHITE, false))
            } else {
                location.addView(text("⌖  $city", 17f, Color.WHITE, true).apply {
                    setShadowLayer(5f, 0f, 2f, Color.BLACK)
                })
                location.addView(text("%.4f° LS  •  %.4f° BT".format(Locale.US, lat, lon), 12f, cream).apply {
                    setShadowLayer(6f, 0f, 2f, Color.BLACK)
                })
            }
            hero.addView(location, LinearLayout.LayoutParams(-1, -2))
            dashboard.addView(hero, if (isPhoneLayout) LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 8, 0, 8)
            } else LinearLayout.LayoutParams(-1, 112))

            val schedule = LinearLayout(this).apply {
                orientation = if (isPhoneLayout) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                // Transparan agar wallpaper tetap terlihat; tanpa bingkai panel.
                background = null
                setPadding(0, 0, 0, 0)
            }
            prayerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            schedule.orientation = LinearLayout.VERTICAL
            schedule.addView(prayerRow, LinearLayout.LayoutParams(-1, if (isPhoneLayout) -2 else 82))

            // Hitung mundur berdiri terpisah dari panel jadwal shalat.
            val countPanel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(12, 8, 12, 8)
            }
            fun infoHeading(symbol: String, label: String): LinearLayout =
                LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    addView(text(symbol, 12f, Color.rgb(242, 201, 76), true))
                    addView(text(label, 9f, Color.WHITE, true))
                }
            fun infoCardBackground(): GradientDrawable =
                GradientDrawable().apply {
                    setColor(Color.argb(166, 12, 35, 27))
                    cornerRadius = 10f
                    setStroke(1, Color.rgb(212, 175, 55))
                }
            if (!isPhoneLayout) {
                countPanel.background = infoCardBackground()
                countPanel.setPadding(4, 4, 4, 4)
            }
            countPanel.addView(if (isPhoneLayout) text("MENUJU WAKTU SHALAT", 16f, Color.WHITE, true)
                else infoHeading("◷", "MENUJU WAKTU SHALAT"))
            countdownName = text("", 14f, muted, true)
            countdownName.setShadowLayer(5f, 0f, 2f, Color.BLACK)
            countPanel.addView(countdownName)
            countdownTime = text("--:--:--", if (isPhoneLayout) 42f else 23f, cream, true)
            countdownTime.setShadowLayer(3f, 0f, 2f, Color.argb(100, 0, 0, 0))
            countPanel.addView(countdownTime)
            // Tiga kolom informasi sejajar: hitung mundur, ayat, lalu hadits.
            val infoColumns = LinearLayout(this).apply {
                orientation = if (isPhoneLayout) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            }
            infoColumns.addView(countPanel, LinearLayout.LayoutParams(
                if (isPhoneLayout) -1 else 0, if (isPhoneLayout) -2 else 100,
                if (isPhoneLayout) 0f else 1f
            ).apply { setMargins(3, 2, 3, 2) })
    
            val nav = FrameLayout(this).apply {
                setBackgroundColor(Color.argb(205, 0, 8, 12))
                isFocusable = true
                isFocusableInTouchMode = true
                elevation = 30f
            }
            val menuPanel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(if (isPhoneLayout) 8 else 18, if (isPhoneLayout) 8 else 18,
                    if (isPhoneLayout) 8 else 18, if (isPhoneLayout) 8 else 18)
                background = GradientDrawable().apply {
                    setColors(intArrayOf(Color.rgb(20, 55, 78), Color.rgb(3, 25, 43)))
                    orientation = GradientDrawable.Orientation.TOP_BOTTOM
                    cornerRadius = 24f
                    setStroke(2, gold)
                }
                elevation = 32f
            }
            fun addMenuRow(vararg buttons: Pair<String, () -> Unit>) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                buttons.forEach { item ->
                    val parts = item.first.split("|", limit = 2)
                    val b = Button(this).apply {
                        text = parts[0] + "\n" + (parts.getOrNull(1) ?: "")
                        textSize = if (isPhoneLayout) 10f else 14f
                        isAllCaps = false
                        gravity = Gravity.CENTER
                        setTextColor(cream)
                        background = GradientDrawable().apply {
                            setColors(intArrayOf(Color.rgb(25, 69, 96), Color.rgb(5, 34, 55)))
                            orientation = GradientDrawable.Orientation.TOP_BOTTOM
                            cornerRadius = 16f
                            setStroke(1, Color.rgb(135, 181, 207))
                        }
                        isFocusable = true
                        isFocusableInTouchMode = true
                        setOnFocusChangeListener { view, focused ->
                            view.background = GradientDrawable().apply {
                                setColors(if (focused) intArrayOf(Color.rgb(47, 91, 121), Color.rgb(9, 43, 68)) else intArrayOf(Color.rgb(25, 69, 96), Color.rgb(5, 34, 55)))
                                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                                cornerRadius = 16f
                                setStroke(if (focused) 2 else 1, if (focused) Color.rgb(220, 239, 252) else Color.rgb(135, 181, 207))
                            }
                            setTextColor(Color.WHITE)
                            if (focused) {
                                view.elevation = 12f
                                view.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                (view as? TextView)?.setShadowLayer(12f, 0f, 0f, gold)
                                h.removeCallbacks(hideFloatingMenu)
                            } else {
                                view.elevation = 2f
                                (view as? TextView)?.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
                            }
                        }
                        setOnClickListener {
                            h.removeCallbacks(hideFloatingMenu)
                            nav.visibility = View.GONE
                            item.second()
                        }
                    }
                    row.addView(b, LinearLayout.LayoutParams(0, if (isPhoneLayout) 72 else 88, 1f).apply {
                        setMargins(if (isPhoneLayout) 3 else 6, 4, if (isPhoneLayout) 3 else 6, 4)
                    })
                }
                menuPanel.addView(row, LinearLayout.LayoutParams(-1, if (isPhoneLayout) 80 else 100))
            }
            addMenuRow("الأدعية|DOA HARIAN" to { show("DOA HARIAN", doa) },
                "الأذكار|DZIKIR" to { show("DZIKIR PAGI & PETANG", dzikir) },
                "القرآن الكريم|AL-QUR’AN" to { quranDialog() })
            addMenuRow("الأحاديث|HADITS" to { show("HADITS SAHIH", hadis) },
                "الموقع|LOKASI" to { locationDialog() },
                "الرئيسية|BERANDA" to { home() })
            addMenuRow("الخلفية|WALLPAPER" to { wallpaperDialog() },
                "تحكم الهاتف|REMOTE HP" to { remoteDialog() },
                "الأذان والإقامة|ADZAN & IQOMAH" to { adhanSettingsDialog() })
            addMenuRow("▶|TES MODE SHALAT" to { startPrayerModeTest() })
            nav.addView(menuPanel, FrameLayout.LayoutParams(
                (resources.displayMetrics.widthPixels * (if (isPhoneLayout) 0.94f else 0.82f)).toInt(), -2, Gravity.CENTER))
            nav.visibility = View.GONE
            floatingMenu = nav
            root.addView(videoWallpaper, FrameLayout.LayoutParams(-1, -1))
            root.addView(wallpaper, FrameLayout.LayoutParams(-1, -1))
            if (isPhoneLayout) {
                val scrollDashboard = ScrollView(this).apply {
                    isFillViewport = true
                    clipToPadding = false
                    addView(dashboard, ViewGroup.LayoutParams(-1, -2))
                }
                root.addView(scrollDashboard, FrameLayout.LayoutParams(-1, -1))
            } else {
                root.addView(dashboard, FrameLayout.LayoutParams(-1, -1))
            }
            root.addView(nav, FrameLayout.LayoutParams(-1, -1))
            val menuToggle = Button(this).apply {
                text = if (isPhoneLayout) "☰  MENU" else "☰"
                textSize = if (isPhoneLayout) 15f else 22f
                isAllCaps = false
                setTextColor(cream)
                background = GradientDrawable().apply {
                    setColor(if (isPhoneLayout) Color.rgb(5, 34, 55) else Color.argb(166, 12, 35, 27))
                    cornerRadius = 12f
                    setStroke(1, if (isPhoneLayout) gold else Color.rgb(212, 175, 55))
                }
                setOnClickListener {
                    nav.visibility = if (nav.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    if (nav.visibility == View.VISIBLE) {
                        h.removeCallbacks(hideFloatingMenu)
                        h.postDelayed(hideFloatingMenu, 30000)
                        firstFocusable(nav)?.requestFocus()
                    }
                }
            }
            root.addView(menuToggle, FrameLayout.LayoutParams(
                if (isPhoneLayout) 124 else 48, if (isPhoneLayout) 48 else 48,
                if (isPhoneLayout) Gravity.BOTTOM or Gravity.END else Gravity.TOP or Gravity.END).apply {
                setMargins(0, if (isPhoneLayout) 0 else 12, if (isPhoneLayout) 12 else 20, 12)
            })
            prayerModeOverlay = FrameLayout(this).apply {
                setBackgroundColor(Color.rgb(1, 3, 3))
                visibility = View.GONE
                isFocusable = true
                isFocusableInTouchMode = true
                val content = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                }
                content.addView(TextView(this@MainActivity).apply {
                    text = SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date())
                    textSize = 48f
                    setTextColor(Color.rgb(65, 78, 70))
                    typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                    gravity = Gravity.CENTER
                })
                content.addView(TextView(this@MainActivity).apply {
                    text = "MODE SHALAT"
                    textSize = 11f
                    letterSpacing = 0.28f
                    setTextColor(Color.rgb(42, 54, 47))
                    gravity = Gravity.CENTER
                })
                addView(content, FrameLayout.LayoutParams(-1, -1))
            }
            root.addView(prayerModeOverlay, FrameLayout.LayoutParams(-1, -1))
    
            // Hadits tanpa bingkai; teks langsung di atas wallpaper dengan bayangan kontras.
            detailPanel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = null
                setPadding(0, 0, 0, 0)
            }
            if (!isPhoneLayout) {
                detailPanel.background = infoCardBackground()
                detailPanel.setPadding(4, 4, 4, 4)
            }
            detailPanel.addView(if (isPhoneLayout) text("HADITS HARIAN", 16f, Color.WHITE, true)
                else infoHeading("▤", "HADITS HARIAN"), LinearLayout.LayoutParams(-1, -2))
            detail = OutlineTextView(this).apply {
                text = styledDailyHadithDisplay()
                textSize = if (isPhoneLayout) 10.5f else 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                // Biarkan algoritma bidi menangani baris Arab dan Indonesia secara terpisah.
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                typeface = Typeface.create("serif", Typeface.NORMAL)
                includeFontPadding = false
                setLineSpacing(0f, 0.94f)
                setPadding(2, 0, 2, 0)
            }
            detailPanel.addView(detail, LinearLayout.LayoutParams(-1, -2))
            val ayatPanel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = null
                setPadding(0, 0, 0, 0)
            }
            if (!isPhoneLayout) {
                ayatPanel.background = infoCardBackground()
                ayatPanel.setPadding(4, 4, 4, 4)
            }
            ayatPanel.addView(if (isPhoneLayout) text("AYAT HARIAN", 16f, Color.WHITE, true)
                else infoHeading("۞", "AYAT HARIAN"), LinearLayout.LayoutParams(-1, -2))
            val initialAyat = dailyAyatForToday()
            dailyAyatArabicView = OutlineTextView(this).apply {
                text = initialAyat.arabic
                textSize = if (isPhoneLayout) 14f else 16f
                setTextColor(Color.WHITE)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                textDirection = View.TEXT_DIRECTION_RTL
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                // Font serif Android memakai fallback Arab Noto Naskh bila tersedia.
                typeface = Typeface.create("serif", Typeface.NORMAL)
                includeFontPadding = false
                setLineSpacing(0f, 0.96f)
                setPadding(2, 0, 2, 0)
            }
            ayatPanel.addView(dailyAyatArabicView, LinearLayout.LayoutParams(-1, -2))
            dailyAyatTranslationView = OutlineTextView(this).apply {
                text = initialAyat.translation
                textSize = if (isPhoneLayout) 11f else 12.5f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                includeFontPadding = false
                setLineSpacing(0f, 0.94f)
                setPadding(2, 0, 2, 0)
            }
            ayatPanel.addView(dailyAyatTranslationView, LinearLayout.LayoutParams(-1, -2))
            dailyAyatSourceView = OutlineTextView(this).apply {
                text = initialAyat.source
                textSize = if (isPhoneLayout) 7.5f else 8.5f
                setTextColor(Color.WHITE)
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(2, 0, 2, 0)
            }
            ayatPanel.addView(dailyAyatSourceView, LinearLayout.LayoutParams(-1, -2))
            infoColumns.addView(ayatPanel, LinearLayout.LayoutParams(
                if (isPhoneLayout) -1 else 0, if (isPhoneLayout) -2 else 100,
                if (isPhoneLayout) 0f else 2f
            ).apply { setMargins(3, 2, 3, 2) })
            // Urutan kolom: hitung mundur, ayat, lalu hadits.
            infoColumns.addView(detailPanel, LinearLayout.LayoutParams(
                if (isPhoneLayout) -1 else 0, if (isPhoneLayout) -2 else 100,
                if (isPhoneLayout) 0f else 3f
            ).apply { setMargins(3, 2, 3, 2) })
            if (!isPhoneLayout) {
                // Ruang berbobot ini sengaja dibiarkan terbuka agar wallpaper
                // menjadi bidang utama di tengah layar.
                dashboard.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))
            }
            dashboard.addView(infoColumns, LinearLayout.LayoutParams(-1, if (isPhoneLayout) -2 else 100).apply {
                setMargins(0, 2, 0, 5)
            })
            // Panel jadwal shalat ditempatkan di bawah tiga kolom informasi.
            dashboard.addView(schedule, if (isPhoneLayout) LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 5, 0, 5)
            } else LinearLayout.LayoutParams(-1, 120).apply {
                setMargins(0, 5, 0, 5)
            })
            setContentView(root)
            reminderSpeech = TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val languageStatus = reminderSpeech?.setLanguage(Locale("id", "ID"))
                    reminderSpeechReady = languageStatus != TextToSpeech.LANG_MISSING_DATA &&
                        languageStatus != TextToSpeech.LANG_NOT_SUPPORTED
                }
            }
            root.requestFocus()
            home(); updateClock(); h.post(tick)
        } catch (error: Throwable) {
            val report = "MIHRAB TV - LAPORAN DIAGNOSTIK\n\n" +
                "Aplikasi gagal memulai. Foto layar ini dan kirimkan kepada pembuat aplikasi.\n\n" +
                "Jenis: ${error.javaClass.name}\n" +
                "Pesan: ${error.message ?: "(tanpa pesan)"}\n\n" +
                error.stackTraceToString().take(6500)
            setContentView(ScrollView(this).apply {
                setBackgroundColor(Color.rgb(12, 20, 24))
                addView(TextView(this@MainActivity).apply {
                    text = report
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    setPadding(24, 24, 24, 24)
                    setTextIsSelectable(true)
                })
            })
        }
    }

    private fun sixty() =  sixtyFloat()
    private fun sixtyFloat() =  sixtyValue()
    private fun sixtyValue() =   sixtyNum()
    private fun sixtyNum() =   sixtyFinal()
    private fun sixtyFinal() =   sixtySize()
    private fun sixtySize() =  56f

    // Cari tombol/menu terdalam lebih dahulu. Jangan memberi fokus ke
    // lapisan overlay (FrameLayout) karena overlay tidak menjalankan fitur.
    private fun firstFocusable(view: View): View? {
        if (view.visibility != View.VISIBLE) return null
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = firstFocusable(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return if (view.isFocusable && view.isEnabled) view else null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Tombol BACK harus dapat menutup MODE SHALAT/layar iqomah.
        // Hapus waktu iqomah tersimpan agar updateClock tidak langsung
        // mengaktifkan MODE SHALAT kembali.
        if (event.action == KeyEvent.ACTION_DOWN &&
            event.keyCode == KeyEvent.KEYCODE_BACK &&
            p.getBoolean("prayer_screen_mode", false)) {
            p.edit().putBoolean("prayer_screen_mode", false)
                .remove("iqomah_end").remove("prayer_mode_end").apply()
            iqomahEndMillis = 0L
            prayerModeOverlay.visibility = View.GONE
            updateClock()
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            val menu = floatingMenu
            val remoteNavigationKey = event.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
                event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ||
                event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                event.keyCode == KeyEvent.KEYCODE_ENTER ||
                event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER

            // On TV, the initial dashboard/root can hold focus and make every
            // on-screen control appear unresponsive. First remote navigation
            // or OK press opens the menu and transfers focus to its first item.
            if (remoteNavigationKey && menu != null && menu.visibility != View.VISIBLE) {
                menu.visibility = View.VISIBLE
                firstFocusable(menu)?.requestFocus()
                h.removeCallbacks(hideFloatingMenu)
                h.postDelayed(hideFloatingMenu, 30000)
                return true
            }

            if (event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_SETTINGS) {
                if (menu != null) {
                    if (menu.visibility == View.VISIBLE) {
                        h.removeCallbacks(hideFloatingMenu)
                        menu.visibility = View.GONE
                    } else {
                        menu.visibility = View.VISIBLE
                        firstFocusable(menu)?.requestFocus()
                        h.removeCallbacks(hideFloatingMenu)
                        h.postDelayed(hideFloatingMenu, 30000)
                    }
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        try { if (wallpaperPlayer?.isPlaying == true) wallpaperPlayer?.pause() } catch (_: Exception) {}
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        try { if (videoWallpaper.isAvailable && wallpaperPlayer != null) wallpaperPlayer?.start() } catch (_: Exception) {}
    }

    override fun onDestroy() {
        h.removeCallbacks(tick)
        h.removeCallbacks(hideFloatingMenu)
        try { adhanPlayer?.release() } catch (_: Exception) {}
        adhanPlayer = null
        try { iqomahAudioPlayer?.release() } catch (_: Exception) {}
        iqomahAudioPlayer = null
        try { iqomahTone?.release() } catch (_: Exception) {}
        iqomahTone = null
        try { reminderSpeech?.stop(); reminderSpeech?.shutdown() } catch (_: Exception) {}
        reminderSpeech = null
        try { remoteServer?.stop() } catch (_: Exception) {}
        try { wallpaperPlayer?.release() } catch (_: Exception) {}
        wallpaperPlayer = null
        try { wallpaperSurface?.release() } catch (_: Exception) {}
        wallpaperSurface = null
        remoteServer = null
        super.onDestroy()
    }


    private fun startRemoteServer() {
        if (remoteServer != null) return
        val server = object : NanoHTTPD(8080) {
            override fun serve(session: IHTTPSession): Response {
                val pin = session.parameters["pin"]?.firstOrNull().orEmpty()
                if (session.uri == "/set" && pin == remotePin) {
                    val newCity = session.parameters["city"]?.firstOrNull()?.take(60)?.trim().orEmpty()
                    val newLat = session.parameters["lat"]?.firstOrNull()?.toDoubleOrNull()
                    val newLon = session.parameters["lon"]?.firstOrNull()?.toDoubleOrNull()
                    if (newLat != null && newLon != null && newLat in -90.0..90.0 && newLon in -180.0..180.0) {
                        runOnUiThread {
                            lat = newLat; lon = newLon
                            city = newCity.ifBlank { "Lokasi pilihan" }
                            p.edit().putString("lat", "$lat").putString("lon", "$lon").putString("city", city).apply()
                            updateClock()
                            detail.text = "Pengaturan lokasi diperbarui dari HP."
                        }
                        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8",
                            "<meta name='viewport' content='width=device-width'><h2>Berhasil tersinkron ke Mihrab TV.</h2>")
                    }
                    return newFixedLengthResponse(Response.Status.BAD_REQUEST, "text/plain", "Koordinat tidak valid.")
                }
                if (session.uri == "/key" && pin == remotePin) {
                    val keyCode = when (session.parameters["key"]?.firstOrNull()) {
                        "up" -> KeyEvent.KEYCODE_DPAD_UP
                        "down" -> KeyEvent.KEYCODE_DPAD_DOWN
                        "left" -> KeyEvent.KEYCODE_DPAD_LEFT
                        "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
                        "ok" -> KeyEvent.KEYCODE_DPAD_CENTER
                        "back" -> KeyEvent.KEYCODE_BACK
                        "menu" -> KeyEvent.KEYCODE_MENU
                        else -> -1
                    }
                    if (keyCode < 0) {
                        return newFixedLengthResponse(Response.Status.BAD_REQUEST, "text/plain", "Perintah tombol tidak dikenal.")
                    }
                    runOnUiThread {
                        val now = android.os.SystemClock.uptimeMillis()
                        dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                        dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
                    }
                    return newFixedLengthResponse(Response.Status.OK, "text/plain", "OK")
                }
                val html = """
                    <!doctype html><html lang="id"><meta name="viewport" content="width=device-width,initial-scale=1">
                    <meta charset="utf-8"><title>Mihrab TV Remote</title>
                    <body style="font:16px Arial;background:#061d20;color:#f5f2e2;padding:22px">
                    <h2 style="color:#b4d7ee">MIHRAB TV • REMOTE</h2>
                    <p>Masukkan PIN yang tampil di televisi. HP dan TV harus memakai Wi-Fi yang sama.</p>
                    <form action="/set" method="get">
                    <label>PIN pasangan</label><input id="pin" name="pin" inputmode="numeric" required maxlength="6" style="display:block;padding:12px;margin:8px 0;width:90%">
                    <label>Nama lokasi</label><input name="city" value="Lajonga" required style="display:block;padding:12px;margin:8px 0;width:90%">
                    <label>Lintang</label><input name="lat" value="-4.045" required style="display:block;padding:12px;margin:8px 0;width:90%">
                    <label>Bujur</label><input name="lon" value="119.884" required style="display:block;padding:12px;margin:8px 0;width:90%">
                    <button style="padding:14px 22px;background:#b4d7ee;border:0;border-radius:8px;font-weight:bold">SIMPAN LOKASI</button></form>
                    <h3 style="color:#b4d7ee">KONTROL TV</h3>
                    <div style="display:grid;grid-template-columns:repeat(3,1fr);gap:10px;max-width:330px">
                    <span></span><button onclick="send('up')">▲</button><span></span>
                    <button onclick="send('left')">◀</button><button onclick="send('ok')">OK</button><button onclick="send('right')">▶</button>
                    <span></span><button onclick="send('down')">▼</button><span></span>
                    <button onclick="send('back')">KEMBALI</button><button onclick="send('menu')">MENU</button>
                    </div><p id="status">Siap mengontrol TV.</p>
                    <script>
                    async function send(key){
                      const pin=document.getElementById('pin').value.trim();
                      if(!pin){document.getElementById('status').textContent='Masukkan PIN pasangan dahulu.';return;}
                      try{
                        const r=await fetch('/key?pin='+encodeURIComponent(pin)+'&key='+key);
                        document.getElementById('status').textContent=r.ok?'Perintah '+key+' dikirim.':'Gagal: PIN atau perintah tidak valid.';
                      }catch(e){document.getElementById('status').textContent='Tidak tersambung ke TV.';}
                    }
                    </script>
                    </body></html>
                """.trimIndent()
                return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
            }
        }
        try { server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false); remoteServer = server }
        catch (_: Exception) { remoteServer = null }
    }

    private fun remoteDialog() {
        startRemoteServer()
        val ip = try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            var found: String? = null
            while (interfaces.hasMoreElements() && found == null) {
                val addresses = interfaces.nextElement().inetAddresses
                while (addresses.hasMoreElements() && found == null) {
                    val address = addresses.nextElement()
                    if (!address.isLoopbackAddress && address.hostAddress?.contains(':') == false) found = address.hostAddress
                }
            }
            found
        } catch (_: Exception) { null }
        val message = if (ip == null) {
            "TV belum terhubung ke jaringan Wi-Fi. Sambungkan TV ke Wi-Fi, lalu buka menu ini lagi."
        } else {
            "1. Sambungkan HP dan TV ke Wi-Fi yang sama.\n\n2. Buka browser HP dan ketik:\nhttp://$ip:8080\n\n3. Masukkan PIN pasangan:\n$remotePin\n\nRemote lokal ini mengirim pengaturan lokasi. Kendali melalui internet belum aktif."
        }
        AlertDialog.Builder(this).setTitle("KENDALI DARI HP").setMessage(message)
            .setPositiveButton("TUTUP", null).show()
    }

    private fun wallpaperDialog() {
        AlertDialog.Builder(this).setTitle("WALLPAPER MIHRAB TV")
            .setItems(arrayOf("PILIH FOTO", "PILIH VIDEO", "HAPUS WALLPAPER")) { _, which ->
                when (which) {
                    0 -> pickWallpaper("image/*", 7101)
                    1 -> pickWallpaper("video/*", 7102)
                    2 -> {
                        p.edit().remove("wallpaper_uri").remove("wallpaper_video_uri").apply()
                        wallpaper.setImageResource(R.drawable.mihrab_wallpaper)
                        wallpaper.setBackgroundColor(Color.rgb(3, 27, 30))
                        wallpaper.visibility = View.VISIBLE
                        videoWallpaper.visibility = View.GONE
                        try { wallpaperPlayer?.release() } catch (_: Exception) {}
                        wallpaperPlayer = null
                    }
                }
            }.setNegativeButton("TUTUP", null).show()
    }

    private fun pickIqomahAudio() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(pick, 7206)
    }

    private fun pickAdhan(prayerIndex: Int) {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(pick, 7201 + prayerIndex)
    }

    private fun pickWallpaper(type: String, requestCode: Int) {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            this.type = type
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(pick, requestCode)
    }

    private fun startVideoWallpaper(uri: Uri, texture: SurfaceTexture) {
        try {
            wallpaperPlayer?.release()
            wallpaperSurface?.release()
            val surface = Surface(texture)
            val player = MediaPlayer()
            player.setDataSource(this, uri)
            player.setSurface(surface)
            player.isLooping = true
            player.setVolume(0f, 0f)
            player.setOnPreparedListener { it.start() }
            player.setOnErrorListener { _, _, _ ->
                runOnUiThread { Toast.makeText(this, "Video tidak dapat diputar. Coba format MP4.", Toast.LENGTH_LONG).show() }
                true
            }
            wallpaperSurface = surface
            wallpaperPlayer = player
            player.prepareAsync()
        } catch (_: Exception) {
            Toast.makeText(this, "Video tidak dapat dibuka. Pilih video MP4 lain.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Use document picker result to persist the selected media URI")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (requestCode == 7206) {
                p.edit().putString("iqomah_audio_uri", uri.toString())
                    .putString("iqomah_audio_mode", "recording").apply()
                Toast.makeText(this, "Rekaman iqomah berhasil dipilih", Toast.LENGTH_LONG).show()
                adhanSettingsDialog()
                return
            }
            if (requestCode in 7201..7205) {
                val prayerIndex = requestCode - 7201
                p.edit().putString("adhan_uri_$prayerIndex", uri.toString()).apply()
                val prayerName = listOf("Subuh", "Zuhur", "Ashar", "Maghrib", "Isya")[prayerIndex]
                Toast.makeText(this, "Audio $prayerName berhasil dipilih", Toast.LENGTH_LONG).show()
                adhanSettingsDialog()
                return
            }
            if (requestCode != 7101 && requestCode != 7102) return
            if (requestCode == 7101) {
                p.edit().putString("wallpaper_uri", uri.toString()).remove("wallpaper_video_uri").apply()
                try { wallpaperPlayer?.release() } catch (_: Exception) {}
                wallpaperPlayer = null
                wallpaper.visibility = View.VISIBLE
                videoWallpaper.visibility = View.GONE
                wallpaper.setImageURI(uri)
            } else {
                p.edit().putString("wallpaper_video_uri", uri.toString()).remove("wallpaper_uri").apply()
                wallpaper.setImageDrawable(null)
                wallpaper.visibility = View.GONE
                videoWallpaper.visibility = View.VISIBLE
                if (videoWallpaper.isAvailable) startVideoWallpaper(uri, videoWallpaper.surfaceTexture!!)
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Media tidak dapat dibuka. Pilih file lain.", Toast.LENGTH_LONG).show()
        }
    }

    private fun quranDialog() {
        val noteStatus = TextView(this).apply {
            text = "Memuat Al-Qur’an… TV harus tersambung ke internet."
            textSize = 13f
            setTextColor(cream)
            gravity = Gravity.CENTER
            setPadding(8, 4, 8, 8)
        }
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            setBackgroundColor(Color.rgb(3, 27, 30))
            webViewClient = object : android.webkit.WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    noteStatus.text = "Memuat Al-Qur’an… TV harus tersambung ke internet."
                }
                override fun onPageFinished(view: WebView, url: String) {
                    noteStatus.text = "Gunakan tombol arah remote untuk memilih surah dan ayat."
                }
                override fun onReceivedError(view: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                    if (request.isForMainFrame) {
                        noteStatus.text = "Al-Qur’an online tidak dapat dimuat. Periksa Wi-Fi/internet TV, lalu tutup dan buka kembali."
                    }
                }
            }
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
        box.addView(heading)
        box.addView(noteStatus)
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
    private fun show(title: String, body: String) {
        val content = TextView(this).apply {
            text = body
            textSize = 19f
            setTextColor(cream)
            setPadding(28, 22, 28, 22)
            setLineSpacing(8f, 1.12f)
            gravity = Gravity.START
            isFocusable = true
            isFocusableInTouchMode = true
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isFocusable = true
            isFocusableInTouchMode = true
            addView(content, ViewGroup.LayoutParams(-1, -2))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton("TUTUP", null)
            .create()
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.78f).toInt(),
            (resources.displayMetrics.heightPixels * 0.78f).toInt()
        )
        scroll.requestFocus()
    }

    private fun locationDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 8, 20, 8) }
        val c = EditText(this).apply { hint = "Nama lokasi"; setText(city) }
        val a = EditText(this).apply { hint = "Lintang"; setText(lat.toString()); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED }
        val o = EditText(this).apply { hint = "Bujur"; setText(lon.toString()); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED }
        box.addView(Button(this).apply {
            text = "GUNAKAN DESA LAJONGA • SIDRAP"
            isAllCaps = false
            setOnClickListener {
                c.setText("Lajonga, Panca Lautang, Sidrap")
                a.setText("-4.05962")
                o.setText("119.87898")
            }
        })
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
        val fridayLabel = if (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY) " • الجُمُعَة (Jumu’ah)" else ""
        date.text = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale("id", "ID")).format(now) + fridayLabel + " • " + city
        hijriDateText.text = hijriDate(now)
        val calNow = Calendar.getInstance()
        val t = prayerTimes(calNow)
        val imsakOffset = p.getInt("imsak_offset_minutes", 10).coerceIn(1, 30)
        val sahurNotice = p.getInt("sahur_notice_minutes", 30).coerceIn(5, 120)
        val imsakMinute = ((t[0].toInt() - imsakOffset) % 1440 + 1440) % 1440
        val sahurMinute = ((imsakMinute - sahurNotice) % 1440 + 1440) % 1440
        // Waktu sahur dan imsak ditampilkan sebagai dua kolom tambahan pada jadwal.
        val nightLength = (t[0] - t[4] + 1440.0) % 1440.0
        val qiyamMinute = (t[4] + kotlin.math.ceil(nightLength * 2.0 / 3.0)) % 1440.0
        val names = listOf("SUBUH", "SYURUQ", "ZUHUR", "ASAR", "MAGHRIB", "ISYA")
        prayerRow.removeAllViews()
        val cal = Calendar.getInstance()
        val n = cal.get(Calendar.HOUR_OF_DAY) * 60.0 + cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60.0
        val ids = listOf(0, 2, 3, 4, 5)
        val prayers = listOf("SHUBUH", "ZHUHUR", "ASHAR", "MAGHRIB", "ISYA")
        val nowMinute = calNow.get(Calendar.HOUR_OF_DAY) * 60 + calNow.get(Calendar.MINUTE)
        val dateKey = SimpleDateFormat("yyyyMMdd", Locale.US).format(calNow.time)
        if (p.getBoolean("sahur_imsak_enabled", true)) {
            val sahurKey = "sahur_notice_played_$dateKey"
            val imsakKey = "imsak_notice_played_$dateKey"
            if (nowMinute == sahurMinute && !p.getBoolean(sahurKey, false)) {
                p.edit().putBoolean(sahurKey, true).apply()
                speakPrayerReminder("Perhatian. Waktu sahur akan segera berakhir. Dalam $sahurNotice menit lagi menuju imsak.")
            }
            if (nowMinute == imsakMinute && !p.getBoolean(imsakKey, false)) {
                p.edit().putBoolean(imsakKey, true).apply()
                speakPrayerReminder("Waktu imsak telah tiba. Silakan menghentikan makan dan minum.")
            }
        }
        detail.text = styledDailyHadithDisplay()
        val ayatToday = dailyAyatForToday()
        dailyAyatArabicView.text = ayatToday.arabic
        dailyAyatTranslationView.text = ayatToday.translation
        dailyAyatSourceView.text = ayatToday.source
        val preAdhanMinutes = p.getInt("pre_adhan_minutes", 0)
        if (preAdhanMinutes > 0) {
            ids.forEach { timeIndex ->
                val reminderMinute = ((t[timeIndex].toInt() - preAdhanMinutes) % 1440 + 1440) % 1440
                val reminderKey = "pre_adhan_played_${dateKey}_$timeIndex"
                if (nowMinute == reminderMinute && !p.getBoolean(reminderKey, false)) {
                    p.edit().putBoolean(reminderKey, true).apply()
                    playPreAdhanTone()
                }
            }
        }
        ids.forEachIndexed { prayerIndex, timeIndex ->
            val key = "adhan_played_${dateKey}_$timeIndex"
            if (nowMinute == t[timeIndex].toInt() && !p.getBoolean(key, false)) {
                p.edit().putBoolean(key, true).apply()
                p.edit().putBoolean("prayer_screen_mode", false).remove("iqomah_end").remove("prayer_mode_end").apply()
                iqomahEndMillis = 0L
                playAdhan(prayerIndex) { beginIqomahCountdown(prayerIndex) }
            }
        }
        var ix = ids.indexOfFirst { t[it] > n }
        val remain: Double
        if (ix < 0) { ix = 0; remain = 1440.0 - n + t[0] } else remain = t[ids[ix]] - n
        val seconds = (remain * 60).toInt().coerceAtLeast(0)
        val nowMillis = System.currentTimeMillis()
        val remainingIqomah = iqomahEndMillis - nowMillis
        if (remainingIqomah > 0L) {
            val sec = (remainingIqomah / 1000L).toInt()
            countdownName.text = "MENUJU IQOMAH"
            countdownTime.text = "%02d:%02d".format(sec / 60, sec % 60)
        } else if (iqomahEndMillis > 0L) {
            val modeAlreadyActive = p.getBoolean("prayer_screen_mode", false)
            val modeEnd = p.getLong("prayer_mode_end", 0L)
            p.edit().putBoolean("prayer_screen_mode", true)
                .putLong("prayer_mode_end", if (modeAlreadyActive && modeEnd > 0L) modeEnd else nowMillis + 15 * 60_000L)
                .apply()
            val playedEnd = p.getLong("iqomah_audio_played_end", 0L)
            if (playedEnd != iqomahEndMillis) {
                p.edit().putLong("iqomah_audio_played_end", iqomahEndMillis).apply()
                playIqomahAudio()
            }
            countdownName.text = "WAKTUNYA"
            countdownTime.text = "IQOMAH"
        } else {
            countdownName.text = prayers[ix].uppercase(Locale("id", "ID"))
            countdownTime.text = "%02d:%02d:%02d".format(seconds / 3600, (seconds / 60) % 60, seconds % 60)
        }
        var prayerMode = p.getBoolean("prayer_screen_mode", false)
        if (prayerMode) {
            var modeEnd = p.getLong("prayer_mode_end", 0L)
            // Migrasi mode lama yang belum memiliki waktu akhir: beri batas 15 menit.
            if (modeEnd <= 0L) {
                modeEnd = nowMillis + 15 * 60_000L
                p.edit().putLong("prayer_mode_end", modeEnd).apply()
            }
            if (nowMillis >= modeEnd) {
                p.edit().putBoolean("prayer_screen_mode", false)
                    .remove("prayer_mode_end").remove("iqomah_end").apply()
                iqomahEndMillis = 0L
                prayerMode = false
            }
        }
        prayerModeOverlay.visibility = if (prayerMode) View.VISIBLE else View.GONE
        if (prayerMode) {
            (prayerModeOverlay.getChildAt(0) as? LinearLayout)?.let { content ->
                (content.getChildAt(1) as? TextView)?.text = SimpleDateFormat("HH:mm", Locale("id", "ID")).format(now)
            }
            floatingMenu?.visibility = View.GONE
        }
        val phoneLayout = BuildConfig.DEVICE_LAYOUT == "phone"
        prayerRow.removeAllViews()
        prayerRow.orientation = if (phoneLayout) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        var phonePrayerLine: LinearLayout? = null
        names.forEachIndexed { index, name ->
            if (phoneLayout && index % 3 == 0) {
                phonePrayerLine = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                prayerRow.addView(phonePrayerLine, LinearLayout.LayoutParams(-1, 82))
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColors(if (index == ids[ix]) intArrayOf(Color.rgb(34, 83, 116), Color.rgb(8, 39, 64)) else intArrayOf(Color.rgb(13, 37, 53), Color.rgb(4, 22, 35)))
                    orientation = GradientDrawable.Orientation.TOP_BOTTOM
                    cornerRadius = 14f; setStroke(1, if (index == ids[ix]) gold else Color.rgb(75, 111, 137))
                }
                setPadding(2, 5, 2, 5)
            }
            val symbol = listOf("☾", "☀", "◉", "☼", "◒", "☾")[index]
            card.addView(TextView(this).apply { text = symbol; textSize = 17f; gravity = Gravity.CENTER; setTextColor(gold) })
            val arabicPrayer = listOf("الفَجْر", "الشُّرُوق", "الظُّهْر", "العَصْر", "المَغْرِب", "العِشَاء")[index]
            card.addView(TextView(this).apply {
                text = arabicPrayer; textSize = 12f; gravity = Gravity.CENTER
                setTextColor(gold); setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            })
            card.addView(TextView(this).apply {
                text = name; textSize = 9f; gravity = Gravity.CENTER
                setTextColor(cream); setTypeface(null, Typeface.BOLD)
            })
            card.addView(TextView(this).apply { text = fmt(t[index]); textSize = 15f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD) })
            card.addView(TextView(this).apply {
                text = if (index == 1) "Terbit" else if (index == ids[ix]) "Berikutnya" else " "
                textSize = 8f; gravity = Gravity.CENTER; setTextColor(gold)
            })
            val targetRow = if (phoneLayout) phonePrayerLine else prayerRow
            targetRow?.addView(card, LinearLayout.LayoutParams(0, -1, 1f).apply {
                setMargins(if (phoneLayout) 2 else 4, 2, if (phoneLayout) 2 else 4, 2)
            })
        }
        fun fastingCard(icon: String, label: String, time: Int): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColors(intArrayOf(Color.rgb(15, 48, 70), Color.rgb(4, 22, 35)))
                    orientation = GradientDrawable.Orientation.TOP_BOTTOM
                    cornerRadius = 14f
                    setStroke(1, Color.rgb(75, 111, 137))
                }
                elevation = 3f
                setPadding(2, 5, 2, 5)
                addView(TextView(this@MainActivity).apply {
                    text = icon
                    textSize = if (phoneLayout) 17f else 19f
                    gravity = Gravity.CENTER
                    setTextColor(gold)
                    setShadowLayer(5f, 0f, 1f, Color.BLACK)
                })
                addView(TextView(this@MainActivity).apply {
                    text = label
                    textSize = if (phoneLayout) 9f else 10f
                    gravity = Gravity.CENTER
                    setTextColor(cream)
                    setTypeface(null, Typeface.BOLD)
                    setShadowLayer(5f, 0f, 1f, Color.BLACK)
                })
                addView(TextView(this@MainActivity).apply {
                    text = fmt(time.toDouble())
                    textSize = if (phoneLayout) 13f else 15f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    setTypeface(null, Typeface.BOLD)
                    setShadowLayer(5f, 0f, 1f, Color.BLACK)
                })
            }
        }
        val qiyamCard = fastingCard("🕌", "QIYAM", qiyamMinute.toInt())
        val sahurCard = fastingCard("🍽️", "SAHUR", sahurMinute)
        if (phoneLayout) {
            val fastingLine = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            fastingLine.addView(qiyamCard, LinearLayout.LayoutParams(0, 72, 1f))
            fastingLine.addView(sahurCard, LinearLayout.LayoutParams(0, 72, 1f))
            prayerRow.addView(fastingLine, 0, LinearLayout.LayoutParams(-1, 72))
        } else {
            prayerRow.addView(qiyamCard, 0, LinearLayout.LayoutParams(0, -1, 1f))
            prayerRow.addView(sahurCard, 1, LinearLayout.LayoutParams(0, -1, 1f))
        }
    }


    private fun playAdhan(prayerIndex: Int? = null, onFinished: (() -> Unit)? = null) {
        try {
            adhanPlayer?.release()
            val player = MediaPlayer()
            adhanPlayer = player
            val customUri = prayerIndex?.let { p.getString("adhan_uri_$it", null) }
            if (!customUri.isNullOrBlank()) player.setDataSource(this, Uri.parse(customUri))
            else player.setDataSource("https://upload.wikimedia.org/wikipedia/commons/b/b0/Beautiful_adhan.ogg")
            player.setOnPreparedListener { it.setVolume(p.getFloat("adhan_volume", 0.85f), p.getFloat("adhan_volume", 0.85f)); it.start() }
            player.setOnCompletionListener { it.release(); if (adhanPlayer === it) adhanPlayer = null; onFinished?.invoke() }
            player.setOnErrorListener { mp, _, _ -> mp.release(); if (adhanPlayer === mp) adhanPlayer = null; onFinished?.invoke(); true }
            player.prepareAsync()
        } catch (_: Exception) {
            try { adhanPlayer?.release() } catch (_: Exception) {}
            adhanPlayer = null
            onFinished?.invoke()
        }
    }

    private fun speakPrayerReminder(message: String) {
        if (reminderSpeechReady) {
            val params = android.os.Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, p.getFloat("reminder_volume", 0.9f))
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            }
            reminderSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, params, "mihrab_reminder")
        } else {
            try {
                val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 90)
                tone.startTone(ToneGenerator.TONE_PROP_ACK, 1800)
                h.postDelayed({ try { tone.release() } catch (_: Exception) {} }, 2000L)
            } catch (_: Exception) {}
        }
    }

    private fun playPreAdhanTone(preview: Boolean = false) {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 85)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, if (preview) 1200 else 2200)
            h.postDelayed({ try { tone.release() } catch (_: Exception) {} },
                if (preview) 1400L else 2400L)
        } catch (_: Exception) {
            if (preview) Toast.makeText(this, "Bunyi pengingat tidak dapat diputar", Toast.LENGTH_SHORT).show()
        }
    }

    private fun playIqomahAudio(modeOverride: String? = null, preview: Boolean = false) {
        val mode = modeOverride ?: p.getString("iqomah_audio_mode", "off") ?: "off"
        when (mode) {
            "tone" -> {
                try {
                    iqomahTone?.release()
                    val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 85)
                    iqomahTone = tone
                    tone.startTone(ToneGenerator.TONE_PROP_BEEP, if (preview) 1000 else 1800)
                    h.postDelayed({
                        try { tone.release() } catch (_: Exception) {}
                        if (iqomahTone === tone) iqomahTone = null
                    }, if (preview) 1200L else 2000L)
                } catch (_: Exception) {
                    Toast.makeText(this, "Nada iqomah tidak dapat diputar", Toast.LENGTH_SHORT).show()
                }
            }
            "recording" -> {
                val uri = p.getString("iqomah_audio_uri", null)
                if (uri.isNullOrBlank()) {
                    if (preview) Toast.makeText(this, "Pilih rekaman iqomah terlebih dahulu", Toast.LENGTH_LONG).show()
                    return
                }
                try {
                    iqomahAudioPlayer?.release()
                    val player = MediaPlayer()
                    iqomahAudioPlayer = player
                    player.setAudioStreamType(AudioManager.STREAM_MUSIC)
                    player.setDataSource(this, Uri.parse(uri))
                    player.setOnPreparedListener { it.start() }
                    player.setOnCompletionListener {
                        it.release()
                        if (iqomahAudioPlayer === it) iqomahAudioPlayer = null
                    }
                    player.setOnErrorListener { mp, _, _ ->
                        mp.release()
                        if (iqomahAudioPlayer === mp) iqomahAudioPlayer = null
                        if (preview) Toast.makeText(this, "Rekaman tidak dapat diputar", Toast.LENGTH_LONG).show()
                        true
                    }
                    player.prepareAsync()
                } catch (_: Exception) {
                    try { iqomahAudioPlayer?.release() } catch (_: Exception) {}
                    iqomahAudioPlayer = null
                    if (preview) Toast.makeText(this, "Rekaman tidak dapat dibuka", Toast.LENGTH_LONG).show()
                }
            }
            else -> if (preview) Toast.makeText(this, "Audio iqomah sedang nonaktif", Toast.LENGTH_SHORT).show()
        }
    }

    private fun iqomahMinutes(prayerIndex: Int): Int =
        p.getInt("iqomah_minutes_$prayerIndex", p.getInt("iqomah_minutes", 10)).coerceIn(1, 60)

    private fun beginIqomahCountdown(prayerIndex: Int) {
        val duration = iqomahMinutes(prayerIndex)
        iqomahEndMillis = System.currentTimeMillis() + duration * 60_000L
        p.edit().putLong("iqomah_end", iqomahEndMillis).putInt("iqomah_prayer_index", prayerIndex).apply()
        updateClock()
    }

    // Simulasi hanya mengaktifkan tampilan Mode Shalat; tidak mengubah jadwal,
    // tidak memutar adzan/iqomah, dan tetap memakai batas keluar otomatis 15 menit.
    private fun startPrayerModeTest() {
        iqomahEndMillis = 0L
        val endAt = System.currentTimeMillis() + 15 * 60_000L
        p.edit()
            .putBoolean("prayer_screen_mode", true)
            .putLong("prayer_mode_end", endAt)
            .remove("iqomah_end")
            .apply()
        floatingMenu?.visibility = View.GONE
        prayerModeOverlay.visibility = View.VISIBLE
        updateClock()
        Toast.makeText(this, "Tes Mode Shalat aktif • otomatis selesai 15 menit", Toast.LENGTH_LONG).show()
    }

    private fun adhanSettingsDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 8)
        }
        box.addView(TextView(this).apply {
            text = "Atur jeda iqomah masing-masing waktu shalat (1–60 menit)"
            textSize = 16f
            setTextColor(gold)
        })
        val prayerNamesForIqomah = listOf("Subuh", "Zuhur", "Asar", "Maghrib", "Isya")
        val iqomahInputs = prayerNamesForIqomah.mapIndexed { index, prayerName ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 5, 0, 5)
            }
            row.addView(TextView(this).apply {
                text = prayerName
                textSize = 16f
                setTextColor(cream)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val field = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(iqomahMinutes(index).toString())
                textSize = 18f
                setTextColor(Color.WHITE)
                setSelectAllOnFocus(true)
                isFocusable = true
                isFocusableInTouchMode = true
            }
            row.addView(field, LinearLayout.LayoutParams(88, -2))
            box.addView(row)
            field
        }
        box.addView(TextView(this).apply {
            text = "PENGINGAT SAHUR & IMSAK"
            textSize = 16f
            setTextColor(gold)
            setPadding(0, 14, 0, 5)
        })
        val fastingEnabled = CheckBox(this).apply {
            text = "Aktifkan pengingat suara Sahur dan Imsak"
            setTextColor(Color.WHITE)
            isChecked = p.getBoolean("sahur_imsak_enabled", true)
        }
        box.addView(fastingEnabled)
        val imsakOffsetInput = EditText(this).apply {
            hint = "Jarak Imsak sebelum Subuh (menit)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(p.getInt("imsak_offset_minutes", 10).toString())
            setTextColor(Color.WHITE)
        }
        box.addView(imsakOffsetInput)
        val sahurNoticeInput = EditText(this).apply {
            hint = "Pengingat Sahur sebelum Imsak (menit)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(p.getInt("sahur_notice_minutes", 30).toString())
            setTextColor(Color.WHITE)
        }
        box.addView(sahurNoticeInput)
        box.addView(Button(this).apply {
            text = "TES SUARA SAHUR & IMSAK"
            isAllCaps = false
            setOnClickListener { speakPrayerReminder("Ini adalah tes suara pengingat sahur dan imsak Mihrab TV.") }
        })
        box.addView(TextView(this).apply {
            text = "Suara menggunakan bahasa Indonesia jika tersedia di TV. Jika mesin suara belum tersedia, aplikasi memakai nada pengingat."
            textSize = 12f
            setTextColor(muted)
        })
        box.addView(TextView(this).apply {
            text = "Pengingat bunyi sebelum adzan"
            textSize = 16f
            setTextColor(gold)
            setPadding(0, 14, 0, 5)
        })
        val preAdhanGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        listOf(0 to "Nonaktif", 10 to "10 menit sebelum adzan",
            15 to "15 menit sebelum adzan", 30 to "30 menit sebelum adzan").forEach { (value, label) ->
            preAdhanGroup.addView(RadioButton(this).apply {
                text = label
                tag = value
                id = View.generateViewId()
                isFocusable = true
                isFocusableInTouchMode = true
                setTextColor(Color.WHITE)
                isChecked = p.getInt("pre_adhan_minutes", 0) == value
            })
        }
        box.addView(preAdhanGroup)
        box.addView(Button(this).apply {
            text = "TES BUNYI PENGINGAT"
            isAllCaps = false
            setOnClickListener { playPreAdhanTone(true) }
        })
        box.addView(TextView(this).apply {
            text = "Pengingat berbunyi otomatis sekali untuk setiap waktu shalat dan bekerja offline."
            textSize = 12f
            setTextColor(muted)
        })
        box.addView(TextView(this).apply {
            text = "Audio iqomah saat hitung mundur selesai"
            textSize = 16f
            setTextColor(gold)
            setPadding(0, 14, 0, 5)
        })
        val iqomahMode = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        listOf("off" to "Nonaktif", "tone" to "Nada penanda iqomah",
            "recording" to "Rekaman suara iqomah").forEach { (value, label) ->
            iqomahMode.addView(RadioButton(this).apply {
                text = label
                tag = value
                id = View.generateViewId()
                isFocusable = true
                isFocusableInTouchMode = true
                setTextColor(Color.WHITE)
                isChecked = p.getString("iqomah_audio_mode", "off") == value
            })
        }
        box.addView(iqomahMode)
        box.addView(TextView(this).apply {
            text = if (p.getString("iqomah_audio_uri", null).isNullOrBlank())
                "Belum ada rekaman dipilih" else "Rekaman iqomah sudah dipilih"
            textSize = 13f
            setTextColor(muted)
            setPadding(4, 2, 4, 4)
        })
        val iqomahActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        iqomahActions.addView(Button(this).apply {
            text = "PILIH REKAMAN"
            isAllCaps = false
            setOnClickListener { pickIqomahAudio() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        iqomahActions.addView(Button(this).apply {
            text = "TES PILIHAN"
            isAllCaps = false
            setOnClickListener {
                val radio = iqomahMode.findViewById<RadioButton>(iqomahMode.checkedRadioButtonId)
                playIqomahAudio(radio?.tag?.toString() ?: "off", true)
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        box.addView(iqomahActions)
        box.addView(TextView(this).apply {
            text = "Rekaman dipilih dari file di TV/USB dan dapat diputar tanpa internet."
            textSize = 12f
            setTextColor(muted)
        })
        box.addView(TextView(this).apply { text = "Volume audio adzan"; textSize = 16f })
        val volume = SeekBar(this).apply {
            max = 100
            progress = (p.getFloat("adhan_volume", 0.85f) * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val v = (seekBar?.progress ?: 85) / 100f
                    p.edit().putFloat("adhan_volume", v).apply()
                    try { adhanPlayer?.setVolume(v, v) } catch (_: Exception) {}
                }
            })
        }
        box.addView(volume)
        val prayerNames = listOf("SUBUH", "ZUHUR", "ASHAR", "MAGHRIB", "ISYA")
        prayerNames.forEachIndexed { index, prayerName ->
            box.addView(TextView(this).apply {
                text = "Audio $prayerName"
                textSize = 15f
                setTextColor(gold)
                setPadding(0, 10, 0, 3)
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val choose = Button(this).apply {
                text = if (p.getString("adhan_uri_$index", null).isNullOrBlank()) "PILIH FILE" else "GANTI FILE"
                isAllCaps = false
                setOnClickListener { pickAdhan(index) }
            }
            val preview = Button(this).apply {
                text = "TES"
                isAllCaps = false
                setOnClickListener { playAdhan(index) }
            }
            val reset = Button(this).apply {
                text = "BAWAAN"
                isAllCaps = false
                setOnClickListener {
                    p.edit().remove("adhan_uri_$index").apply()
                    choose.text = "PILIH FILE"
                    Toast.makeText(this@MainActivity, "Audio $prayerName kembali ke bawaan", Toast.LENGTH_SHORT).show()
                }
            }
            actions.addView(choose, LinearLayout.LayoutParams(0, -2, 1f))
            actions.addView(preview, LinearLayout.LayoutParams(0, -2, 0.55f))
            actions.addView(reset, LinearLayout.LayoutParams(0, -2, 0.8f))
            box.addView(actions)
        }
        val test = Button(this).apply {
            text = "TES AUDIO BAWAAN"
            setOnClickListener { playAdhan() }
        }
        box.addView(test)
        // Bungkus seluruh pengaturan dalam ScrollView agar baris MAGHRIB
        // dan ISYA tidak terpotong pada layar TV berukuran kecil.
        val audioScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(box, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        AlertDialog.Builder(this)
            .setTitle("PENGATURAN ADZAN & IQOMAH")
            .setView(audioScroll)
            .setNegativeButton("TUTUP", null)
            .setPositiveButton("SIMPAN") { _, _ ->
                val editor = p.edit()
                iqomahInputs.forEachIndexed { index, field ->
                    val value = field.text.toString().toIntOrNull()?.coerceIn(1, 60) ?: iqomahMinutes(index)
                    editor.putInt("iqomah_minutes_$index", value)
                }
                val radio = iqomahMode.findViewById<RadioButton>(iqomahMode.checkedRadioButtonId)
                val mode = radio?.tag?.toString() ?: "off"
                val preRadio = preAdhanGroup.findViewById<RadioButton>(preAdhanGroup.checkedRadioButtonId)
                val preMinutes = (preRadio?.tag as? Int) ?: 0
                val imsakOffset = imsakOffsetInput.text.toString().toIntOrNull()?.coerceIn(1, 30) ?: 10
                val sahurNotice = sahurNoticeInput.text.toString().toIntOrNull()?.coerceIn(5, 120) ?: 30
                editor.putString("iqomah_audio_mode", mode)
                    .putInt("pre_adhan_minutes", preMinutes)
                    .putBoolean("sahur_imsak_enabled", fastingEnabled.isChecked)
                    .putInt("imsak_offset_minutes", imsakOffset)
                    .putInt("sahur_notice_minutes", sahurNotice)
                    .apply()
            }
            .show()
    }

    // Offline Hijri display. Android ICU uses Umm al-Qura on API 24+;
    // API 23 falls back to the tabular Islamic calendar.
    private fun hijriDate(dateValue: Date): String {
        val months = arrayOf("Muharram", "Safar", "Rabiul Awal", "Rabiul Akhir",
            "Jumadil Awal", "Jumadil Akhir", "Rajab", "Syaban", "Ramadan",
            "Syawal", "Zulkaidah", "Zulhijah")
        val day: Int
        val month: Int
        val year: Int
        if (Build.VERSION.SDK_INT >= 24) {
            val islamic = android.icu.util.IslamicCalendar()
            islamic.time = dateValue
            day = islamic.get(Calendar.DAY_OF_MONTH)
            month = islamic.get(Calendar.MONTH)
            year = islamic.get(Calendar.YEAR)
        } else {
            val g = Calendar.getInstance().apply { time = dateValue }
            val gy = g.get(Calendar.YEAR)
            val gm = g.get(Calendar.MONTH) + 1
            val gd = g.get(Calendar.DAY_OF_MONTH)
            val a = (14 - gm) / 12
            val y = gy + 4800 - a
            val m = gm + 12 * a - 3
            val jd = gd + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045
            var l = jd - 1948440 + 10632
            val n = (l - 1) / 10631
            l = l - 10631 * n + 354
            val j = (10985 - l) / 5316 * (50 * l) / 17719 + (l / 5670) * (43 * l) / 15238
            l = l - (30 - j) / 15 * (17719 * j) / 50 - j / 16 * (15238 * j) / 43 + 29
            val mm = (24 * l) / 709
            day = (l - (709 * mm) / 24).toInt()
            month = (mm - 1).toInt()
            year = (30 * n + j - 30).toInt()
        }
        return "$day ${months[month.coerceIn(0, 11)]} $year H"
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
        // Kriteria hisab Kemenag RI: Subuh -20°, Isya -18°,
        // terbit dan Magrib sekitar -1°, Asar Syafi'i (faktor 1).
        // Ihtiyat: pembulatan ke menit berikutnya, lalu +2 menit
        // untuk waktu shalat; terbit dikurangi 2 menit.
        val raw = listOf(noon-angle(-20.0), noon-angle(-1.0), noon,
            noon+angle(asrAlt), noon+angle(-1.0), noon+angle(-18.0))
        return raw.mapIndexed { index, value ->
            val roundedUp = ceil(value)
            val adjusted = if (index == 1) roundedUp - 2.0 else roundedUp + 2.0
            ((adjusted % 1440.0) + 1440.0) % 1440.0
        }
    }
    private fun fmt(v: Double) = "%02d:%02d".format(v.toInt()/60, v.toInt()%60)

    private fun styledDailyHadithDisplay(): CharSequence {
        val hadith = dailyHadithForToday()
        val display = "${hadith.arabic}\n${hadith.translation}\n${hadith.source}"
        val styled = android.text.SpannableString(display)
        val translationStart = hadith.arabic.length + 1
        val translationEnd = translationStart + hadith.translation.length
        styled.setSpan(
            android.text.style.TypefaceSpan("sans-serif"),
            translationStart,
            translationEnd,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        val sourceStart = translationEnd + 1
        styled.setSpan(
            android.text.style.RelativeSizeSpan(0.65f),
            sourceStart,
            display.length,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return styled
    }

    private data class DailyAyat(val arabic: String, val translation: String, val source: String)
    private data class DailyHadith(val arabic: String, val translation: String, val source: String) {
        val display: String get() = "$arabic\n$translation\n$source"
        val fullText: String get() = "Rasulullah ﷺ bersabda:\n$arabic\n$translation\n$source"
    }

    // Konten dipilih berdasarkan tanggal lokal, sehingga tetap sama sepanjang hari
    // dan berganti otomatis setelah tanggal berganti, tanpa koneksi internet.
    private fun dailyContentIndex(size: Int): Int {
        val key = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()).toLong()
        return (key % size).toInt()
    }

    private fun dailyAyatForToday(): DailyAyat {
        val items = listOf(
            DailyAyat("فَإِنَّ مَعَ الْعُسْرِ يُسْرًا", "Maka sesungguhnya bersama kesulitan ada kemudahan.", "QS. Al-Insyirah: 5"),
            DailyAyat("إِنَّ اللَّهَ مَعَ الصَّابِرِينَ", "Sesungguhnya Allah bersama orang-orang yang sabar.", "QS. Al-Baqarah: 153"),
            DailyAyat("فَاذْكُرُونِي أَذْكُرْكُمْ", "Ingatlah kepada-Ku, niscaya Aku ingat kepadamu.", "QS. Al-Baqarah: 152"),
            DailyAyat("وَاللَّهُ يُحِبُّ الْمُحْسِنِينَ", "Allah mencintai orang-orang yang berbuat baik.", "QS. Ali 'Imran: 134"),
            DailyAyat("إِنَّ اللَّهَ غَفُورٌ رَحِيمٌ", "Sungguh, Allah Maha Pengampun, Maha Penyayang.", "QS. Al-Baqarah: 173"),
            DailyAyat("وَقُولُوا لِلنَّاسِ حُسْنًا", "Bertuturkatalah yang baik kepada manusia.", "QS. Al-Baqarah: 83"),
            DailyAyat("إِنَّ مَعِيَ رَبِّي سَيَهْدِينِ", "Sesungguhnya Tuhanku bersamaku; Dia akan memberi petunjuk kepadaku.", "QS. Asy-Syu'ara: 62")
        )
        return items[dailyContentIndex(items.size)]
    }

    private fun dailyHadithForToday(): DailyHadith {
        val items = listOf(
            DailyHadith("إِنَّمَا الْأَعْمَالُ بِالنِّيَّاتِ", "Sesungguhnya setiap amal bergantung pada niat.", "HR. Bukhari no. 1; Muslim no. 1907 — sahih"),
            DailyHadith("لَا تَغْضَبْ", "Jangan marah.", "HR. Bukhari no. 6116 — sahih"),
            DailyHadith("الدِّينُ النَّصِيحَةُ", "Agama adalah nasihat.", "HR. Muslim no. 55 — sahih"),
            DailyHadith("الطُّهُورُ شَطْرُ الْإِيمَانِ", "Bersuci adalah separuh iman.", "HR. Muslim no. 223 — sahih"),
            DailyHadith("الْكَلِمَةُ الطَّيِّبَةُ صَدَقَةٌ", "Perkataan yang baik adalah sedekah.", "HR. Bukhari no. 2989; Muslim no. 1009 — sahih"),
            DailyHadith("مَنْ لَا يَرْحَمُ لَا يُرْحَمُ", "Siapa yang tidak menyayangi, tidak akan disayangi.", "HR. Bukhari no. 6013; Muslim no. 2319 — sahih"),
            DailyHadith("يَسِّرُوا وَلَا تُعَسِّرُوا", "Mudahkanlah dan jangan mempersulit.", "HR. Bukhari no. 69; Muslim no. 1734 — sahih")
        )
        return items[dailyContentIndex(items.size)]
    }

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
    private val hadis: String get() = dailyHadithForToday().fullText
}
package com.digitalprayertime

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setBackgroundColor(Color.rgb(15, 15, 15))
        layout.setPadding(40, 40, 40, 40)

        val title = TextView(this)
        title.text = "DIGITAL PRAYER TIME"
        title.textSize = 32f
        title.setTextColor(Color.rgb(212, 175, 55))
        title.gravity = Gravity.CENTER

        val subtitle = TextView(this)
        subtitle.text = "JADWAL SHALAT HARI INI"
        subtitle.textSize = 22f
        subtitle.setTextColor(Color.WHITE)
        subtitle.gravity = Gravity.CENTER

        layout.addView(title)
        layout.addView(subtitle)

        val prayers = listOf(
            "SUBUH       04:35",
            "ZUHUR       12:05",
            "ASAR        15:25",
            "MAGRIB      18:05",
            "ISYA        19:20"
        )

        prayers.forEach {
            val text = TextView(this)
            text.text = it
            text.textSize = 26f
            text.setTextColor(Color.WHITE)
            text.gravity = Gravity.CENTER
            text.setPadding(20, 15, 20, 15)
            layout.addView(text)
        }

        setContentView(layout)
    }
}

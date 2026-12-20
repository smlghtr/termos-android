package dev.termos.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

/** TermOS settings: theme, keyboard, home page, widgets, pinned shortcuts. */
class SettingsActivity : Activity() {

    private lateinit var content: LinearLayout

    private val dm get() = resources.displayMetrics
    private fun dp(v: Int): Int = (v * dm.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Colors.apply(Themes.byId(Prefs.theme(this)))
        @Suppress("DEPRECATION")
        window.statusBarColor = Colors.bar
        window.setBackgroundDrawableResource(android.R.color.transparent)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.bg)
            setPadding(dp(18), dp(48), dp(18), dp(32))
        }

        content.addView(TextView(this).apply {
            text = "TermOS settings"
            typeface = Typeface.MONOSPACE
            textSize = 20f
            setTextColor(Colors.accent)
        })

        section("appearance")
        radioGroup(
            "Theme",
            Themes.ALL.map { it.label to it.id },
            Prefs.theme(this)
        ) { id ->
            Prefs.get(this).edit().putString(Prefs.THEME, id).apply()
            Colors.apply(Themes.byId(id))
            recreate()
        }
        slider("Terminal font size", 9, 20, Prefs.font(this), 1f) { v ->
            Prefs.get(this).edit().putFloat(Prefs.FONT, v).apply()
        }

        section("keyboard")
        radioGroup(
            "Keyboard",
            listOf(
                "Built-in hacker keyboard (recommended)" to "builtin",
                "Device keyboard / IME" to "ime"
            ),
            Prefs.kbMode(this)
        ) { id ->
            Prefs.get(this).edit().putString(Prefs.KB_MODE, id).apply()
        }
        slider("Built-in keyboard height", 80, 140, Prefs.kbScale(this) * 100f, 5f) { v ->
            Prefs.get(this).edit().putFloat(Prefs.KB_SCALE, v / 100f).apply()
        }

        section("home")
        radioGroup(
            "Start page",
            listOf("Dashboard (widgets + shortcuts)" to "home", "Terminal" to "terminal"),
            Prefs.startPage(this)
        ) { id ->
            Prefs.get(this).edit().putString(Prefs.START_PAGE, id).apply()
        }
        val widgets = Prefs.widgets(this).toMutableSet()
        for (w in Prefs.ALL_WIDGETS) {
            check("Widget: $w", w in widgets) { on ->
                if (on) widgets.add(w) else widgets.remove(w)
                Prefs.get(this).edit().putString(Prefs.WIDGETS, widgets.joinToString(",")).apply()
            }
        }
        button("Clear pinned shortcuts") {
            Prefs.setPinned(this, emptyList())
        }

        section("system")
        button("Home app (system picker)") {
            try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } catch (_: Throwable) {}
        }
        button("Phone settings") {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Throwable) {}
        }
        button("Reset all TermOS settings") {
            Prefs.reset(this)
            recreate()
        }

        val scroll = ScrollView(this).apply { addView(content) }
        scroll.setBackgroundColor(Colors.bg)
        setContentView(scroll)
    }

    // ---------------------------------------------------------------- helpers

    private fun section(title: String) {
        content.addView(TextView(this).apply {
            text = "# $title"
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextColor(Colors.accent)
            setPadding(0, dp(20), 0, dp(6))
        })
    }

    private fun label(msg: String): TextView = TextView(this).apply {
        text = msg
        typeface = Typeface.MONOSPACE
        textSize = 13f
        setTextColor(Colors.fg)
        setPadding(0, dp(8), 0, dp(2))
    }

    private fun radioGroup(title: String, options: List<Pair<String, String>>, selected: String, onChange: (String) -> Unit) {
        content.addView(label(title))
        val group = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        for ((text, key) in options) {
            val rb = RadioButton(this).apply {
                this.text = text
                this.id = key.hashCode()
                isChecked = key == selected
                setTextColor(Colors.fg)
                textSize = 13f
                typeface = Typeface.MONOSPACE
                buttonTintList = android.content.res.ColorStateList.valueOf(Colors.accent)
            }
            group.addView(rb)
        }
        group.setOnCheckedChangeListener { g, checkedId ->
            val picked = options.firstOrNull { it.second.hashCode() == checkedId }?.second ?: return@setOnCheckedChangeListener
            if (picked != selected) onChange(picked)
        }
        content.addView(group)
    }

    private fun slider(title: String, min: Int, max: Int, initial: Float, step: Float, onChange: (Float) -> Unit) {
        val tv = label("$title: ${initial.toInt()}")
        content.addView(tv)
        val sb = SeekBar(this).apply {
            this.max = ((max - min) / step).toInt()
            this.progress = ((initial - min) / step).toInt().coerceIn(0, this.max)
            progressTintList = android.content.res.ColorStateList.valueOf(Colors.accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(Colors.accent)
        }
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = min + progress * step
                tv.text = "$title: ${v.toInt()}"
                if (fromUser) onChange(v)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        content.addView(sb)
    }

    private fun check(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val cb = CheckBox(this).apply {
            text = title
            isChecked = checked
            setTextColor(Colors.fg)
            textSize = 13f
            typeface = Typeface.MONOSPACE
            buttonTintList = android.content.res.ColorStateList.valueOf(Colors.accent)
            setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        }
        content.addView(cb)
    }

    private fun button(title: String, click: () -> Unit) {
        content.addView(Button(this).apply {
            text = title
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Colors.fg)
            background = GradientDrawable().apply {
                setColor(Colors.card)
                cornerRadius = 10f * dm.density
                setStroke((1f * dm.density).toInt(), Colors.keyDown)
            }
            setOnClickListener { click() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).also {
                it.setMargins(0, dp(6), 0, 0)
            }
        })
    }
}

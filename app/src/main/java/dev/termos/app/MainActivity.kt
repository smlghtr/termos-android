package dev.termos.app

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var termView: TerminalView
    private lateinit var keyboard: HackKeyboardView
    private lateinit var titleView: TextView
    private lateinit var statusView: TextView

    private var session: TermSession? = null
    private val shadow = StringBuilder()
    private var shadowValid = true
    private var kbVisible = true

    private val taps = ArrayDeque<Long>()
    private val handler = Handler(Looper.getMainLooper())
    private val statusTick = object : Runnable {
        override fun run() {
            updateStatus()
            handler.postDelayed(this, 15_000L)
        }
    }

    private val dm get() = resources.displayMetrics
    private fun dp(v: Int): Int = (v * dm.density).toInt()

    companion object {
        private const val PREFS = "termos"
        private const val KEY_FONT = "font"
        private const val KEY_KB = "kb"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        window.statusBarColor = 0xFF161B22.toInt()

        if (CrashGuard.shouldRecover(this)) {
            showRecovery()
            return
        }
        buildUi()
        attachSession()
    }

    override fun onResume() {
        super.onResume()
        if (::termView.isInitialized) {
            handler.removeCallbacks(statusTick)
            handler.post(statusTick)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(statusTick)
        super.onPause()
    }

    // ------------------------------------------------------------------ layout

    private fun buildUi() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.DEFAULT_BG)
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF161B22.toInt())
            setPadding(dp(8), 0, dp(2), 0)
        }
        titleView = TextView(this).apply {
            text = "termos"
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#58D68D"))
            textSize = 11f
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
        }
        statusView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 11f
            setSingleLine()
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener { onPanicTap() }
        }
        val menuBtn = TextView(this).apply {
            text = "\u2630"
            textSize = 17f
            setTextColor(Color.parseColor("#E6EDF3"))
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { showMenu() }
        }
        bar.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(statusView)
        bar.addView(menuBtn)
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(26)))

        termView = TerminalView(this)
        termView.setTextSize(prefs.getFloat(KEY_FONT, 13f))
        termView.onResize = { r, c -> session?.resize(r, c) }
        termView.onTap = {
            // tap = just focus; nothing disruptive
            termView.requestFocus()
        }
        root.addView(termView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        keyboard = HackKeyboardView(this)
        keyboard.rows = loadKeyboardRows()
        keyboard.onSend = { seq -> onUserInput(seq) }
        keyboard.onAction = { act ->
            when (act) {
                "MENU" -> showMenu()
                "APPS" -> showApps()
                "KB" -> toggleKeyboard()
            }
        }
        kbVisible = prefs.getBoolean(KEY_KB, true)
        keyboard.visibility = if (kbVisible) View.VISIBLE else View.GONE
        root.addView(keyboard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }

        setContentView(root)
        root.requestApplyInsets()
    }

    private fun loadKeyboardRows(): List<List<KeySpec>> {
        val f = File(filesDir, "keyboard.conf")
        if (!f.exists()) {
            try {
                assets.open("keyboard.conf").use { input -> f.outputStream().use { input.copyTo(it) } }
            } catch (_: Throwable) {
                return HackKeyboardView.defaultLayout()
            }
        }
        return try {
            HackKeyboardView.parseConfig(f.readText())
        } catch (_: Throwable) {
            HackKeyboardView.defaultLayout()
        }
    }

    // ----------------------------------------------------------------- session

    private fun attachSession() {
        val existing = TermHolder.session
        val reuse = existing != null && existing.alive
        val s = existing ?: TermSession(TerminalEmulator(24, 80)).also { TermHolder.session = it }
        session = s
        termView.emulator = s.emulator
        s.onUpdate = { termView.onOutput() }
        s.onExit = { code -> handler.post { if (session === s) onShellExit(code) } }
        if (!reuse) {
            TermSession.prepare(this)
            s.start(this, arrayOf("/system/bin/sh"), TermSession.homeDir(this).absolutePath)
        }
        updateStatus()
        termView.invalidate()
    }

    private fun onShellExit(code: Int) {
        val msg = "\r\n\u001b[33m[shell exited: $code — use \u2630 → New shell]\u001b[0m\r\n"
        val bytes = msg.toByteArray()
        session?.emulator?.write(bytes, bytes.size)
        termView.invalidate()
    }

    // ------------------------------------------------------------------- input

    private fun onUserInput(text: String) {
        val s = session ?: return
        when {
            text == "\r" -> {
                val line = if (shadowValid) shadow.toString().trim() else ""
                shadow.setLength(0)
                shadowValid = true
                if (line.isNotEmpty() && tryLaunchCommand(line)) {
                    s.write("\u0015") // kill the line in the shell
                    return
                }
                s.write(text)
            }
            text == "\u007f" -> {
                if (shadow.isNotEmpty()) shadow.setLength(shadow.length - 1)
                s.write(text)
            }
            text == "\u0015" || text == "\u0003" -> {
                shadow.setLength(0)
                shadowValid = true
                s.write(text)
            }
            text.length == 1 && text[0].code in 0x20..0x7E -> {
                if (shadowValid) shadow.append(text)
                s.write(text)
            }
            else -> {
                // tab completion, arrows, esc sequences: line buffer is now unknown
                shadowValid = false
                s.write(text)
            }
        }
    }

    /** `!spot` or `app spot` jumps to an installed app. */
    private fun tryLaunchCommand(line: String): Boolean {
        val q: String = when {
            line.startsWith("!") && line.length > 1 -> line.substring(1)
            line == "!" -> ""
            line == "app" -> ""
            line.startsWith("app ") -> line.substring(4)
            else -> return false
        }
        AppIndex.ensureLoaded(this)
        if (q.isBlank()) {
            showApps()
            return true
        }
        val hit = AppIndex.search(q, 1).firstOrNull()
        if (hit != null) {
            AppIndex.launch(this, hit)
            return true
        }
        session?.write("\u0015")
        val msg = "\r\n\u001b[31mtermos: no app matches \"$q\"\u001b[0m\r\n"
        val bytes = msg.toByteArray()
        session?.emulator?.write(bytes, bytes.size)
        termView.invalidate()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (session == null) return super.onKeyDown(keyCode, event)
        val seq = keyEventToSequence(event)
        if (seq != null) {
            onUserInput(seq)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun keyEventToSequence(e: KeyEvent): String? {
        val name: String = when (e.keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "ENTER"
            KeyEvent.KEYCODE_DEL -> "BKSP"
            KeyEvent.KEYCODE_FORWARD_DEL -> "DEL"
            KeyEvent.KEYCODE_TAB -> "TAB"
            KeyEvent.KEYCODE_ESCAPE -> "ESC"
            KeyEvent.KEYCODE_DPAD_UP -> "UP"
            KeyEvent.KEYCODE_DPAD_DOWN -> "DOWN"
            KeyEvent.KEYCODE_DPAD_LEFT -> "LEFT"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "RIGHT"
            KeyEvent.KEYCODE_MOVE_HOME -> "HOME"
            KeyEvent.KEYCODE_MOVE_END -> "END"
            KeyEvent.KEYCODE_PAGE_UP -> "PGUP"
            KeyEvent.KEYCODE_PAGE_DOWN -> "PGDN"
            else -> {
                val uc = e.unicodeChar
                if (uc >= 0x20 && uc <= 0x7E) uc.toChar().toString() else null
            }
        } ?: return null
        return Keys.sequence(name, e.isCtrlPressed, e.isAltPressed)
    }

    override fun onBackPressed() {
        if (kbVisible) {
            toggleKeyboard()
            return
        }
        onUserInput("\u001b")
    }

    // -------------------------------------------------------------- operations

    private fun toggleKeyboard() {
        kbVisible = !kbVisible
        keyboard.visibility = if (kbVisible) View.VISIBLE else View.GONE
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_KB, kbVisible).apply()
    }

    private fun showApps() {
        AppDrawerDialog(this) { entry ->
            AppIndex.launch(this, entry)
        }.show()
    }

    private fun showMenu() {
        val items = arrayOf(
            "Apps", "New shell", "Keyboard: ${if (kbVisible) "hide" else "show"}",
            "Font +", "Font -", "Clear scrollback", "Set as home app", "About"
        )
        AlertDialog.Builder(this)
            .setTitle("termos")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showApps()
                    1 -> {
                        session?.close()
                        TermHolder.session = null
                        session = null
                        attachSession()
                    }
                    2 -> toggleKeyboard()
                    3 -> changeFont(+1f)
                    4 -> changeFont(-1f)
                    5 -> {
                        session?.emulator?.scrollback?.clear()
                        termView.invalidate()
                    }
                    6 -> openHomeSettings()
                    7 -> showAbout()
                }
            }
            .show()
    }

    private fun changeFont(delta: Float) {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val cur = prefs.getFloat(KEY_FONT, 13f)
        val next = (cur + delta).coerceIn(9f, 20f)
        prefs.edit().putFloat(KEY_FONT, next).apply()
        termView.setTextSize(next)
        root.requestLayout()
    }

    private fun openHomeSettings() {
        val i = Intent(Settings.ACTION_HOME_SETTINGS)
        try {
            startActivity(i)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Throwable) {
            }
        }
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("TermOS 0.1.0")
            .setMessage(
                "Tiny Android terminal + launcher.\n\n" +
                    "• type `!app` or `app name` to launch apps\n" +
                    "• \u2630 menu or APPS key for the app drawer\n" +
                    "• long-press a key for its alt symbol\n" +
                    "• CTRL/ALT latch for one keystroke\n" +
                    "• keyboard layout: files/keyboard.conf\n" +
                    "• 5 taps on the clock opens Android home settings"
            )
            .setPositiveButton("ok", null)
            .show()
    }

    private fun updateStatus() {
        if (!::statusView.isInitialized) return
        val emu = session?.emulator
        titleView.text = emu?.title?.takeIf { it.isNotBlank() } ?: "termos"
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        var free = 0
        if (am != null) {
            am.getMemoryInfo(mi)
            free = (mi.availMem / (1024 * 1024)).toInt()
        }
        val t = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        statusView.text = "${free}MB free · $t"
    }

    private fun onPanicTap() {
        val now = System.currentTimeMillis()
        taps.addLast(now)
        while (taps.isNotEmpty() && now - taps.first() > 3000) taps.removeFirst()
        if (taps.size >= 5) {
            taps.clear()
            openHomeSettings()
        }
    }

    // ---------------------------------------------------------------- recovery

    private fun showRecovery() {
        val ll = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#160D0D"))
            setPadding(dp(24), dp(72), dp(24), dp(24))
        }
        ll.addView(TextView(this).apply {
            text = "TermOS safe mode"
            textSize = 22f
            setTextColor(Color.parseColor("#F85149"))
            typeface = Typeface.MONOSPACE
        })
        ll.addView(TextView(this).apply {
            text = "The terminal crashed 3 times in a minute, so it is paused.\n\n" +
                "You are still inside Android: use the buttons below to leave TermOS or go back to the stock launcher."
            textSize = 14f
            setTextColor(Color.parseColor("#E6EDF3"))
            setPadding(0, dp(12), 0, dp(20))
        })

        fun addBtn(label: String, action: () -> Unit) {
            ll.addView(Button(this).apply {
                text = label
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        addBtn("Change home app") { openHomeSettings() }
        addBtn("Open Android settings") {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Throwable) {}
        }
        addBtn("Show last crash") { showCrashLog() }
        addBtn("Clear crash history & start terminal") {
            CrashGuard.clear(this)
            recreate()
        }

        setContentView(ScrollView(this).apply { addView(ll) })
    }

    private fun showCrashLog() {
        val trace = CrashGuard.lastTrace(this).ifBlank { "no crash recorded" }
        AlertDialog.Builder(this)
            .setTitle("last crash")
            .setMessage(trace.take(1800))
            .setPositiveButton("ok", null)
            .show()
    }
}

/** Keeps the shell alive across activity recreation (rotation, config changes…). */
object TermHolder {
    @Volatile var session: TermSession? = null
}

package dev.termos.app

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.view.inputmethod.InputMethodManager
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
    private lateinit var pager: PagerView
    private lateinit var titleView: TextView
    private lateinit var statusView: TextView
    private lateinit var termView: TerminalView
    private lateinit var keyboard: HackKeyboardView
    private lateinit var homeView: HomeView

    private val appPages = ArrayList<AppTileView>()
    private val appPageStart get() = 2

    private var session: TermSession? = null
    private val shadow = StringBuilder()
    private var shadowValid = true

    private var kbBuiltinShown = true
    private var kbMode = "builtin"
    private var appsVersion = -1
    private var lastThemeId = ""

    private val taps = ArrayDeque<Long>()
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            updateStatus()
            if (::homeView.isInitialized) homeView.refresh()
            handler.postDelayed(this, 15_000L)
        }
    }

    private val dm get() = resources.displayMetrics
    private fun dp(v: Int): Int = (v * dm.density).toInt()

    companion object {
        /** Bump when assets/keyboard.conf changes so installed devices get the new layout. */
        private const val KB_CONF_VERSION = 2
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Colors.apply(Themes.byId(Prefs.theme(this)))
        lastThemeId = Colors.theme.id

        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        window.statusBarColor = Colors.bar

        if (CrashGuard.shouldRecover(this)) {
            showRecovery()
            return
        }
        buildUi()
        attachSession()
        applySettings(firstRun = true)
    }

    override fun onResume() {
        super.onResume()
        if (!::pager.isInitialized) return
        if (Colors.theme.id != Prefs.theme(this)) {
            Colors.apply(Themes.byId(Prefs.theme(this)))
            recreate()
            return
        }
        applySettings(firstRun = false)
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    // ------------------------------------------------------------------ layout

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Colors.bg)
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Colors.bar)
            setPadding(dp(8), 0, dp(2), 0)
        }
        titleView = TextView(this).apply {
            text = "termos"
            typeface = Typeface.MONOSPACE
            setTextColor(Colors.accent)
            textSize = 11f
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
        }
        statusView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            setTextColor(Colors.fg)
            alpha = 0.6f
            textSize = 10.5f
            setSingleLine()
            setPadding(dp(8), 0, dp(6), 0)
            setOnClickListener { onPanicTap() }
        }
        val menuBtn = TextView(this).apply {
            text = "\u2630"
            textSize = 18f
            setTextColor(Colors.fg)
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { showMenu() }
        }
        bar.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(statusView)
        bar.addView(menuBtn)
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))

        pager = PagerView(this)
        pager.onPageChanged = { p -> onPageChanged(p) }

        // page 0: dashboard
        homeView = HomeView(this).apply {
            onTerminal = { goToPage(1) }
            onApps = { goToPage(appPageStart) }
            onSettings = { openSettings() }
            onPickApp = { e -> launchApp(e) }
            onLongPickApp = { e -> unpinDialog(e) }
        }
        pager.addPage(homeView)

        // page 1: terminal
        termView = TerminalView(this)
        termView.setTextSize(Prefs.font(this))
        termView.onResize = { r, c -> session?.resize(r, c) }
        termView.onText = { t -> onUserInput(t) }
        termView.onTap = {
            when {
                kbMode == "ime" -> showIme()
                !kbBuiltinShown -> toggleBuiltinKeyboard()
            }
        }
        pager.addPage(termView)

        // page 2+: app pages (filled in by rebuildAppPages)
        rebuildAppPages()
        pager.settleTo(0)

        root.addView(pager, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        keyboard = HackKeyboardView(this)
        keyboard.rows = loadKeyboardRows()
        keyboard.onSend = { seq -> onUserInput(seq) }
        keyboard.onAction = { act ->
            when (act) {
                "MENU" -> showMenu()
                "APPS" -> { goToPage(appPageStart); pager.pageCount }
                "KB" -> toggleBuiltinKeyboard()
            }
        }
        root.addView(keyboard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }

        setContentView(root)
        root.requestApplyInsets()
    }

    private fun buildAppPages() {
        AppIndex.ensureLoaded(this)
        val all = AppIndex.all()
        val perPage = 4 * 4
        val pageCount = ((all.size + perPage - 1) / perPage).coerceAtLeast(1)
        val newPages = ArrayList<AppTileView>()
        for (p in 0 until pageCount) {
            val from = p * perPage
            val to = minOf(all.size, from + perPage)
            val tv = AppTileView(this).apply {
                cols = 4
                rows = 4
                apps = all.subList(from, to).toList()
                emptyText = "no apps"
                onPick = { e -> launchApp(e) }
                onLongPick = { e -> pinDialog(e) }
            }
            newPages.add(tv)
        }
        for (old in appPages) pager.removePage(old)
        appPages.clear()
        for (v in newPages) {
            pager.addPage(v)
            appPages.add(v)
        }
        appsVersion = AppIndex.version
    }

    private fun rebuildAppPages() {
        buildAppPages()
        onPageChanged(pager.current)
        updateStatus()
    }

    private fun loadKeyboardRows(): List<List<KeySpec>> {
        val f = File(filesDir, "keyboard.conf")
        val prefs = Prefs.get(this)
        val ver = prefs.getInt("kb_conf_ver", 0)
        // Seed or upgrade the layout file; user edits survive until the next asset bump.
        if (!f.exists() || ver < KB_CONF_VERSION) {
            try {
                assets.open("keyboard.conf").use { input -> f.outputStream().use { input.copyTo(it) } }
                prefs.edit().putInt("kb_conf_ver", KB_CONF_VERSION).apply()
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

    // --------------------------------------------------------------- settings

    private fun applySettings(firstRun: Boolean) {
        val font = Prefs.font(this)
        if (termView.textSizeSp != font) termView.setTextSize(font)

        val mode = Prefs.kbMode(this)
        kbMode = mode
        kbBuiltinShown = Prefs.kbVisible(this)
        keyboard.keyScale = Prefs.kbScale(this)

        val pinned = Prefs.pinned(this).mapNotNull { pkg -> AppIndex.all().firstOrNull { it.pkg == pkg } }
        if (firstRun || AppIndex.version != appsVersion) rebuildAppPages()
        homeView.bind(Prefs.widgets(this), pinned)
        onPageChanged(pager.current)

        if (firstRun) {
            val start = if (Prefs.startPage(this) == "terminal") 1 else 0
            pager.post {
                goToPage(start)
                if (start == 1 && kbMode == "ime") showIme()
            }
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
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

    // -------------------------------------------------------------- page logic

    private fun onPageChanged(page: Int) {
        if (!::keyboard.isInitialized) return
        val onTerminal = page == 1
        val showBuiltin = onTerminal && kbMode == "builtin" && kbBuiltinShown
        keyboard.visibility = if (showBuiltin) View.VISIBLE else View.GONE
        if (!onTerminal) hideIme()
        if (onTerminal && kbMode == "ime") termView.requestFocus()
        updateStatus()
    }

    private fun goToPage(page: Int) {
        pager.settleTo(page.coerceIn(0, (pager.pageCount - 1).coerceAtLeast(0)))
    }

    private fun toggleBuiltinKeyboard() {
        kbBuiltinShown = !kbBuiltinShown
        Prefs.get(this).edit().putBoolean(Prefs.KB_VISIBLE, kbBuiltinShown).apply()
        onPageChanged(pager.current)
    }

    private fun updateStatus() {
        if (!::statusView.isInitialized) return
        val emu = session?.emulator
        val title = if (pager.current == 1) (emu?.title?.takeIf { it.isNotBlank() } ?: "termos") else "termos"
        titleView.text = title

        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        var free = 0
        if (am != null) {
            am.getMemoryInfo(mi)
            free = (mi.availMem / (1024 * 1024)).toInt()
        }
        val t = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        val page = "${pager.current + 1}/${pager.pageCount.coerceAtLeast(1)}"
        statusView.text = "${free}MB · $t · $page"
    }

    // -------------------------------------------------------------- app actions

    private fun launchApp(e: AppIndex.AppEntry) {
        if (!AppIndex.launch(this, e)) {
            toast("could not launch ${e.label}")
        }
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun pinDialog(e: AppIndex.AppEntry) {
        val pinned = Prefs.pinned(this).contains(e.pkg)
        val items = if (pinned) arrayOf("Unpin from home", "Launch", "App info") else arrayOf("Pin to home", "Launch", "App info")
        AlertDialog.Builder(this)
            .setTitle(e.label)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> { Prefs.togglePin(this, e.pkg); refreshHome() }
                    1 -> launchApp(e)
                    2 -> {
                        try {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${e.pkg}")))
                        } catch (_: Throwable) {}
                    }
                }
            }
            .show()
    }

    private fun unpinDialog(e: AppIndex.AppEntry) {
        AlertDialog.Builder(this)
            .setTitle(e.label)
            .setItems(arrayOf("Unpin from home", "Launch")) { _, which ->
                when (which) {
                    0 -> { Prefs.togglePin(this, e.pkg); refreshHome() }
                    1 -> launchApp(e)
                }
            }
            .show()
    }

    private fun refreshHome() {
        val pinned = Prefs.pinned(this).mapNotNull { pkg -> AppIndex.all().firstOrNull { it.pkg == pkg } }
        homeView.bind(Prefs.widgets(this), pinned)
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
                    s.write("\u0015")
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
        if (pager.current != 1 || session == null) return super.onKeyDown(keyCode, event)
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
        if (pager.current == 1 && kbMode == "builtin" && kbBuiltinShown) {
            toggleBuiltinKeyboard()
            return
        }
        if (pager.current != 0) {
            goToPage(0)
            return
        }
        onUserInput("\u001b")
    }

    private fun showIme() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        termView.requestFocus()
        imm.showSoftInput(termView, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideIme() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(termView.windowToken, 0)
    }

    // -------------------------------------------------------------------- menu

    private fun showApps() {
        AppDrawerDialog(this) { entry -> launchApp(entry) }.show()
    }

    private fun showMenu() {
        val items = arrayOf(
            "Terminal",
            "Apps",
            "TermOS settings",
            "New shell",
            "Home app (system)",
            "Phone settings",
            "About"
        )
        AlertDialog.Builder(this)
            .setTitle("termos")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> goToPage(1)
                    1 -> showApps()
                    2 -> openSettings()
                    3 -> {
                        session?.close()
                        TermHolder.session = null
                        session = null
                        attachSession()
                        goToPage(1)
                    }
                    4 -> openHomeSettings()
                    5 -> openPhoneSettings()
                    6 -> showAbout()
                }
            }
            .show()
    }

    private fun openHomeSettings() {
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Throwable) {
            openPhoneSettings()
        }
    }

    private fun openPhoneSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: Throwable) {
        }
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("TermOS 0.2.0")
            .setMessage(
                "Tiny Android terminal + launcher.\n\n" +
                    "• swipe \u2194 between home, terminal and app pages\n" +
                    "• `!app` or `app name` launches an app from the shell\n" +
                    "• long-press an app tile: pin / launch / app info\n" +
                    "• long-press a key for its alt symbol\n" +
                    "• SHIFT once = one capital, double-tap = caps lock\n" +
                    "• keyboard layout: files/keyboard.conf\n" +
                    "• 5 taps on the clock opens Android home settings"
            )
            .setPositiveButton("ok", null)
            .show()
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
            setBackgroundColor(Colors.bg)
            setPadding(dp(24), dp(72), dp(24), dp(24))
        }
        ll.addView(TextView(this).apply {
            text = "TermOS safe mode"
            textSize = 22f
            setTextColor(0xFFF85149.toInt())
            typeface = Typeface.MONOSPACE
        })
        ll.addView(TextView(this).apply {
            text = "The terminal crashed 3 times in a minute, so it is paused.\n\n" +
                "You are still inside Android: use the buttons below to leave TermOS or go back to the stock launcher."
            textSize = 14f
            setTextColor(Colors.fg)
            setPadding(0, dp(12), 0, dp(20))
        })

        fun addBtn(label: String, action: () -> Unit) {
            ll.addView(Button(this).apply {
                text = label
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        addBtn("Change home app") { openHomeSettings() }
        addBtn("Open Android settings") { openPhoneSettings() }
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

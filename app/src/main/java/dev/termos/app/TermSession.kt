package dev.termos.app

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * One running shell: owns the pty fd, the reader thread and the emulator.
 * Kept alive across activity recreations by [TermHolder].
 */
class TermSession(val emulator: TerminalEmulator) {

    @Volatile var fd: Int = -1
    @Volatile var pid: Int = -1
    @Volatile var alive: Boolean = false

    /** Called on the reader thread after new output landed in the emulator. */
    @Volatile var onUpdate: (() -> Unit)? = null
    @Volatile var onExit: ((Int) -> Unit)? = null

    private var reader: Thread? = null
    private val writeLock = Any()
    private val ioBuf = ByteArray(8192)

    fun start(ctx: Context, argv: Array<String>, cwd: String, extraEnv: Map<String, String> = emptyMap()) {
        val env = buildEnv(ctx, cwd, extraEnv)
        val res = try {
            NativePty.createSubprocess(argv, env, cwd, emulator.rows, emulator.cols)
        } catch (e: IOException) {
            onExit?.invoke(127)
            return
        }
        if (res == null) { onExit?.invoke(127); return }

        fd = res[0]
        pid = res[1]
        alive = true

        emulator.respond = { reply -> write(reply) }

        reader = Thread({ readerLoop() }, "termos-reader").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
    }

    private fun readerLoop() {
        val buf = ByteArray(4096)
        try {
            while (true) {
                val n = NativePty.readBytes(fd, buf, 0, buf.size)
                if (n <= 0) break
                emulator.write(buf, n)
                onUpdate?.invoke()
            }
        } catch (_: Throwable) {
            // fd closed under us
        }
        alive = false
        val code = if (pid > 0) NativePty.waitFor(pid) else -1
        onUpdate?.invoke()
        onExit?.invoke(code)
    }

    fun write(text: String) {
        writeBytes(text.toByteArray(Charsets.UTF_8))
    }

    fun writeBytes(bytes: ByteArray) {
        if (fd < 0) return
        synchronized(writeLock) {
            var off = 0
            while (off < bytes.size) {
                val n = NativePty.writeBytes(fd, bytes, off, bytes.size - off)
                if (n <= 0) break
                off += n
            }
        }
    }

    fun resize(rows: Int, cols: Int) {
        if (rows == emulator.rows && cols == emulator.cols) return
        emulator.resize(rows, cols)
        val f = fd
        if (f >= 0) NativePty.setWindowSize(f, rows, cols)
        onUpdate?.invoke()
    }

    fun close() {
        val f = fd
        fd = -1
        if (f >= 0) NativePty.closeFd(f)
        val p = pid
        if (p > 0) try { android.os.Process.sendSignal(p, 9) } catch (_: Throwable) {}
        alive = false
    }

    companion object {
        private const val RC_NAME = ".mkshrc"

        fun homeDir(ctx: Context) = File(ctx.filesDir, "home")
        fun tmpDir(ctx: Context) = File(ctx.filesDir, "tmp")
        fun binDir(ctx: Context) = File(ctx.filesDir, "usr/bin")

        /** Create the sandbox dirs and seed a default rc file. */
        fun prepare(ctx: Context) {
            homeDir(ctx).mkdirs()
            tmpDir(ctx).mkdirs()
            binDir(ctx).mkdirs()
            val rc = File(homeDir(ctx), RC_NAME)
            if (!rc.exists()) {
                try {
                    ctx.assets.open("mkshrc").use { input -> rc.outputStream().use { input.copyTo(it) } }
                } catch (_: Throwable) {
                    rc.writeText("PS1='$ '\n")
                }
            }
        }

        fun buildEnv(ctx: Context, cwd: String, extra: Map<String, String>): Array<String> {
            val home = homeDir(ctx).absolutePath
            val prefix = File(ctx.filesDir, "usr").absolutePath
            val path = "$prefix/bin:/system/bin:/system/xbin:/vendor/bin:/product/bin"
            val m = LinkedHashMap<String, String>()
            m["HOME"] = home
            m["PREFIX"] = prefix
            m["PATH"] = path
            m["TERM"] = "xterm-256color"
            m["COLORTERM"] = "truecolor"
            m["LANG"] = "en_US.UTF-8"
            m["LC_ALL"] = "en_US.UTF-8"
            m["TMPDIR"] = tmpDir(ctx).absolutePath
            m["SHELL"] = "/system/bin/sh"
            m["PWD"] = cwd
            m["TERMOS"] = "1"
            m["ENV"] = "$home/$RC_NAME"
            m.putAll(extra)
            return m.entries.map { "${it.key}=${it.value}" }.toTypedArray()
        }
    }
}

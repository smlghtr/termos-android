package dev.termos.app

/** JNI bridge to the tiny native PTY helper (libtermos_pty.so). */
object NativePty {
    init {
        System.loadLibrary("termos_pty")
    }

    /** Returns [ptyMasterFd, pid] or null on failure (IOException is thrown). */
    @JvmStatic external fun createSubprocess(
        argv: Array<String>, envp: Array<String>, cwd: String?, rows: Int, cols: Int
    ): IntArray?

    @JvmStatic external fun setWindowSize(fd: Int, rows: Int, cols: Int)
    @JvmStatic external fun readBytes(fd: Int, buf: ByteArray, off: Int, len: Int): Int
    @JvmStatic external fun writeBytes(fd: Int, buf: ByteArray, off: Int, len: Int): Int
    @JvmStatic external fun waitFor(pid: Int): Int
    @JvmStatic external fun closeFd(fd: Int)
    @JvmStatic external fun isExecutable(path: String): Boolean
}

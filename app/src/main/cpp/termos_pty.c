/*
 * TermOS - PTY bridge (JNI)
 * Runs a login shell on a real pseudo-terminal owned by this app's uid.
 * Deliberately tiny: no libc++ dependency, no allocations after fork().
 */
#define _GNU_SOURCE

#include <jni.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdlib.h>
#include <string.h>
#include <termios.h>
#include <unistd.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/wait.h>

#define JNI_FN(name) Java_dev_termos_app_NativePty_##name

static void throw_io(JNIEnv *env, const char *what) {
    jclass cls = (*env)->FindClass(env, "java/io/IOException");
    if (cls != NULL) {
        char msg[256];
        snprintf(msg, sizeof(msg), "%s: %s", what, strerror(errno));
        (*env)->ThrowNew(env, cls, msg);
    }
}

/* Build a NULL terminated C string array from a jstring array. */
static char **to_c_array(JNIEnv *env, jobjectArray arr) {
    if (arr == NULL) return NULL;
    jsize n = (*env)->GetArrayLength(env, arr);
    char **out = (char **) calloc((size_t) n + 1, sizeof(char *));
    if (out == NULL) return NULL;
    for (jsize i = 0; i < n; i++) {
        jstring s = (jstring) (*env)->GetObjectArrayElement(env, arr, i);
        if (s == NULL) continue;
        const char *utf = (*env)->GetStringUTFChars(env, s, NULL);
        out[i] = strdup(utf ? utf : "");
        if (utf) (*env)->ReleaseStringUTFChars(env, s, utf);
        (*env)->DeleteLocalRef(env, s);
    }
    return out;
}

static void free_c_array(char **arr) {
    if (arr == NULL) return;
    for (size_t i = 0; arr[i] != NULL; i++) free(arr[i]);
    free(arr);
}

/* Default termios for the slave side: raw-ish, but keep signals + utf8. */
static void setup_termios(int fd) {
    struct termios tios;
    if (tcgetattr(fd, &tios) != 0) return;
    cfmakeraw(&tios);
    tios.c_iflag |= IUTF8;
    tios.c_iflag &= ~(IXOFF);
    tios.c_lflag |= ISIG | IEXTEN;
    tios.c_cc[VERASE] = 0x7f;   /* DEL */
    tios.c_cc[VINTR] = 0x03;    /* ^C */
    tios.c_cc[VKILL] = 0x15;    /* ^U */
    tios.c_cc[VEOF] = 0x04;     /* ^D */
    tios.c_cc[VSTART] = 0x11;   /* ^Q */
    tios.c_cc[VSTOP] = 0x13;    /* ^S */
    tios.c_cc[VSUSP] = 0x1a;    /* ^Z */
    tios.c_cc[VLNEXT] = 0x16;   /* ^V */
    tios.c_cc[VWERASE] = 0x17;  /* ^W */
    tios.c_cc[VREPRINT] = 0x12; /* ^R */
    tios.c_cc[VDISCARD] = 0x0f; /* ^O */
    tcsetattr(fd, TCSANOW, &tios);
}

/*
 * int[] createSubprocess(String[] argv, String[] envp, String cwd, int rows, int cols)
 * returns {ptyMasterFd, pid} or null on failure.
 */
JNIEXPORT jintArray JNICALL
JNI_FN(createSubprocess)(JNIEnv *env, jclass clazz, jobjectArray argvArr,
                         jobjectArray envArr, jstring cwdStr, jint rows, jint cols) {
    (void) clazz;

    char **argv = to_c_array(env, argvArr);
    char **envp = to_c_array(env, envArr);
    const char *cwd = NULL;
    if (cwdStr != NULL) cwd = (*env)->GetStringUTFChars(env, cwdStr, NULL);

    if (argv == NULL || argv[0] == NULL || envp == NULL) {
        free_c_array(argv);
        free_c_array(envp);
        errno = EINVAL;
        throw_io(env, "createSubprocess: bad arguments");
        return NULL;
    }

    int master = -1;
    int slave = -1;
    char *slave_name = NULL;

    /* Open the pty via /dev/ptmx (bionic friendly, no forkpty needed). */
    master = open("/dev/ptmx", O_RDWR | O_CLOEXEC);
    if (master < 0) goto fail;
    if (grantpt(master) != 0) goto fail;
    if (unlockpt(master) != 0) goto fail;
    slave_name = ptsname(master);
    if (slave_name == NULL) goto fail;

    slave = open(slave_name, O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (slave < 0) goto fail;

    setup_termios(slave);

    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_row = (unsigned short) (rows > 0 ? rows : 24);
    ws.ws_col = (unsigned short) (cols > 0 ? cols : 80);
    ioctl(slave, TIOCSWINSZ, &ws);

    pid_t pid = fork();
    if (pid < 0) goto fail;

    if (pid == 0) {
        /* ---- child: only async-signal-safe calls from here on ---- */
        setsid();
        ioctl(slave, TIOCSCTTY, 0);

        if (dup2(slave, STDIN_FILENO) < 0) _exit(127);
        if (dup2(slave, STDOUT_FILENO) < 0) _exit(127);
        if (dup2(slave, STDERR_FILENO) < 0) _exit(127);
        if (slave > 2) close(slave);
        close(master);

        struct sigaction sa;
        memset(&sa, 0, sizeof(sa));
        sa.sa_handler = SIG_DFL;
        sigemptyset(&sa.sa_mask);
        for (int sig = 1; sig < 32; sig++) {
            if (sig != SIGKILL && sig != SIGSTOP) sigaction(sig, &sa, NULL);
        }
        sigset_t empty;
        sigemptyset(&empty);
        sigprocmask(SIG_SETMASK, &empty, NULL);

        if (cwd != NULL) { if (chdir(cwd) != 0) { /* fall back to cwd */ } }
        execve(argv[0], argv, envp);

        /* exec failed: tell the parent, then die. */
        const char *err = "TermOS: exec failed\n";
        ssize_t ignored = write(STDERR_FILENO, err, strlen(err));
        (void) ignored;
        _exit(127);
    }

    /* ---- parent ---- */
    close(slave);
    if (cwd != NULL) (*env)->ReleaseStringUTFChars(env, cwdStr, cwd);
    free_c_array(argv);
    free_c_array(envp);

    jint result[2];
    result[0] = (jint) master;
    result[1] = (jint) pid;
    jintArray out = (*env)->NewIntArray(env, 2);
    if (out == NULL) { close(master); return NULL; }
    (*env)->SetIntArrayRegion(env, out, 0, 2, result);
    return out;

fail: {
        int saved = errno;
        if (slave >= 0) close(slave);
        if (master >= 0) close(master);
        if (cwd != NULL) (*env)->ReleaseStringUTFChars(env, cwdStr, cwd);
        free_c_array(argv);
        free_c_array(envp);
        errno = saved;
        throw_io(env, "createSubprocess");
        return NULL;
    }
}

JNIEXPORT void JNICALL
JNI_FN(setWindowSize)(JNIEnv *env, jclass clazz, jint fd, jint rows, jint cols) {
    (void) env; (void) clazz;
    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_row = (unsigned short) rows;
    ws.ws_col = (unsigned short) cols;
    ioctl((int) fd, TIOCSWINSZ, &ws);
}

/* Blocking read. Returns bytes read, 0 on EOF, -1 on error. */
JNIEXPORT jint JNICALL
JNI_FN(readBytes)(JNIEnv *env, jclass clazz, jint fd, jbyteArray buf, jint off, jint len) {
    (void) clazz;
    if (len <= 0) return 0;
    jbyte tmp[8192];
    if (len > (jint) sizeof(tmp)) len = (jint) sizeof(tmp);
    ssize_t n;
    do {
        n = read((int) fd, tmp, (size_t) len);
    } while (n < 0 && errno == EINTR);
    if (n > 0) (*env)->SetByteArrayRegion(env, buf, off, (jsize) n, tmp);
    return (jint) n;
}

JNIEXPORT jint JNICALL
JNI_FN(writeBytes)(JNIEnv *env, jclass clazz, jint fd, jbyteArray buf, jint off, jint len) {
    (void) clazz;
    if (len <= 0) return 0;
    jbyte tmp[8192];
    if (len > (jint) sizeof(tmp)) len = (jint) sizeof(tmp);
    (*env)->GetByteArrayRegion(env, buf, off, (jsize) len, tmp);
    ssize_t n;
    do {
        n = write((int) fd, tmp, (size_t) len);
    } while (n < 0 && errno == EINTR);
    return (jint) n;
}

JNIEXPORT jint JNICALL
JNI_FN(waitFor)(JNIEnv *env, jclass clazz, jint pid) {
    (void) env; (void) clazz;
    int status = 0;
    pid_t r;
    do {
        r = waitpid((pid_t) pid, &status, 0);
    } while (r < 0 && errno == EINTR);
    if (r < 0) return -1;
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return -1;
}

JNIEXPORT void JNICALL
JNI_FN(closeFd)(JNIEnv *env, jclass clazz, jint fd) {
    (void) env; (void) clazz;
    if (fd >= 0) close((int) fd);
}

JNIEXPORT jboolean JNICALL
JNI_FN(isExecutable)(JNIEnv *env, jclass clazz, jstring path) {
    (void) clazz;
    if (path == NULL) return JNI_FALSE;
    const char *p = (*env)->GetStringUTFChars(env, path, NULL);
    if (p == NULL) return JNI_FALSE;
    struct stat st;
    jboolean ok = (stat(p, &st) == 0 && S_ISREG(st.st_mode) && access(p, X_OK) == 0)
                  ? JNI_TRUE : JNI_FALSE;
    (*env)->ReleaseStringUTFChars(env, path, p);
    return ok;
}

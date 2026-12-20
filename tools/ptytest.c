#include "jni.h"
#include <stdio.h>
#include <string.h>
#include <stdlib.h>
#include <unistd.h>

/* ---- fake JNIEnv implementation ---- */
static jclass f_FindClass(void *e, const char *n) { (void) e; (void) n; return (jclass) 1; }
static void f_ThrowNew(void *e, jclass c, const char *m) { (void) e; (void) c; printf("THROWN: %s\n", m); }
static jsize f_GetArrayLength(void *e, jobjectArray a) { (void) e; return a->n; }
static jobject f_GetObjectArrayElement(void *e, jobjectArray a, jsize i) {
    (void) e;
    struct jstr *j = malloc(sizeof(*j));
    j->s = a->v[i];
    return (jobject) j;
}
static const char *f_GetStringUTFChars(void *e, jstring s, void *p) { (void) e; (void) p; return s->s; }
static void f_ReleaseStringUTFChars(void *e, jstring s, const char *c) { (void) e; (void) s; (void) c; }
static void f_DeleteLocalRef(void *e, jobject o) { (void) e; (void) o; }
static void f_SetByteArrayRegion(void *e, jbyteArray a, jsize off, jsize len, const jbyte *src) {
    (void) e; memcpy(a->data + off, src, (size_t) len);
}
static void f_GetByteArrayRegion(void *e, jbyteArray a, jsize off, jsize len, jbyte *dst) {
    (void) e; memcpy(dst, a->data + off, (size_t) len);
}
static jintArray f_NewIntArray(void *e, jsize n) { (void) e; (void) n; return calloc(1, sizeof(struct jints)); }
static void f_SetIntArrayRegion(void *e, jintArray a, jsize off, jsize len, const jint *src) {
    (void) e; memcpy(a->v + off, src, (size_t) len * sizeof(jint)); a->len = off + len;
}

static const struct JNINativeInterface iface = {
    f_FindClass, f_ThrowNew, f_GetArrayLength, f_GetObjectArrayElement,
    f_GetStringUTFChars, f_ReleaseStringUTFChars, f_DeleteLocalRef,
    f_SetByteArrayRegion, f_GetByteArrayRegion, f_NewIntArray, f_SetIntArrayRegion
};

/* include the real implementation under test */
#include "termos_pty.c"

static jstring mkstr(const char *s) {
    struct jstr *j = malloc(sizeof(*j));
    j->s = s;
    return j;
}

int main(void) {
    JNIEnv envv = &iface;
    JNIEnv *env = &envv;
    char *argv_c[] = {"/bin/sh", NULL};
    char *envp_c[] = {"TERM=xterm-256color", "PATH=/usr/bin:/bin", NULL};
    struct jarr argv = {1, argv_c};
    struct jarr envp = {2, envp_c};

    jintArray r = Java_dev_termos_app_NativePty_createSubprocess(
        env, (jclass) 1, &argv, &envp, mkstr("/tmp"), 24, 80);
    if (r == NULL) { printf("FAIL: createSubprocess returned null\n"); return 1; }
    int fd = r->v[0];
    int pid = r->v[1];
    printf("PTY fd=%d pid=%d\n", fd, pid);
    if (fd < 0 || pid <= 0) { printf("FAIL: bad fd/pid\n"); return 1; }

    const char *cmd = "echo MARKER_OK; tty; stty size; printf '\\033[1;32mgreen\\033[0m\\n'; exit 7\n";
    struct jbytes out = {calloc(1, 4096), 4096};
    struct jbytes in = {(jbyte *) cmd, (int) strlen(cmd)};
    Java_dev_termos_app_NativePty_writeBytes(env, (jclass) 1, fd, &in, 0, in.len);

    char acc[8192];
    int total = 0;
    while (total < (int) sizeof(acc) - 1) {
        int n = Java_dev_termos_app_NativePty_readBytes(env, (jclass) 1, fd, &out, 0, 4096);
        if (n <= 0) break;
        memcpy(acc + total, out.data, (size_t) n);
        total += n;
        if (total > 4000) break;
    }
    acc[total] = 0;
    int code = Java_dev_termos_app_NativePty_waitFor(env, (jclass) 1, pid);
    printf("---- output (%d bytes) ----\n%s\n---- exit=%d ----\n", total, acc, code);
    Java_dev_termos_app_NativePty_closeFd(env, (jclass) 1, fd);

    int ok = 1;
    if (!strstr(acc, "MARKER_OK")) { printf("FAIL: no marker\n"); ok = 0; }
    if (!strstr(acc, "/dev/pts/")) { printf("FAIL: not a tty\n"); ok = 0; }
    if (!strstr(acc, "24 80")) { printf("FAIL: winsize wrong\n"); ok = 0; }
    if (code != 7) { printf("FAIL: exit code %d != 7\n", code); ok = 0; }
    printf(ok ? "PTY TEST PASS\n" : "PTY TEST FAIL\n");
    return ok ? 0 : 1;
}

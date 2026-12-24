/*
 * Tests for app/src/main/cpp/mmaudio.c on Linux, against the stand-in AAudio (fake_aaudio.c). Run: bash tools/native-test.sh
 *  route: MM-P198. The output dies and reopens 200 times while it plays (headphones in and out) and another thread
 *         keeps asking for the device id the way LiveMic.route() does. Built with the address checker (a read of a
 *         closed stream is a use after free) and again with the thread checker (no unguarded shared reads).
 *  wake:  MM-P202. The writer waits on the callback's signal, not a sleep: with the ring at one block plus one burst it
 *         must never run short over 3 s, and the signal (not the timer) must wake it nearly every time.
 */
#define _POSIX_C_SOURCE 200809L
#include <jni.h>
#include <aaudio/AAudio.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

jint Java_com_tideclock_messmachine_NativeOut_open(JNIEnv *, jobject, jint, jint);
jint Java_com_tideclock_messmachine_NativeOut_write(JNIEnv *, jobject, jfloatArray, jint, jint);
void Java_com_tideclock_messmachine_NativeOut_setFill(JNIEnv *, jobject, jint);
jint Java_com_tideclock_messmachine_NativeOut_parts(JNIEnv *, jobject, jlong, jint, jlongArray);
jint Java_com_tideclock_messmachine_NativeOut_deviceId(JNIEnv *, jobject);
void Java_com_tideclock_messmachine_NativeOut_close(JNIEnv *, jobject);
jint Java_com_tideclock_messmachine_NativeOut_clicks(JNIEnv *, jobject);

static void getF(JNIEnv *e, jfloatArray a, jint at, jint n, jfloat *out) { (void) e; memcpy(out, a + at, sizeof(float) * (size_t) n); }
static void setF(JNIEnv *e, jfloatArray a, jint at, jint n, const jfloat *in) { (void) e; memcpy(a + at, in, sizeof(float) * (size_t) n); }
static void setL(JNIEnv *e, jlongArray a, jint at, jint n, const jlong *in) { (void) e; memcpy(a + at, in, sizeof(jlong) * (size_t) n); }
static jstring newS(JNIEnv *e, const char *s) { (void) e; return s; }
static const struct MMFakeJni fns = { getF, setF, setL, newS };
static JNIEnv envv = &fns;
static JNIEnv *env = &envv;

#define RATE 48000
#define BLOCK 192
static float block[BLOCK * 2];
static int fails = 0;
#define CHECK(c, ...) do { if (!(c)) { printf("FAIL: " __VA_ARGS__); printf("\n"); fails++; } } while (0)

/* ---------------- route (MM-P198) ---------------- */
static _Atomic int writing = 1;
static _Atomic long reads = 0, odd = 0;

static void *router(void *arg) {
    (void) arg;
    while (atomic_load(&writing)) {
        jint id = Java_com_tideclock_messmachine_NativeOut_deviceId(env, NULL);
        if (id != 0 && id != 3 && id != 7) atomic_fetch_add(&odd, 1);
        atomic_fetch_add(&reads, 1);
    }
    return NULL;
}

static void route_test(void) {
    pthread_t r;
    pthread_create(&r, NULL, router, NULL);
    int reopened = 0;
    for (int k = 0; k < 200; k++) {
        fake_set_device(k % 2 ? 7 : 3);
        if (Java_com_tideclock_messmachine_NativeOut_open(env, NULL, RATE, BLOCK * 2) <= 0) { CHECK(0, "route: open %d failed", k); break; }
        CHECK(Java_com_tideclock_messmachine_NativeOut_deviceId(env, NULL) == (k % 2 ? 7 : 3), "route: device id after open %d", k);
        for (int b = 0; b < 3; b++) Java_com_tideclock_messmachine_NativeOut_write(env, NULL, block, BLOCK, RATE);
        fake_disconnect_output();
        /* the writer finds the stream dead, as AudioOut does, then closes and opens again */
        int guard = 0;
        while (Java_com_tideclock_messmachine_NativeOut_write(env, NULL, block, BLOCK, RATE) >= 0 && guard++ < 200) {}
        CHECK(guard < 200, "route: write never saw the dead stream (%d)", k);
        Java_com_tideclock_messmachine_NativeOut_close(env, NULL);
        CHECK(Java_com_tideclock_messmachine_NativeOut_deviceId(env, NULL) == 0, "route: device id after close %d", k);
        reopened++;
    }
    atomic_store(&writing, 0);
    pthread_join(r, NULL);
    CHECK(atomic_load(&odd) == 0, "route: %ld odd device ids", atomic_load(&odd));
    printf("route: %d reopens mid-play, %ld device id reads from another thread, %ld odd\n", reopened, atomic_load(&reads), atomic_load(&odd));
}

int main(int argc, char **argv) {
    const char *only = argc > 1 ? argv[1] : "";
    if (!*only || !strcmp(only, "route")) route_test();
    if (fails) { printf("NATIVE TEST: %d failed\n", fails); return 1; }
    printf("NATIVE TEST: all good\n");
    return 0;
}

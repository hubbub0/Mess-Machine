/*
 * Mess Machine's AAudio output (Nov 21, L4). The Java engine still makes the sound on its own thread; it writes
 * each block into a small ring here, and AAudio's callback (Android's fast, low-latency path, MMAP when the phone
 * has it) reads the ring. Nothing in the callback allocates, locks or calls into Java.
 *
 * One stream at a time. All counts are frames (one frame = two floats, left and right).
 */
#if !defined(_POSIX_C_SOURCE) && !defined(__ANDROID__)
#define _POSIX_C_SOURCE 200809L /* sem_timedwait and clock_gettime on Linux (tools/native-test.sh) */
#endif
#include <aaudio/AAudio.h>
#include <errno.h>
#include <jni.h>
#include <semaphore.h>
#include <stdatomic.h>
#include <stdint.h>
#include <string.h>
#include <time.h>

#define RING (1 << 14) /* 16384 frames, about 340 ms at 48 kHz: far more than ever used, so it never wraps over itself */

static AAudioStream *stream = NULL;
static float ring[RING * 2];
static _Atomic int64_t wpos = 0, rpos = 0;
static _Atomic int32_t target = 512;   /* how full the writer keeps the ring */
static _Atomic int32_t dry = 0;        /* callbacks that found the ring short: a click */
static _Atomic int32_t dead = 0;       /* the stream died (headphones out, device change): Java falls back and restarts */
static _Atomic int32_t primed = 0;     /* no clicks counted before the first full ring */
/*
 * MM-P198: the output's device id, kept when the stream opens and cleared before it closes. LiveMic.route() asks for it
 * from another thread while the writer may be closing the stream (headphones in or out), so it must never read the stream
 * itself: a close between the check and AAudioStream_getDeviceId was a use after free (a native crash).
 */
static _Atomic int32_t devId = 0;
/*
 * MM-P202: the callback wakes the writer the moment it frees room (as the iPhone's ring does), instead of the writer
 * sleeping and polling, so the ring can start at one engine block plus one burst. sem_post is safe on the audio thread
 * (no lock, no allocation) and only happens while the writer says it waits.
 */
static sem_t wake;
static int wakeReady = 0;
static _Atomic int32_t waiting = 0;
static _Atomic int64_t wokeBySignal = 0, wokeByTimer = 0;

static aaudio_data_callback_result_t onData(AAudioStream *s, void *user, void *data, int32_t n) {
    (void) s; (void) user;
    float *out = (float *) data;
    int64_t r = atomic_load_explicit(&rpos, memory_order_relaxed);
    int64_t w = atomic_load_explicit(&wpos, memory_order_acquire);
    int64_t have = w - r;
    int32_t take = have < n ? (int32_t) have : n;
    int32_t at = (int32_t) (r & (RING - 1));
    int32_t first = take < RING - at ? take : RING - at;
    memcpy(out, ring + at * 2, (size_t) first * 2 * sizeof(float));
    if (take > first) memcpy(out + first * 2, ring, (size_t) (take - first) * 2 * sizeof(float));
    if (take < n) {
        memset(out + take * 2, 0, (size_t) (n - take) * 2 * sizeof(float));
        if (atomic_load_explicit(&primed, memory_order_relaxed)) atomic_fetch_add(&dry, 1);
    }
    atomic_store_explicit(&rpos, r + take, memory_order_release);
    if (atomic_exchange_explicit(&waiting, 0, memory_order_acq_rel)) sem_post(&wake);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

static void onError(AAudioStream *s, void *user, aaudio_result_t err) {
    (void) s; (void) user; (void) err;
    atomic_store(&dead, 1);
    if (wakeReady) sem_post(&wake); /* a writer waiting on a dead stream finds out now, not at its timeout */
}

static AAudioStream *build(int32_t rate, aaudio_sharing_mode_t share) {
    AAudioStreamBuilder *b = NULL;
    if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return NULL;
    AAudioStreamBuilder_setDirection(b, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setPerformanceMode(b, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setSharingMode(b, share);
    AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_FLOAT);
    AAudioStreamBuilder_setChannelCount(b, 2);
    AAudioStreamBuilder_setSampleRate(b, rate);
    AAudioStreamBuilder_setDataCallback(b, onData, NULL);
    AAudioStreamBuilder_setErrorCallback(b, onError, NULL);
    AAudioStream *st = NULL;
    aaudio_result_t res = AAudioStreamBuilder_openStream(b, &st);
    AAudioStreamBuilder_delete(b);
    if (res != AAUDIO_OK) return NULL;
    /* the engine renders at its own rate: a stream at any other rate would play everything at the wrong pitch */
    if (AAudioStream_getSampleRate(st) != rate || AAudioStream_getChannelCount(st) != 2 || AAudioStream_getFormat(st) != AAUDIO_FORMAT_PCM_FLOAT) {
        AAudioStream_close(st);
        return NULL;
    }
    return st;
}

/* Open and start. Returns the stream's burst in frames, or a negative number when AAudio is not usable here. */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeOut_open(JNIEnv *env, jobject thiz, jint rate, jint fill) {
    (void) env; (void) thiz;
    if (stream) return -2;
    if (!wakeReady) wakeReady = sem_init(&wake, 0, 0) == 0;
    if (wakeReady) while (sem_trywait(&wake) == 0) {} /* old signals from the last stream */
    atomic_store(&waiting, 0); atomic_store(&wokeBySignal, 0); atomic_store(&wokeByTimer, 0);
    atomic_store(&wpos, 0); atomic_store(&rpos, 0); atomic_store(&dry, 0); atomic_store(&dead, 0); atomic_store(&primed, 0);
    atomic_store(&target, fill > 0 && fill < RING / 2 ? fill : 512);
    AAudioStream *st = build(rate, AAUDIO_SHARING_MODE_EXCLUSIVE);
    if (!st) st = build(rate, AAUDIO_SHARING_MODE_SHARED);
    if (!st) return -1;
    int32_t burst = AAudioStream_getFramesPerBurst(st);
    if (burst <= 0) burst = 192;
    /* MM-P202: one burst in AAudio's own buffer on the exclusive (MMAP) path, two when shared (the usual setting); the
       writer thread grows it a burst at a time when the device runs dry (NativeOut_setDeviceBuffer) */
    AAudioStream_setBufferSizeInFrames(st, AAudioStream_getSharingMode(st) == AAUDIO_SHARING_MODE_EXCLUSIVE ? burst : burst * 2);
    if (AAudioStream_requestStart(st) != AAUDIO_OK) { AAudioStream_close(st); return -1; }
    atomic_store(&devId, AAudioStream_getDeviceId(st));
    stream = st;
    return burst;
}

/*
 * Write one block, waiting while the ring holds its target. Returns frames written, or -1 when the stream died or
 * was closed (the Java side then goes back to the old path).
 */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeOut_write(JNIEnv *env, jobject thiz, jfloatArray buf, jint frames, jint rate) {
    (void) thiz;
    if (!stream) return -1;
    for (;;) {
        if (atomic_load(&dead)) return -1;
        int64_t have = atomic_load_explicit(&wpos, memory_order_relaxed) - atomic_load_explicit(&rpos, memory_order_acquire);
        int32_t t = atomic_load_explicit(&target, memory_order_relaxed);
        if (have + frames <= t) break;
        if (!atomic_load_explicit(&primed, memory_order_relaxed)) atomic_store(&primed, 1);
        int64_t extra = have + frames - t;
        int64_t ns = extra * 1000000000LL / (rate > 0 ? rate : 48000);
        if (!wakeReady) {
            /* no semaphore: sleep about the time the extra takes to play, at least half a millisecond (the old way) */
            if (ns < 500000) ns = 500000;
            if (ns > 20000000) ns = 20000000;
            struct timespec ts = { 0, (long) ns };
            nanosleep(&ts, NULL);
            continue;
        }
        /* MM-P202: wait for the callback's signal. The timeout (the time the extra takes to play, plus 2 ms) is only a
           backstop for a stream that stopped calling back without an error */
        atomic_store_explicit(&waiting, 1, memory_order_seq_cst);
        /* look again after saying we wait: room freed in between would otherwise be missed until the timeout */
        int64_t have2 = atomic_load_explicit(&wpos, memory_order_relaxed) - atomic_load_explicit(&rpos, memory_order_seq_cst);
        if (have2 + frames <= t || atomic_load(&dead)) { atomic_store(&waiting, 0); continue; }
        ns += 2000000;
        if (ns > 25000000) ns = 25000000;
        struct timespec until;
        clock_gettime(CLOCK_REALTIME, &until);
        until.tv_nsec += (long) ns;
        while (until.tv_nsec >= 1000000000L) { until.tv_nsec -= 1000000000L; until.tv_sec++; }
        int rc;
        while ((rc = sem_timedwait(&wake, &until)) == -1 && errno == EINTR) {}
        if (rc == 0) atomic_fetch_add_explicit(&wokeBySignal, 1, memory_order_relaxed);
        else { atomic_store(&waiting, 0); atomic_fetch_add_explicit(&wokeByTimer, 1, memory_order_relaxed); }
    }
    int64_t w = atomic_load_explicit(&wpos, memory_order_relaxed);
    int32_t at = (int32_t) (w & (RING - 1));
    int32_t first = frames < RING - at ? frames : RING - at;
    (*env)->GetFloatArrayRegion(env, buf, 0, first * 2, ring + at * 2);
    if (frames > first) (*env)->GetFloatArrayRegion(env, buf, first * 2, (frames - first) * 2, ring);
    atomic_store_explicit(&wpos, w + frames, memory_order_release);
    return frames;
}

JNIEXPORT void JNICALL Java_com_tideclock_messmachine_NativeOut_setFill(JNIEnv *env, jobject thiz, jint fill) {
    (void) env; (void) thiz;
    if (fill > 0 && fill < RING / 2) atomic_store(&target, fill);
}

/* MM-P202: AAudio's own buffer, in frames (the writer thread grows it on the device's underruns). Returns what it took. */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeOut_setDeviceBuffer(JNIEnv *env, jobject thiz, jint frames) {
    (void) env; (void) thiz;
    if (!stream) return -1;
    int32_t got = AAudioStream_setBufferSizeInFrames(stream, frames);
    return got > 0 ? got : AAudioStream_getBufferSizeInFrames(stream);
}

/* Clicks so far: the ring running short plus the device's own underruns. */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeOut_clicks(JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    int32_t x = stream ? AAudioStream_getXRunCount(stream) : 0;
    return atomic_load(&dry) + (x > 0 ? x : 0);
}

/*
 * Frames between the newest one written and the one leaving the speaker right now, from AAudio's timestamp;
 * -1 when it has none yet. now is System.nanoTime() (the same clock).
 */
JNIEXPORT jlong JNICALL Java_com_tideclock_messmachine_NativeOut_behind(JNIEnv *env, jobject thiz, jlong now, jint rate) {
    (void) env; (void) thiz;
    if (!stream) return -1;
    int64_t pos = 0, t = 0;
    if (AAudioStream_getTimestamp(stream, CLOCK_MONOTONIC, &pos, &t) != AAUDIO_OK || pos <= 0) return -1;
    int64_t played = pos + (now - t) * (int64_t) rate / 1000000000LL;
    return atomic_load(&wpos) - played;
}

/*
 * MM-P147: where the output delay goes, all in frames, from AAudio's own counters and timestamp. out gets:
 *  0 the app's ring (written by the engine, not yet taken by the callback)
 *  1 AAudio's buffer (taken by the callback, not yet read by the device)
 *  2 the phone's own part (read by the device, not yet out of the speaker, from the timestamp; -1 with no timestamp)
 *  3 AAudio's buffer size, 4 its capacity, 5 its burst, 6 underruns (xruns), 7 1 when exclusive (MMAP),
 *  8 1 when low latency, 9 the device id; MM-P202: 10 the ring's own short reads (clicks the writer caused), 11 times
 *  the writer was woken by the callback, 12 times by its backstop timer.
 * Returns 0, or -1 when closed. now is System.nanoTime() (the same clock as the timestamp). arr holds 13.
 */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeOut_parts(JNIEnv *env, jobject thiz, jlong now, jint rate, jlongArray arr) {
    (void) thiz;
    if (!stream) return -1;
    jlong o[13];
    int64_t w = atomic_load(&wpos), r = atomic_load(&rpos);
    int64_t written = AAudioStream_getFramesWritten(stream), read = AAudioStream_getFramesRead(stream);
    o[0] = w - r;
    o[1] = written - read;
    int64_t pos = 0, t = 0;
    if (AAudioStream_getTimestamp(stream, CLOCK_MONOTONIC, &pos, &t) == AAUDIO_OK && pos > 0) {
        int64_t played = pos + (now - t) * (int64_t) rate / 1000000000LL;
        o[2] = read - played;
    } else o[2] = -1;
    o[3] = AAudioStream_getBufferSizeInFrames(stream);
    o[4] = AAudioStream_getBufferCapacityInFrames(stream);
    o[5] = AAudioStream_getFramesPerBurst(stream);
    o[6] = AAudioStream_getXRunCount(stream);
    o[7] = AAudioStream_getSharingMode(stream) == AAUDIO_SHARING_MODE_EXCLUSIVE;
    o[8] = AAudioStream_getPerformanceMode(stream) == AAUDIO_PERFORMANCE_MODE_LOW_LATENCY;
    o[9] = atomic_load(&devId);
    o[10] = atomic_load(&dry);
    o[11] = atomic_load(&wokeBySignal);
    o[12] = atomic_load(&wokeByTimer);
    (*env)->SetLongArrayRegion(env, arr, 0, 13, o);
    return 0;
}

/* "exclusive" (MMAP, the fastest), "shared", or "" when closed. */
JNIEXPORT jstring JNICALL Java_com_tideclock_messmachine_NativeOut_mode(JNIEnv *env, jobject thiz) {
    (void) thiz;
    const char *m = "";
    if (stream) {
        int fast = AAudioStream_getPerformanceMode(stream) == AAUDIO_PERFORMANCE_MODE_LOW_LATENCY;
        int ex = AAudioStream_getSharingMode(stream) == AAUDIO_SHARING_MODE_EXCLUSIVE;
        m = ex ? (fast ? "exclusive, low latency" : "exclusive") : (fast ? "shared, low latency" : "shared, slower path");
    }
    return (*env)->NewStringUTF(env, m);
}

JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeOut_deviceBuffer(JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    return stream ? AAudioStream_getBufferSizeInFrames(stream) : 0;
}

JNIEXPORT void JNICALL Java_com_tideclock_messmachine_NativeOut_close(JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    if (!stream) return;
    atomic_store(&devId, 0); /* MM-P198: before the close, so nobody reads a closing stream's id */
    AAudioStream *st = stream;
    stream = NULL;
    AAudioStream_requestStop(st);
    AAudioStream_close(st);
}

/*
 * The output's device, so the app can tell wired headphones from Bluetooth or the speaker (MM-P119); 0 when closed.
 * MM-P198: any thread may ask; it reads only the id kept at open, never the stream.
 */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeOut_deviceId(JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    return atomic_load(&devId);
}

/*
 * MM-P119: the live mic. An AAudio input stream (low latency, MMAP when the phone has it) whose callback writes mono
 * samples into a ring. The engine's writer thread reads the ring right before it renders each block, so a sample waits
 * at most one block between the mic and the speaker. Nothing in the callback allocates, locks or calls into Java.
 */
#define IRING (1 << 15) /* 32768 samples, about 680 ms at 48 kHz */
#define IBEHIND (IRING - 4096) /* a reader this far behind may be reading slots the writer is filling: it jumps */

static AAudioStream *istream = NULL;
static float iring[IRING];
static _Atomic int64_t iw = 0, ir = 0;
static _Atomic int32_t idead = 0;
static int32_t ichannels = 1;

static aaudio_data_callback_result_t onInput(AAudioStream *s, void *user, void *data, int32_t n) {
    (void) s; (void) user;
    const float *in = (const float *) data;
    int64_t w = atomic_load_explicit(&iw, memory_order_relaxed);
    /* only the reader moves ir: when it has fallen a whole ring behind (live play off but the stream still open), the
       oldest samples are simply written over, and the reader jumps forward itself (NativeIn_read) */
    for (int32_t i = 0; i < n; i++) {
        float v;
        if (ichannels == 1) v = in[i];
        else { float sum = 0; for (int32_t c = 0; c < ichannels; c++) sum += in[i * ichannels + c]; v = sum / (float) ichannels; }
        iring[(w + i) & (IRING - 1)] = v;
    }
    atomic_store_explicit(&iw, w + n, memory_order_release);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

static void onInputError(AAudioStream *s, void *user, aaudio_result_t err) {
    (void) s; (void) user; (void) err;
    atomic_store(&idead, 1);
}

static AAudioStream *buildIn(int32_t rate, aaudio_sharing_mode_t share) {
    AAudioStreamBuilder *b = NULL;
    if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return NULL;
    AAudioStreamBuilder_setDirection(b, AAUDIO_DIRECTION_INPUT);
    AAudioStreamBuilder_setPerformanceMode(b, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setSharingMode(b, share);
    AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_FLOAT);
    AAudioStreamBuilder_setChannelCount(b, 1);
    AAudioStreamBuilder_setSampleRate(b, rate);
    /* Android 10 and up: the preset made for singing into headphones (no noise suppression, lowest delay) */
#if defined(__ANDROID__) /* tools/native-test.sh builds this file on Linux against a stand-in AAudio */
    if (__builtin_available(android 29, *)) AAudioStreamBuilder_setInputPreset(b, AAUDIO_INPUT_PRESET_VOICE_PERFORMANCE);
#endif
    AAudioStreamBuilder_setDataCallback(b, onInput, NULL);
    AAudioStreamBuilder_setErrorCallback(b, onInputError, NULL);
    AAudioStream *st = NULL;
    aaudio_result_t res = AAudioStreamBuilder_openStream(b, &st);
    AAudioStreamBuilder_delete(b);
    if (res != AAUDIO_OK) return NULL;
    int32_t ch = AAudioStream_getChannelCount(st);
    if (AAudioStream_getSampleRate(st) != rate || AAudioStream_getFormat(st) != AAUDIO_FORMAT_PCM_FLOAT || ch < 1 || ch > 8) {
        AAudioStream_close(st);
        return NULL;
    }
    ichannels = ch;
    return st;
}

/* Open and start the mic at the engine's rate. Returns its burst in frames, or a negative number when it would not open. */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeIn_open(JNIEnv *env, jobject thiz, jint rate) {
    (void) env; (void) thiz;
    if (istream) return -2;
    atomic_store(&iw, 0); atomic_store(&ir, 0); atomic_store(&idead, 0);
    AAudioStream *st = buildIn(rate, AAUDIO_SHARING_MODE_EXCLUSIVE);
    if (!st) st = buildIn(rate, AAUDIO_SHARING_MODE_SHARED);
    if (!st) return -1;
    int32_t burst = AAudioStream_getFramesPerBurst(st);
    if (burst <= 0) burst = 192;
    if (AAudioStream_requestStart(st) != AAUDIO_OK) { AAudioStream_close(st); return -1; }
    istream = st;
    return burst;
}

/* Copy up to frames waiting samples into buf (the writer thread, before each block). Returns how many; -1 when closed or dead. */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeIn_read(JNIEnv *env, jobject thiz, jfloatArray buf, jint frames) {
    (void) thiz;
    if (!istream || atomic_load(&idead)) return -1;
    int64_t r = atomic_load_explicit(&ir, memory_order_relaxed);
    int64_t w = atomic_load_explicit(&iw, memory_order_acquire);
    int64_t have = w - r;
    /* written over while nobody read: jump to the newest half ring (the writer is filling the slots just behind it) */
    if (have > IBEHIND) { r = w - IRING / 2; have = IRING / 2; }
    int32_t take = have < frames ? (int32_t) have : frames;
    if (take <= 0) return 0;
    int32_t at = (int32_t) (r & (IRING - 1));
    int32_t first = take < IRING - at ? take : IRING - at;
    (*env)->SetFloatArrayRegion(env, buf, 0, first, iring + at);
    if (take > first) (*env)->SetFloatArrayRegion(env, buf, first, take - first, iring);
    atomic_store_explicit(&ir, r + take, memory_order_release);
    return take;
}

/* Samples waiting in the ring. */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeIn_waiting(JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    if (!istream) return 0;
    int64_t have = atomic_load(&iw) - atomic_load(&ir);
    if (have > IBEHIND) have = IRING / 2; /* read jumps to the newest half ring */
    return have > 0 ? (jint) have : 0;
}

/* Drop waiting samples (the mic ran ahead of the speaker). */
JNIEXPORT void JNICALL Java_com_tideclock_messmachine_NativeIn_skip(JNIEnv *env, jobject thiz, jint frames) {
    (void) env; (void) thiz;
    int64_t r = atomic_load(&ir), w = atomic_load(&iw);
    if (w - r > IBEHIND) r = w - IRING / 2;
    int64_t to = r + frames; if (to > w) to = w;
    atomic_store(&ir, to);
}

/*
 * How long ago the newest sample in the ring reached the mic, in nanoseconds, from AAudio's own timestamp of the input
 * (the frame it names was captured at the time it names). now is System.nanoTime(). -1 when there is no timestamp yet.
 */
JNIEXPORT jlong JNICALL Java_com_tideclock_messmachine_NativeIn_age(JNIEnv *env, jobject thiz, jlong now, jint rate) {
    (void) env; (void) thiz;
    if (!istream) return -1;
    int64_t pos = 0, t = 0;
    if (AAudioStream_getTimestamp(istream, CLOCK_MONOTONIC, &pos, &t) != AAUDIO_OK || pos <= 0) return -1;
    int64_t newest = atomic_load(&iw) - 1;
    int64_t captured = t + (newest - pos) * 1000000000LL / (rate > 0 ? rate : 48000);
    return now - captured;
}

/* "exclusive, low latency" and so on, like the output; "" when closed. */
JNIEXPORT jstring JNICALL Java_com_tideclock_messmachine_NativeIn_mode(JNIEnv *env, jobject thiz) {
    (void) thiz;
    const char *m = "";
    if (istream) {
        int fast = AAudioStream_getPerformanceMode(istream) == AAUDIO_PERFORMANCE_MODE_LOW_LATENCY;
        int ex = AAudioStream_getSharingMode(istream) == AAUDIO_SHARING_MODE_EXCLUSIVE;
        m = ex ? (fast ? "exclusive, low latency" : "exclusive") : (fast ? "shared, low latency" : "shared, slower path");
    }
    return (*env)->NewStringUTF(env, m);
}

/* The mic's own overruns (samples it lost) plus 1000 if the stream died. */
JNIEXPORT jint JNICALL Java_com_tideclock_messmachine_NativeIn_trouble(JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    if (!istream) return 0;
    int32_t x = AAudioStream_getXRunCount(istream);
    return (x > 0 ? x : 0) + (atomic_load(&idead) ? 1000 : 0);
}

JNIEXPORT void JNICALL Java_com_tideclock_messmachine_NativeIn_close(JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    if (!istream) return;
    AAudioStream_requestStop(istream);
    AAudioStream_close(istream);
    istream = NULL;
}

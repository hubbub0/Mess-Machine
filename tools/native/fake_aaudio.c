/*
 * A stand-in for Android's AAudio, enough to run app/src/main/cpp/mmaudio.c on Linux (tools/native-test.sh). Each
 * stream runs its data callback on its own thread every burst, on a real clock, like the phone's audio thread does; an
 * error callback can be fired from that thread (a device change). close frees the stream, so a reader that touches a
 * closed stream is a use after free the address checker catches.
 */
#define _POSIX_C_SOURCE 200809L
#include "aaudio/AAudio.h"
#include <pthread.h>
#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

struct AAudioStreamBuilderStruct {
    aaudio_direction_t dir; aaudio_sharing_mode_t share; int32_t rate, ch;
    AAudioStream_dataCallback data; AAudioStream_errorCallback err; void *user;
};
struct AAudioStreamStruct {
    struct AAudioStreamBuilderStruct b;
    pthread_t th; int started;
    _Atomic int run, kill;
    int32_t burst, bufSize, devId;
    _Atomic int64_t callbacks;
    float scratch[4096 * 8];
};

static _Atomic int32_t nextDev = 3;
static _Atomic int exclusiveOk = 1;
static pthread_mutex_t outLock = PTHREAD_MUTEX_INITIALIZER;
static AAudioStream *outNow = NULL;

void fake_set_device(int32_t id) { atomic_store(&nextDev, id); }
void fake_set_exclusive(int ok) { atomic_store(&exclusiveOk, ok); }
void fake_disconnect_output(void) {
    pthread_mutex_lock(&outLock);
    if (outNow) atomic_store(&outNow->kill, 1);
    pthread_mutex_unlock(&outLock);
}
int fake_output_alive(void) {
    pthread_mutex_lock(&outLock);
    int a = outNow && !atomic_load(&outNow->kill);
    pthread_mutex_unlock(&outLock);
    return a;
}

aaudio_result_t AAudio_createStreamBuilder(AAudioStreamBuilder **b) { *b = calloc(1, sizeof **b); (*b)->share = AAUDIO_SHARING_MODE_SHARED; return AAUDIO_OK; }
void AAudioStreamBuilder_setDirection(AAudioStreamBuilder *b, aaudio_direction_t d) { b->dir = d; }
void AAudioStreamBuilder_setPerformanceMode(AAudioStreamBuilder *b, aaudio_performance_mode_t m) { (void) b; (void) m; }
void AAudioStreamBuilder_setSharingMode(AAudioStreamBuilder *b, aaudio_sharing_mode_t m) { b->share = m; }
void AAudioStreamBuilder_setFormat(AAudioStreamBuilder *b, aaudio_format_t f) { (void) b; (void) f; }
void AAudioStreamBuilder_setChannelCount(AAudioStreamBuilder *b, int32_t c) { b->ch = c; }
void AAudioStreamBuilder_setSampleRate(AAudioStreamBuilder *b, int32_t r) { b->rate = r; }
void AAudioStreamBuilder_setDataCallback(AAudioStreamBuilder *b, AAudioStream_dataCallback cb, void *user) { b->data = cb; b->user = user; }
void AAudioStreamBuilder_setErrorCallback(AAudioStreamBuilder *b, AAudioStream_errorCallback cb, void *user) { b->err = cb; (void) user; }
void AAudioStreamBuilder_setInputPreset(AAudioStreamBuilder *b, aaudio_input_preset_t p) { (void) b; (void) p; }
aaudio_result_t AAudioStreamBuilder_delete(AAudioStreamBuilder *b) { free(b); return AAUDIO_OK; }

aaudio_result_t AAudioStreamBuilder_openStream(AAudioStreamBuilder *b, AAudioStream **s) {
    if (b->share == AAUDIO_SHARING_MODE_EXCLUSIVE && !atomic_load(&exclusiveOk)) return -896;
    AAudioStream *st = calloc(1, sizeof *st);
    st->b = *b;
    st->burst = 192;
    st->bufSize = 192 * 2;
    st->devId = atomic_load(&nextDev);
    *s = st;
    return AAUDIO_OK;
}

static void *loop(void *arg) {
    AAudioStream *st = arg;
    struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t);
    int64_t period = (int64_t) st->burst * 1000000000LL / st->b.rate;
    int erred = 0;
    while (atomic_load(&st->run)) {
        t.tv_nsec += period;
        while (t.tv_nsec >= 1000000000L) { t.tv_nsec -= 1000000000L; t.tv_sec++; }
        clock_nanosleep(CLOCK_MONOTONIC, TIMER_ABSTIME, &t, NULL);
        if (atomic_load(&st->kill)) {
            if (!erred && st->b.err) st->b.err(st, st->b.user, AAUDIO_ERROR_DISCONNECTED);
            erred = 1;
            continue;
        }
        if (st->b.dir == AAUDIO_DIRECTION_INPUT) memset(st->scratch, 0, sizeof(float) * (size_t) (st->burst * st->b.ch));
        st->b.data(st, st->b.user, st->scratch, st->burst);
        atomic_fetch_add(&st->callbacks, 1);
    }
    return NULL;
}

aaudio_result_t AAudioStream_requestStart(AAudioStream *s) {
    atomic_store(&s->run, 1);
    pthread_create(&s->th, NULL, loop, s);
    s->started = 1;
    if (s->b.dir == AAUDIO_DIRECTION_OUTPUT) { pthread_mutex_lock(&outLock); outNow = s; pthread_mutex_unlock(&outLock); }
    return AAUDIO_OK;
}
aaudio_result_t AAudioStream_requestStop(AAudioStream *s) {
    atomic_store(&s->run, 0);
    if (s->started) { pthread_join(s->th, NULL); s->started = 0; }
    return AAUDIO_OK;
}
aaudio_result_t AAudioStream_close(AAudioStream *s) {
    AAudioStream_requestStop(s);
    pthread_mutex_lock(&outLock); if (outNow == s) outNow = NULL; pthread_mutex_unlock(&outLock);
    memset(s, 0x5a, sizeof *s);
    free(s);
    return AAUDIO_OK;
}
int32_t AAudioStream_getSampleRate(AAudioStream *s) { return s->b.rate; }
int32_t AAudioStream_getChannelCount(AAudioStream *s) { return s->b.ch; }
aaudio_format_t AAudioStream_getFormat(AAudioStream *s) { (void) s; return AAUDIO_FORMAT_PCM_FLOAT; }
int32_t AAudioStream_getFramesPerBurst(AAudioStream *s) { return s->burst; }
aaudio_result_t AAudioStream_setBufferSizeInFrames(AAudioStream *s, int32_t n) {
    if (n < s->burst) n = s->burst;
    if (n > s->burst * 8) n = s->burst * 8;
    s->bufSize = n;
    return n;
}
int32_t AAudioStream_getBufferSizeInFrames(AAudioStream *s) { return s->bufSize; }
int32_t AAudioStream_getBufferCapacityInFrames(AAudioStream *s) { return s->burst * 8; }
int32_t AAudioStream_getXRunCount(AAudioStream *s) { (void) s; return 0; }
aaudio_result_t AAudioStream_getTimestamp(AAudioStream *s, int32_t clockid, int64_t *pos, int64_t *nanos) {
    (void) clockid;
    int64_t read = atomic_load(&s->callbacks) * s->burst - s->bufSize;
    if (read <= 0) return -1;
    struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t);
    *pos = read - s->burst * 2; /* the phone's own part: two bursts */
    *nanos = (int64_t) t.tv_sec * 1000000000LL + t.tv_nsec;
    return AAUDIO_OK;
}
int64_t AAudioStream_getFramesWritten(AAudioStream *s) { return atomic_load(&s->callbacks) * s->burst; }
int64_t AAudioStream_getFramesRead(AAudioStream *s) { int64_t r = atomic_load(&s->callbacks) * s->burst - s->bufSize; return r > 0 ? r : 0; }
aaudio_sharing_mode_t AAudioStream_getSharingMode(AAudioStream *s) { return s->b.share; }
aaudio_performance_mode_t AAudioStream_getPerformanceMode(AAudioStream *s) { (void) s; return AAUDIO_PERFORMANCE_MODE_LOW_LATENCY; }
int32_t AAudioStream_getDeviceId(AAudioStream *s) { return s->devId; }

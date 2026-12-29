/* gpu_hitag_bench.c - standalone on-device bench of the OpenCL Hitag2 48-bit crack.
 * The GpuHitag2 JNI entry points ignore (JNIEnv*,jobject), so we dlopen libvalkyriegpu.so
 * and call them directly with NULLs. Measures: GPU availability (incl. kernel build),
 * on-device self-test, and the full 8-pass layer-0 scan time for a real test vector --
 * the GPU counterpart of fiat_bench's CPU h2_run. NOT built into any .so.
 *   aarch64-linux-android21-clang -O3 -I. -o gpu_hitag_bench gpu_hitag_bench.c -ldl
 *   adb push gpu_hitag_bench libvalkyriegpu.so /data/local/tmp
 *   adb shell "cd /data/local/tmp && LD_LIBRARY_PATH=/data/local/tmp ./gpu_hitag_bench" */
#define _GNU_SOURCE
#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#include <time.h>
#include <dlfcn.h>
#include "fiat_bridge.h"

static double now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000.0 + ts.tv_nsec / 1e6;
}

typedef int  (*fn2i)(void*, void*);
typedef int  (*fn_prep)(void*, void*, int);
typedef int  (*fn_scan)(void*, void*, int, int, int);
typedef void (*fn_rel)(void*, void*);

int main(int argc, char** argv) {
    setvbuf(stdout, NULL, _IONBF, 0);
    fprintf(stderr, "[bc] start\n");
    const char* lib = (argc > 1) ? argv[1] : "libvalkyriegpu.so";
    const int CHUNK = (argc > 2) ? atoi(argv[2]) : 8192;   // matches GpuHitag2.CHUNK
    void* h = dlopen(lib, RTLD_NOW);
    if(!h) { printf("dlopen(%s) FAIL: %s\n", lib, dlerror()); return 2; }
#define SYM(v, T, n) T v = (T)dlsym(h, n); if(!v) { printf("dlsym %s FAIL\n", n); return 3; }
    SYM(avail, fn2i,    "Java_com_valkyrie_companion_GpuHitag2_nativeHitagAvailable")
    SYM(self,  fn2i,    "Java_com_valkyrie_companion_GpuHitag2_nativeHitagSelfTest")
    SYM(prep,  fn_prep, "Java_com_valkyrie_companion_GpuHitag2_nativeHitagPrepare")
    SYM(scan,  fn_scan, "Java_com_valkyrie_companion_GpuHitag2_nativeHitagScanChunk")
    SYM(rel,   fn_rel,  "Java_com_valkyrie_companion_GpuHitag2_nativeHitagRelease")

    fprintf(stderr, "[bc] syms resolved; calling avail\n");
    double t = now_ms();
    int a = avail(0, 0);
    fprintf(stderr, "[bc] avail returned %d\n", a);
    printf("nativeHitagAvailable = %d  (%.1f ms, incl. OpenCL init + kernel build)\n", a, now_ms() - t);
    if(a != 0) { printf("GPU UNAVAILABLE on this device -> app would use CPU.\n"); return 1; }

    t = now_ms();
    int s = self(0, 0);
    printf("nativeHitagSelfTest  = %d (%s)  (%.1f ms)\n", s, s == 0 ? "PASS" : "FAIL", now_ms() - t);
    if(s != 0) { printf("self-test FAILED -> app would distrust GPU and use CPU.\n"); rel(0, 0); return 1; }

    /* Same vector as fiat_bench: ks0 = first frame's 32-bit hop. */
    const uint32_t uid = 0x468F5D25u;
    const uint8_t key6[6] = {0x12, 0x34, 0x56, 0x78, 0x9A, 0xBC};
    int ks = (int)fb_output(fb_state_after_init(uid, 1, 0x053, key6, 0));
    printf("ks0 = %08X  (CHUNK=%d)\n", (uint32_t)ks, CHUNK);

    t = now_ms();
    int n = prep(0, 0, ks);
    printf("Prepare -> %d layer-0 candidates  (%.1f ms, host-side)\n", n, now_ms() - t);
    if(n <= 0) { rel(0, 0); return (n == 0) ? 1 : 3; }

    t = now_ms();
    int lastcnt = 0;
    for(int pass = 0; pass < 8; pass++) {
        for(int start = 0; start < n; start += CHUNK) {
            int count = (n - start < CHUNK) ? (n - start) : CHUNK;
            int c = scan(0, 0, pass, start, count);
            if(c < 0) { printf("ScanChunk ERR pass=%d start=%d\n", pass, start); rel(0, 0); return 3; }
            lastcnt = c;
        }
    }
    double tc = now_ms() - t;
    printf("GPU 8-pass scan = %.1f ms (%.2f s)   survivor_states=%d\n", tc, tc / 1000.0, lastcnt);
    rel(0, 0);
    return 0;
}

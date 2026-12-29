/* psa_bench.c - on-device throughput bench: scalar vs NEON 4-wide TEA cores.
 * NOT built into the .so. Cross-compile with the NDK and run on the phone:
 *   aarch64-linux-android21-clang -O3 -fno-strict-aliasing -o psa_bench psa_bench.c
 *   adb push psa_bench /data/local/tmp && adb shell /data/local/tmp/psa_bench
 * #includes psa_seed.c to reach psa_tea_dec/tea_enc_s and the x4 cores. */
#define _GNU_SOURCE
#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#include <time.h>
#include <sched.h>
#include "psa_seed.c"

static double now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000.0 + ts.tv_nsec / 1e6;
}
static void pin(int cpu) {
    cpu_set_t s;
    CPU_ZERO(&s);
    CPU_SET(cpu, &s);
    sched_setaffinity(0, sizeof(s), &s);
}

int main(int argc, char** argv) {
    long N = (argc > 1) ? atol(argv[1]) : 4000000; /* candidates per path */
    int cpu = (argc > 2) ? atoi(argv[2]) : 4;       /* big A57 core on msm8992 */
    pin(cpu);
    const uint32_t w0 = 0x12345678u, w1 = 0x9ABCDEF0u;
    PsaSched sched;
    tea_build(BF1K, &sched);
    volatile uint32_t sink = 0;
    double t;

    printf("== PSA TEA throughput (pinned cpu%d, N=%ld/path) ==\n", cpu, N);

    /* BF2 scalar */
    t = now_ms();
    for(long i = 0; i < N; i++) {
        uint32_t c = (uint32_t)(i * 2654435761u);
        uint32_t key[4] = {BF2K[0] ^ c, BF2K[1] ^ c, BF2K[2] ^ c, BF2K[3] ^ c};
        uint32_t a = w0, b = w1;
        psa_tea_dec(&a, &b, key);
        sink ^= a;
    }
    double bf2s = now_ms() - t;

    /* BF2 NEON 4-wide */
    t = now_ms();
    for(long i = 0; i < N; i += 4) {
        uint32_t base = (uint32_t)(i * 2654435761u);
        uint32_t c[4] = {base, base + 1, base + 2, base + 3};
        uint32_t d0[4], d1[4];
        psa_bf2_decrypt_x4(w0, w1, c, d0, d1);
        sink ^= d0[0];
    }
    double bf2v = now_ms() - t;

    /* BF1 scalar (two schedule encrypts + decrypt) */
    t = now_ms();
    for(long i = 0; i < N; i++) {
        uint32_t c = (uint32_t)(i * 2654435761u);
        uint32_t wk2 = BF1_U4, wk3 = c;
        tea_enc_s(&wk2, &wk3, &sched);
        uint32_t wk0 = (c << 8) | 0x0E, wk1 = BF1_U5;
        tea_enc_s(&wk0, &wk1, &sched);
        uint32_t key[4] = {wk0, wk1, wk2, wk3};
        uint32_t a = w0, b = w1;
        psa_tea_dec(&a, &b, key);
        sink ^= a;
    }
    double bf1s = now_ms() - t;

    /* BF1 NEON 4-wide */
    t = now_ms();
    for(long i = 0; i < N; i += 4) {
        uint32_t base = (uint32_t)(i * 2654435761u);
        uint32_t c[4] = {base, base + 1, base + 2, base + 3};
        uint32_t d0[4], d1[4];
        psa_bf1_decrypt_x4(w0, w1, c, &sched, d0, d1);
        sink ^= d0[0];
    }
    double bf1v = now_ms() - t;

    printf("BF2 scalar : %8.1f ms  %6.2f Mcand/s\n", bf2s, N / (bf2s * 1000.0));
    printf("BF2 x4     : %8.1f ms  %6.2f Mcand/s  (%.2fx)\n", bf2v, N / (bf2v * 1000.0), bf2s / bf2v);
    printf("BF1 scalar : %8.1f ms  %6.2f Mcand/s\n", bf1s, N / (bf1s * 1000.0));
    printf("BF1 x4     : %8.1f ms  %6.2f Mcand/s  (%.2fx)\n", bf1v, N / (bf1v * 1000.0), bf1s / bf1v);
    printf("(sink=%08X)\n", sink);
    return 0;
}

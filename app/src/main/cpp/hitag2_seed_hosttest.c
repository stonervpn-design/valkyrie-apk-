/* hitag2_seed_hosttest.c - host correctness + benchmark harness for the
 * Renault V1 "classic Hitag2 + 4-byte SEED" recovery (hitag2_seed.c).
 *
 * Build (WSL gcc):
 *   gcc -O3 -pthread -o hitag2_seed_hosttest hitag2_seed_hosttest.c hitag2_seed.c
 * Run:
 *   ./hitag2_seed_hosttest
 *
 * Two jobs:
 *   (1) KAT  - forge K frames from known (serial,cnt,btn,seed), recover each,
 *              and assert the recovered IV re-forges a byte-identical frame.
 *              This is the behaviour oracle: it must stay green across the
 *              threading + packed-cipher rewrites.
 *   (2) BENCH - time a guaranteed full 2^18 scan (a forced miss) so the number
 *               has no early-exit variance; this is the worst case the speedups
 *               target. Also reports an average over random hits.
 */
#include "hitag2_seed.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <time.h>

static uint64_t rng_state = 0x243F6A8885A308D3ULL; /* fixed seed => reproducible */
static uint32_t xr(void) {
    rng_state ^= rng_state << 13;
    rng_state ^= rng_state >> 7;
    rng_state ^= rng_state << 17;
    return (uint32_t)(rng_state >> 11);
}

static double now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000.0 + ts.tv_nsec / 1e6;
}

/* ---- (1) Known-answer correctness -------------------------------------- */
static int kat(int K) {
    int fails = 0;
    for(int i = 0; i < K; i++) {
        uint32_t serial = xr();
        uint32_t cnt = xr() & 0xFFFFFU;  /* 20-bit counter field */
        uint8_t btn = (uint8_t)(xr() & 0x0F);
        uint32_t seed = xr(); /* full 32-bit seed; only the low 18 are brute-searched */

        uint8_t frame[11], iv_ref[4];
        hitag2_seed_encrypt_frame(serial, cnt, btn, seed, frame, iv_ref);

        uint8_t iv_rec[4];
        if(!hitag2_seed_recover(frame, iv_rec)) {
            printf("  KAT #%d MISS (serial=%08X cnt=%05X btn=%X seed=%08X)\n",
                   i, serial, cnt, btn, seed);
            fails++;
            continue;
        }
        /* robust check: recovered IV must re-forge the identical frame (handles
         * the case where a different-but-equivalent IV yields the same hop). */
        const uint8_t serial_be[4] = {
            (uint8_t)(serial >> 24), (uint8_t)(serial >> 16),
            (uint8_t)(serial >> 8), (uint8_t)serial};
        uint8_t frame2[11];
        hitag2_seed_encrypt_from_iv(serial_be, iv_rec, frame2);
        if(memcmp(frame, frame2, 11) != 0) {
            printf("  KAT #%d MISMATCH: recovered IV re-forges a different frame\n", i);
            fails++;
        }
    }
    printf("[KAT] %d vectors, %d failures -> %s\n", K, fails, fails ? "FAIL" : "PASS");
    return fails;
}

/* ---- (2) Benchmark ------------------------------------------------------ */
static void bench_fullscan(int iters) {
    /* A random frame essentially never matches a 32-bit hop within 2^18
     * candidates, so recovery scans the whole space: a clean worst-case timer. */
    double t0 = now_ms();
    int hits = 0;
    for(int i = 0; i < iters; i++) {
        uint8_t frame[11];
        for(int j = 0; j < 11; j++) frame[j] = (uint8_t)xr();
        uint8_t iv[4];
        if(hitag2_seed_recover(frame, iv)) hits++;
    }
    double dt = now_ms() - t0;
    double per = dt / iters;
    double cps = (double)HITAG2_SEED_BF_CANDIDATES / (per / 1000.0);
    printf("[BENCH full-scan] %d iters, %.1f ms total, %.3f ms/scan, %.2f Mcand/s (hits=%d)\n",
           iters, dt, per, cps / 1e6, hits);
}

static void bench_avg_hit(int iters) {
    double t0 = now_ms();
    int ok = 0;
    for(int i = 0; i < iters; i++) {
        uint32_t serial = xr(), cnt = xr() & 0xFFFFFU, seed = xr();
        uint8_t btn = (uint8_t)(xr() & 0x0F);
        uint8_t frame[11], ivr[4], iv[4];
        hitag2_seed_encrypt_frame(serial, cnt, btn, seed, frame, ivr);
        if(hitag2_seed_recover(frame, iv)) ok++;
    }
    double dt = now_ms() - t0;
    printf("[BENCH avg-hit]   %d iters, %.1f ms total, %.3f ms/recover (recovered=%d)\n",
           iters, dt, dt / iters, ok);
}

int main(int argc, char** argv) {
    int K = (argc > 1) ? atoi(argv[1]) : 64;
    int scans = (argc > 2) ? atoi(argv[2]) : 20;
    int hits = (argc > 3) ? atoi(argv[3]) : 40;
    printf("== hitag2_seed host test (candidates/scan = %u) ==\n", HITAG2_SEED_BF_CANDIDATES);
    int fails = kat(K);
    bench_fullscan(scans);
    bench_avg_hit(hits);
    return fails ? 1 : 0;
}

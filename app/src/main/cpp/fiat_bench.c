/* fiat_bench.c - on-device timing of the Fiat/BCM 48-bit Hitag2 KEY recovery
 * (fiat_recover -> h2bitslice Verstegen attack). NOT built into the .so.
 *   aarch64-linux-android21-clang -O3 -o fiat_bench fiat_bench.c fiat_full.c h2bitslice.c -I.
 * Forges n frames from a known key via the forward cipher (fiat_bridge.h), then
 * times how long fiat_recover takes to recover the clone secret. */
#define _GNU_SOURCE
#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#include <time.h>
#include "fiat_bridge.h"

extern int fiat_recover(
    uint32_t uid, int n, const int* btn, const int* ctrl, const uint32_t* hop, int threads,
    uint8_t out[6]);
extern unsigned long long fiat_recover_scanned(void);

static double now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000.0 + ts.tv_nsec / 1e6;
}

int main(int argc, char** argv) {
    int threads = (argc > 1) ? atoi(argv[1]) : 6;
    const uint32_t uid = 0x468F5D25u;
    const uint8_t key6[6] = {0x12, 0x34, 0x56, 0x78, 0x9A, 0xBC};
    const int epoch = 0;
    const int btn[5] = {1, 1, 1, 1, 1};
    const int ctrl[5] = {0x053, 0x054, 0x056, 0x058, 0x059};
    const int n = 5;
    uint32_t hop[5];
    for(int i = 0; i < n; i++) hop[i] = fb_output(fb_state_after_init(uid, btn[i], ctrl[i], key6, epoch));

    printf("== Fiat/BCM 48-bit KEY recovery (uid=%08X, n=%d frames, threads=%d) ==\n", uid, n, threads);
    uint8_t out[6];
    double t = now_ms();
    int ok = fiat_recover(uid, n, btn, ctrl, hop, threads, out);
    double dt = now_ms() - t;
    printf("recovered=%d  time=%.1f ms (%.2f s)  states_scanned=%llu\n", ok, dt, dt / 1000.0,
           fiat_recover_scanned());
    if(ok)
        printf("clone secret = %02X%02X%02X%02X%02X%02X\n", out[0], out[1], out[2], out[3], out[4], out[5]);
    return ok ? 0 : 1;
}

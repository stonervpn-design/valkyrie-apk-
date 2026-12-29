/* psa_neon_test.c - differential oracle for the NEON 4-wide BF2 decrypt.
 * NOT built into the .so. Compile on the host (scalar fallback path):
 *   gcc -O3 -pthread -o psa_neon_test psa_neon_test.c && ./psa_neon_test
 * Or cross-compile for ARM and run under qemu to prove the NEON path:
 *   aarch64-linux-gnu-gcc -O3 -static -pthread -o psa_neon_arm psa_neon_test.c
 *   qemu-aarch64 ./psa_neon_arm
 *
 * It #includes psa_seed.c so it can call psa_bf2_decrypt_x4() and the scalar
 * reference psa_tea_dec() directly, and asserts the 4-wide output is
 * bit-identical to four independent scalar decrypts over many random vectors.
 */
#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#include "psa_seed.c"

static uint64_t rs = 0x9E3779B97F4A7C15ULL;
static uint32_t xr(void) {
    rs ^= rs << 13;
    rs ^= rs >> 7;
    rs ^= rs << 17;
    return (uint32_t)(rs >> 11);
}

int main(int argc, char** argv) {
    int N = (argc > 1) ? atoi(argv[1]) : 500000;
    int fails = 0;
    for(int i = 0; i < N; i++) {
        uint32_t w0 = xr(), w1 = xr();
        uint32_t c[4] = {xr(), xr(), xr(), xr()};
        uint32_t d0[4], d1[4];
        psa_bf2_decrypt_x4(w0, w1, c, d0, d1);
        for(int j = 0; j < 4; j++) {
            uint32_t key[4] = {BF2K[0] ^ c[j], BF2K[1] ^ c[j], BF2K[2] ^ c[j], BF2K[3] ^ c[j]};
            uint32_t a = w0, b = w1;
            psa_tea_dec(&a, &b, key);
            if(a != d0[j] || b != d1[j]) {
                if(fails < 5)
                    printf("  MISMATCH i=%d lane=%d c=%08X: x4=(%08X,%08X) ref=(%08X,%08X)\n",
                           i, j, c[j], d0[j], d1[j], a, b);
                fails++;
            }
        }
    }
    printf("[PSA BF2 x4 differential] %d groups (%d lanes), %d mismatches -> %s\n",
           N, N * 4, fails, fails ? "FAIL" : "PASS");
    return fails ? 1 : 0;
}

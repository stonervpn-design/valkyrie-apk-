/* psa_host_test.c - host-only correctness test for the priority-ordered PSA
 * seed search. NOT built into the .so (not in CMakeLists); compile on the host:
 *
 *   gcc -O2 -pthread -o psa_host_test psa_host_test.c && ./psa_host_test
 *
 * It #includes psa_seed.c directly so it can reach the static TEA helpers and
 * synthesize valid (w0,w1) vectors, then asserts psa_seed_crack recovers the
 * seed — including top bytes OUTSIDE the old 0x23/0xF3 windows — proving the
 * reorder covers the full space and the crypto/gate is intact.
 */
#include <assert.h>
#include <stdio.h>
#include "psa_seed.c"

/* order must be a permutation of 0..255 with PSA_PRIO first (so every top byte
 * is scanned exactly once — full-space coverage — common bytes first). */
static void test_order_is_permutation(void) {
    uint8_t order[256];
    psa_build_topbyte_order(order);
    int seen[256] = {0};
    for(int i = 0; i < 256; i++) { assert(!seen[order[i]]); seen[order[i]] = 1; }
    for(int i = 0; i < 256; i++) assert(seen[i]);
    for(unsigned i = 0; i < sizeof(PSA_PRIO); i++) assert(order[i] == PSA_PRIO[i]);
    printf("ok: top-byte order is a full permutation, priorities first\n");
}

/* Synthesize a BF1 frame for `seed`, then crack it. */
static void test_bf1_recovers(uint32_t seed) {
    PsaSched sc; tea_build(BF1K, &sc);
    uint32_t wk2 = BF1_U4, wk3 = seed; tea_enc_s(&wk2, &wk3, &sc);
    uint32_t wk0 = (seed << 8) | 0x0E, wk1 = BF1_U5; tea_enc_s(&wk0, &wk1, &sc);
    uint32_t key[4] = {wk0, wk1, wk2, wk3};
    uint32_t serial = seed & 0xFFFFFF;
    uint32_t d0 = (serial << 8) | 0x02;       /* gate: d0>>8 == serial */
    uint32_t d1 = 0x11223300u;                /* upper 3 bytes free; teacrc ignores d1 low byte */
    d1 = (d1 & 0xFFFFFF00u) | teacrc(d0, d1); /* gate: teacrc == d1 & 0xFF */
    uint32_t w0 = d0, w1 = d1; psa_tea_enc(&w0, &w1, key);

    PsaSeedResult r; uint64_t scanned = 0;
    int f = psa_seed_crack(w0, w1, 4, NULL, &scanned, &r);
    assert(f == 1); assert(r.seed == seed); assert(r.bf_type == 1);
    printf("ok: BF1 seed 0x%08X recovered (top byte 0x%02X, scanned %llu)\n",
           seed, seed >> 24, (unsigned long long)scanned);
}

/* Synthesize a BF2 frame for `seed` (tiny fixpoint search for the crc bytes), then crack it. */
static void test_bf2_recovers(uint32_t seed) {
    uint32_t key[4] = {BF2K[0] ^ seed, BF2K[1] ^ seed, BF2K[2] ^ seed, BF2K[3] ^ seed};
    uint32_t serial = seed & 0xFFFFFF;
    uint32_t d0 = (serial << 8) | 0x05;
    /* expected_crc = (d1[16..23]<<8)|d1[0..7]; crc16 input uses d0 and d1[16..31].
       d1 bits 15..8 are free; find d1[16..23] = b s.t. crc16>>8 == b (fixpoint). */
    int found = 0; uint32_t d1 = 0;
    for(int top = 0; top < 256 && !found; top++) {         /* d1 bits 24..31 */
        for(int mid = 0; mid < 256; mid++) {               /* d1 bits 16..23 */
            uint8_t cb[6] = {(d0 >> 24) & 0xFF, (d0 >> 16) & 0xFF, (d0 >> 8) & 0xFF, d0 & 0xFF,
                             (uint8_t)top, (uint8_t)mid};
            uint16_t crc = crc16(cb, 6);
            if(((crc >> 8) & 0xFF) == (uint8_t)mid) {
                d1 = ((uint32_t)top << 24) | ((uint32_t)mid << 16) | (0x00u << 8) | (crc & 0xFF);
                found = 1; break;
            }
        }
    }
    assert(found);
    uint32_t w0 = d0, w1 = d1; psa_tea_enc(&w0, &w1, key);

    /* Drive the BF2 phase directly: psa_seed_crack() always exhausts the full
       BF1 space first (a real BF2 fob waits through it), which is too slow for a
       unit test. run_phase(bf1=0) proves the BF2 scheduler + gate recover it. */
    uint8_t order[256]; psa_build_topbyte_order(order);
    PsaSeedResult r; memset(&r, 0, sizeof(r)); uint64_t scanned = 0;
    int f = run_phase(w0, w1, 0, 4, order, NULL, &scanned, &r);
    assert(f == 1); assert(r.seed == seed); assert(r.bf_type == 2);
    printf("ok: BF2 seed 0x%08X recovered (top byte 0x%02X, scanned %llu)\n",
           seed, seed >> 24, (unsigned long long)scanned);
}

int main(void) {
    test_order_is_permutation();
    /* Early-priority top bytes so the test finishes fast; the permutation test
       guarantees tail bytes are reachable too. 0x1C is an observed real seed byte. */
    test_bf1_recovers(0x1C0123ABu);
    test_bf1_recovers(0x32000000u);
    test_bf2_recovers(0x3F00ABCDu);
    printf("ALL PSA HOST TESTS PASSED\n");
    return 0;
}

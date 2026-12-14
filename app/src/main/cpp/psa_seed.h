/* psa_seed.h - full 32-bit PSA GROUP (TEA) seed recovery core. See psa_seed.c. */
#ifndef PSA_SEED_H
#define PSA_SEED_H

#include <stdint.h>

#define PSA_MAX_THREADS 16
#define TEA_ROUNDS 32

typedef struct {
    uint32_t s0[TEA_ROUNDS];
    uint32_t s1[TEA_ROUNDS];
} PsaSched;

typedef struct {
    uint32_t seed;   /* recovered 32-bit seed/counter */
    uint32_t d0, d1; /* decrypted TEA words */
    int bf_type;     /* 1 = BF1 derivation, 2 = BF2 */
} PsaSeedResult;

/* TEA primitives (exposed for the host test). */
void psa_tea_dec(uint32_t* v0, uint32_t* v1, const uint32_t* k);
void psa_tea_enc(uint32_t* v0, uint32_t* v1, const uint32_t* k);

/* Fill order[256] with the priority top-byte scan order (observed bytes first). */
void psa_build_topbyte_order(uint8_t order[256]);

/* Full 2^32 search, BF1 derivation then BF2. Returns 1 if found (fills *out),
 * 0 if exhausted or cancelled. *cancel (may be NULL) is polled; *scanned_out
 * (may be NULL) receives the running candidate count. */
int psa_seed_crack(
    uint32_t w0, uint32_t w1, int nthreads, volatile int* cancel,
    uint64_t* scanned_out, PsaSeedResult* out);

#endif

// Native WPA PBKDF2-HMAC-SHA1 (RFC 2898). Replaces the Kotlin JCE loop that crossed the JCE/JNI
// boundary ~8192x per candidate; this runs the whole 4096-iteration derivation in tight C with zero
// per-iteration dispatch. The SHA1 block function is pluggable: a portable scalar default, overridden
// at init by the ARMv8 hardware-SHA1 path when the CPU advertises it (and only after a self-test).
#ifndef WPA_PBKDF2_H
#define WPA_PBKDF2_H
#include <stdint.h>
#include <stddef.h>

// SHA1 block compression: absorb `nblocks` 64-byte blocks into the 5-word big-endian state.
typedef void (*sha1_block_fn)(uint32_t state[5], const uint8_t* data, size_t nblocks);

// The active block function (scalar by default). wpa_pbkdf2_init() may swap in the hardware one.
extern sha1_block_fn wpa_sha1_block;

// Portable scalar SHA1 block compression — always correct, the self-test oracle.
void wpa_sha1_block_scalar(uint32_t state[5], const uint8_t* data, size_t nblocks);

// PBKDF2-HMAC-SHA1(password, salt, iterations, dkLen) -> out[dkLen]. Uses wpa_sha1_block.
void wpa_pbkdf2_hmac_sha1(const uint8_t* password, size_t pwlen,
                          const uint8_t* salt, size_t saltlen,
                          uint32_t iterations, uint8_t* out, size_t dkLen);

// Detect + self-test the hardware SHA1 path; install it into wpa_sha1_block iff it matches scalar.
// Returns 1 if hardware SHA1 is active, 0 if running scalar. Safe to call more than once.
int wpa_pbkdf2_init(void);

#endif

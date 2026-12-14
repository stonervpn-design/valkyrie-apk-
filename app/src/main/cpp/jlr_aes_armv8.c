// ARMv8 Cryptography-Extension AES-128 block encryption for the JLR sweep. Compiled ONLY for
// arm64-v8a with +crypto (see CMakeLists). Installed into jlr_aes_block at runtime only after
// HWCAP_AES + a self-test vs the scalar path on the FIPS-197 C.1 vector. The Snapdragon 808 has aes.
#if defined(__aarch64__)
#include "jlr.h"
#include <arm_neon.h>
#include <string.h>
#include <sys/auxv.h>
#include <asm/hwcap.h>

// rk is the standard AES-128 key schedule (176 bytes = 11 round keys), as produced by
// jlr_aes128_expand. ARMv8 AESE does AddRoundKey(before)+SubBytes+ShiftRows; AESMC does MixColumns.
static void aes128_block_armv8(const uint8_t rk[176], const uint8_t in[16], uint8_t out[16]) {
    uint8x16_t state = vld1q_u8(in);
    for (int r = 0; r < 9; r++) {
        state = vaeseq_u8(state, vld1q_u8(rk + r * 16));
        state = vaesmcq_u8(state);
    }
    state = vaeseq_u8(state, vld1q_u8(rk + 9 * 16));   // round 10: no MixColumns
    state = veorq_u8(state, vld1q_u8(rk + 10 * 16));   // final AddRoundKey
    vst1q_u8(out, state);
}

int jlr_aes_armv8_install(void) {
    if (!(getauxval(AT_HWCAP) & HWCAP_AES)) return 0;
    // FIPS-197 C.1: key=000102...0f, pt=00112233...ff -> ct=69c4e0d86a7b0430d8cdb78070b4c55a
    uint8_t key[16], pt[16], want[16] = {0x69,0xc4,0xe0,0xd8,0x6a,0x7b,0x04,0x30,0xd8,0xcd,0xb7,0x80,0x70,0xb4,0xc5,0x5a};
    for (int i = 0; i < 16; i++) { key[i] = (uint8_t)i; pt[i] = (uint8_t)(i * 0x11); }
    uint8_t rk[176], got[16];
    jlr_aes128_expand(key, rk);
    aes128_block_armv8(rk, pt, got);
    if (memcmp(got, want, 16) != 0) return 0;
    jlr_aes_block = aes128_block_armv8;
    return 1;
}
#endif

// ARMv8 Cryptography-Extension SHA1 block compression. Compiled ONLY for arm64-v8a, with the +crypto
// arch feature (see CMakeLists). Installed into wpa_sha1_block at runtime only when (a) the CPU
// advertises HWCAP_SHA1 and (b) it reproduces the scalar oracle on a known vector — otherwise the
// portable scalar path stays active. The Snapdragon 808 (Nexus 5X) advertises aes/sha1/sha2/crc32.
#if defined(__aarch64__)
#include "wpa_pbkdf2.h"
#include <arm_neon.h>
#include <string.h>
#include <sys/auxv.h>
#include <asm/hwcap.h>

static void sha1_block_armv8(uint32_t state[5], const uint8_t* data, size_t nblocks) {
    uint32x4_t abcd = vld1q_u32(&state[0]);
    uint32_t e0 = state[4];
    const uint32x4_t k0 = vdupq_n_u32(0x5A827999u);
    const uint32x4_t k1 = vdupq_n_u32(0x6ED9EBA1u);
    const uint32x4_t k2 = vdupq_n_u32(0x8F1BBCDCu);
    const uint32x4_t k3 = vdupq_n_u32(0xCA62C1D6u);

    for (size_t b = 0; b < nblocks; b++) {
        const uint8_t* p = data + b * 64;
        uint32x4_t abcd0 = abcd;
        uint32_t e = e0;

        uint32x4_t w0 = vreinterpretq_u32_u8(vrev32q_u8(vld1q_u8(p +  0)));
        uint32x4_t w1 = vreinterpretq_u32_u8(vrev32q_u8(vld1q_u8(p + 16)));
        uint32x4_t w2 = vreinterpretq_u32_u8(vrev32q_u8(vld1q_u8(p + 32)));
        uint32x4_t w3 = vreinterpretq_u32_u8(vrev32q_u8(vld1q_u8(p + 48)));

        uint32x4_t t0 = vaddq_u32(w0, k0);
        uint32x4_t t1 = vaddq_u32(w1, k0);
        uint32_t e1;

        // rounds 0-3
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1cq_u32(abcd, e, t0);
        t0 = vaddq_u32(w2, k0);
        w0 = vsha1su0q_u32(w0, w1, w2);
        // 4-7
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1cq_u32(abcd, e1, t1);
        t1 = vaddq_u32(w3, k0);
        w0 = vsha1su1q_u32(w0, w3);
        w1 = vsha1su0q_u32(w1, w2, w3);
        // 8-11
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1cq_u32(abcd, e, t0);
        t0 = vaddq_u32(w0, k0);
        w1 = vsha1su1q_u32(w1, w0);
        w2 = vsha1su0q_u32(w2, w3, w0);
        // 12-15
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1cq_u32(abcd, e1, t1);
        t1 = vaddq_u32(w1, k1);
        w2 = vsha1su1q_u32(w2, w1);
        w3 = vsha1su0q_u32(w3, w0, w1);
        // 16-19
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1cq_u32(abcd, e, t0);
        t0 = vaddq_u32(w2, k1);
        w3 = vsha1su1q_u32(w3, w2);
        w0 = vsha1su0q_u32(w0, w1, w2);
        // 20-23
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e1, t1);
        t1 = vaddq_u32(w3, k1);
        w0 = vsha1su1q_u32(w0, w3);
        w1 = vsha1su0q_u32(w1, w2, w3);
        // 24-27
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e, t0);
        t0 = vaddq_u32(w0, k1);
        w1 = vsha1su1q_u32(w1, w0);
        w2 = vsha1su0q_u32(w2, w3, w0);
        // 28-31
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e1, t1);
        t1 = vaddq_u32(w1, k1);
        w2 = vsha1su1q_u32(w2, w1);
        w3 = vsha1su0q_u32(w3, w0, w1);
        // 32-35
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e, t0);
        t0 = vaddq_u32(w2, k2);
        w3 = vsha1su1q_u32(w3, w2);
        w0 = vsha1su0q_u32(w0, w1, w2);
        // 36-39
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e1, t1);
        t1 = vaddq_u32(w3, k2);
        w0 = vsha1su1q_u32(w0, w3);
        w1 = vsha1su0q_u32(w1, w2, w3);
        // 40-43
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1mq_u32(abcd, e, t0);
        t0 = vaddq_u32(w0, k2);
        w1 = vsha1su1q_u32(w1, w0);
        w2 = vsha1su0q_u32(w2, w3, w0);
        // 44-47
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1mq_u32(abcd, e1, t1);
        t1 = vaddq_u32(w1, k2);
        w2 = vsha1su1q_u32(w2, w1);
        w3 = vsha1su0q_u32(w3, w0, w1);
        // 48-51
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1mq_u32(abcd, e, t0);
        t0 = vaddq_u32(w2, k2);
        w3 = vsha1su1q_u32(w3, w2);
        w0 = vsha1su0q_u32(w0, w1, w2);
        // 52-55
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1mq_u32(abcd, e1, t1);
        t1 = vaddq_u32(w3, k3);
        w0 = vsha1su1q_u32(w0, w3);
        w1 = vsha1su0q_u32(w1, w2, w3);
        // 56-59
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1mq_u32(abcd, e, t0);
        t0 = vaddq_u32(w0, k3);
        w1 = vsha1su1q_u32(w1, w0);
        w2 = vsha1su0q_u32(w2, w3, w0);
        // 60-63
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e1, t1);
        t1 = vaddq_u32(w1, k3);
        w2 = vsha1su1q_u32(w2, w1);
        w3 = vsha1su0q_u32(w3, w0, w1);
        // 64-67
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e, t0);
        t0 = vaddq_u32(w2, k3);
        w3 = vsha1su1q_u32(w3, w2);
        // 68-71
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e1, t1);
        t1 = vaddq_u32(w3, k3);
        // 72-75
        e1 = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e, t0);
        // 76-79
        e  = vsha1h_u32(vgetq_lane_u32(abcd, 0));
        abcd = vsha1pq_u32(abcd, e1, t1);

        abcd = vaddq_u32(abcd0, abcd);
        e0 = e0 + e;
    }
    vst1q_u32(&state[0], abcd);
    state[4] = e0;
}

int wpa_sha1_armv8_install(void) {
    if (!(getauxval(AT_HWCAP) & HWCAP_SHA1)) return 0;
    // Self-test: SHA1("abc") = a9993e364706816aba3e25717850c26c9cd0d89d
    uint8_t blk[64]; memset(blk, 0, 64);
    blk[0]='a'; blk[1]='b'; blk[2]='c'; blk[3]=0x80; blk[63]=0x18; // 24-bit message length
    uint32_t sh[5], ss[5];
    sh[0]=ss[0]=0x67452301u; sh[1]=ss[1]=0xEFCDAB89u; sh[2]=ss[2]=0x98BADCFEu; sh[3]=ss[3]=0x10325476u; sh[4]=ss[4]=0xC3D2E1F0u;
    sha1_block_armv8(sh, blk, 1);
    wpa_sha1_block_scalar(ss, blk, 1);
    for (int i = 0; i < 5; i++) if (sh[i] != ss[i]) return 0;
    if (sh[0] != 0xa9993e36u || sh[4] != 0x9cd0d89du) return 0;
    wpa_sha1_block = sha1_block_armv8;
    return 1;
}
#endif

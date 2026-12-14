#include "wpa_pbkdf2.h"
#include <string.h>

#define ROL32(x, n) (((x) << (n)) | ((x) >> (32 - (n))))

// ---- portable scalar SHA1 ----
void wpa_sha1_block_scalar(uint32_t state[5], const uint8_t* data, size_t nblocks) {
    for (size_t b = 0; b < nblocks; b++) {
        const uint8_t* p = data + b * 64;
        uint32_t w[80];
        for (int i = 0; i < 16; i++)
            w[i] = ((uint32_t)p[i*4] << 24) | ((uint32_t)p[i*4+1] << 16) |
                   ((uint32_t)p[i*4+2] << 8) | (uint32_t)p[i*4+3];
        for (int i = 16; i < 80; i++)
            w[i] = ROL32(w[i-3] ^ w[i-8] ^ w[i-14] ^ w[i-16], 1);
        uint32_t a = state[0], bb = state[1], c = state[2], d = state[3], e = state[4];
        for (int i = 0; i < 80; i++) {
            uint32_t f, k;
            if (i < 20)      { f = (bb & c) | ((~bb) & d);           k = 0x5A827999u; }
            else if (i < 40) { f = bb ^ c ^ d;                       k = 0x6ED9EBA1u; }
            else if (i < 60) { f = (bb & c) | (bb & d) | (c & d);    k = 0x8F1BBCDCu; }
            else             { f = bb ^ c ^ d;                       k = 0xCA62C1D6u; }
            uint32_t t = ROL32(a, 5) + f + e + k + w[i];
            e = d; d = c; c = ROL32(bb, 30); bb = a; a = t;
        }
        state[0] += a; state[1] += bb; state[2] += c; state[3] += d; state[4] += e;
    }
}

sha1_block_fn wpa_sha1_block = wpa_sha1_block_scalar;

// ---- HMAC-SHA1 with precomputed ipad/opad states ----
static void sha1_init(uint32_t s[5]) {
    s[0] = 0x67452301u; s[1] = 0xEFCDAB89u; s[2] = 0x98BADCFEu; s[3] = 0x10325476u; s[4] = 0xC3D2E1F0u;
}
static void be_store(uint8_t* o, const uint32_t s[5]) {
    for (int i = 0; i < 5; i++) { o[i*4]=(uint8_t)(s[i]>>24); o[i*4+1]=(uint8_t)(s[i]>>16); o[i*4+2]=(uint8_t)(s[i]>>8); o[i*4+3]=(uint8_t)s[i]; }
}

// Pad a single short message block (msglen <= 55) whose full hashed message is keyblock(64)+msg.
static void pad_one(uint8_t blk[64], const uint8_t* msg, int msglen, uint32_t totalbits) {
    memset(blk, 0, 64);
    memcpy(blk, msg, msglen);
    blk[msglen] = 0x80;
    blk[60] = (uint8_t)(totalbits >> 24);
    blk[61] = (uint8_t)(totalbits >> 16);
    blk[62] = (uint8_t)(totalbits >> 8);
    blk[63] = (uint8_t)totalbits;
}

// HMAC-SHA1 of a short msg (<=55 bytes) given precomputed ipad/opad states; writes 20-byte digest.
static void hmac_short(const uint32_t ipadS[5], const uint32_t opadS[5],
                       const uint8_t* msg, int msglen, uint8_t out[20]) {
    uint32_t s[5]; uint8_t blk[64]; uint8_t id[20];
    memcpy(s, ipadS, sizeof s);
    pad_one(blk, msg, msglen, (uint32_t)((64 + msglen) * 8));
    wpa_sha1_block(s, blk, 1);
    be_store(id, s);
    memcpy(s, opadS, sizeof s);
    pad_one(blk, id, 20, (uint32_t)((64 + 20) * 8));
    wpa_sha1_block(s, blk, 1);
    be_store(out, s);
}

static void hmac_init(const uint8_t* key, size_t keylen, uint32_t ipadS[5], uint32_t opadS[5]) {
    uint8_t kb[64]; memset(kb, 0, 64);
    if (keylen > 64) {
        // HMAC: keys longer than the block are hashed first. WPA passphrases are <=63, but be correct.
        uint32_t s[5]; sha1_init(s);
        uint8_t tail[64]; size_t full = keylen / 64; size_t rem = keylen - full * 64;
        if (full) wpa_sha1_block(s, key, full);
        memset(tail, 0, 64); memcpy(tail, key + full * 64, rem); tail[rem] = 0x80;
        if (rem >= 56) { wpa_sha1_block(s, tail, 1); memset(tail, 0, 64); }
        uint64_t bits = (uint64_t)keylen * 8;
        for (int i = 0; i < 8; i++) tail[63 - i] = (uint8_t)(bits >> (8 * i));
        wpa_sha1_block(s, tail, 1);
        be_store(kb, s);
    } else {
        memcpy(kb, key, keylen);
    }
    uint8_t ib[64], ob[64];
    for (int i = 0; i < 64; i++) { ib[i] = kb[i] ^ 0x36; ob[i] = kb[i] ^ 0x5c; }
    sha1_init(ipadS); wpa_sha1_block(ipadS, ib, 1);
    sha1_init(opadS); wpa_sha1_block(opadS, ob, 1);
}

void wpa_pbkdf2_hmac_sha1(const uint8_t* password, size_t pwlen,
                          const uint8_t* salt, size_t saltlen,
                          uint32_t iterations, uint8_t* out, size_t dkLen) {
    uint32_t ipadS[5], opadS[5];
    hmac_init(password, pwlen, ipadS, opadS);
    uint32_t blocks = (uint32_t)((dkLen + 19) / 20);
    uint8_t msg[55];
    for (uint32_t i = 1; i <= blocks; i++) {
        if (saltlen > 51) saltlen = 51; // WPA SSID <=32; guard the 4-byte index append into msg[55]
        memcpy(msg, salt, saltlen);
        msg[saltlen] = (uint8_t)(i >> 24); msg[saltlen+1] = (uint8_t)(i >> 16);
        msg[saltlen+2] = (uint8_t)(i >> 8); msg[saltlen+3] = (uint8_t)i;
        uint8_t u[20], t[20];
        hmac_short(ipadS, opadS, msg, (int)(saltlen + 4), u);
        memcpy(t, u, 20);
        for (uint32_t it = 2; it <= iterations; it++) {
            hmac_short(ipadS, opadS, u, 20, u);
            for (int k = 0; k < 20; k++) t[k] ^= u[k];
        }
        size_t off = (size_t)(i - 1) * 20;
        size_t n = (dkLen - off < 20) ? (dkLen - off) : 20;
        memcpy(out + off, t, n);
    }
}

// Provided by wpa_sha1_armv8.c on arm64; weak stub elsewhere so init always links.
#if defined(__aarch64__)
extern int wpa_sha1_armv8_install(void); // returns 1 if installed + self-test ok
#else
static int wpa_sha1_armv8_install(void) { return 0; }
#endif

int wpa_pbkdf2_init(void) {
#if defined(__aarch64__)
    return wpa_sha1_armv8_install();
#else
    return 0;
#endif
}

#include "dst80.h"

// Texas Instruments DST80 (80-bit successor to DST40; Toyota/Lexus etc.). Faithful C port of
// keeloq-crack/dst80.py (port of rqu1's reference gist). 40-bit NLFSR state seeded by a 40-bit
// challenge, clocked 200 rounds; 80-bit key carried as two 40-bit Fibonacci-LFSR halves (taps
// 0,2,19,21). Output = low 24 bits of the final state. No crack: the 2^80 key space is why DST80
// replaced crackable DST40 — this is the response generator (emulation / verification) only.

#define MASK40 ((uint64_t)((1ULL << 40) - 1))
#define MASK24 ((uint32_t)0xFFFFFF)
#define COMPLEMENT_LOW39 ((uint64_t)0x7FFFFFFFFFULL)

static inline int bitn(uint64_t x, int n) { return (int)((x >> n) & 1); }
static inline int fa(int x) { return (int)((0x3A35ACC5u >> x) & 1); }
static inline int fb(int x) { return (int)((0xAC35742Eu >> x) & 1); }
static inline int fc(int x) { return (int)((0xB81D8BD1u >> x) & 1); }
static inline int fd(int x) { return (int)((0x5ACC335Au >> x) & 1); }
static inline int fe(int x) { return (int)((0xE247u >> x) & 1); }
static inline int fg(int x) { return (int)((0x4E72u >> x) & 1); }
static inline int hbox(int x) { return (int)((0x1F9826F4u >> (2 * x)) & 3); }

// 2-bit filter output for round key k and state s. Mirrors _fn/_g/_f in dst80.py including the
// MSB-first bv2i packing and the two list reversals.
static int filter_f(uint64_t k, uint64_t s) {
    // Listed order (L[0..15]) exactly as the _fn tuple, before the [::-1] reversal.
    int L[16];
    L[0]  = fd((bitn(s,32)<<4)|(bitn(k,32)<<3)|(bitn(s,24)<<2)|(bitn(k,24)<<1)|bitn(s,16));
    L[1]  = fe((bitn(k,16)<<3)|(bitn(s, 8)<<2)|(bitn(k, 8)<<1)|bitn(k, 0));
    L[2]  = fb((bitn(s,33)<<4)|(bitn(k,33)<<3)|(bitn(s,25)<<2)|(bitn(k,25)<<1)|bitn(s,17));
    L[3]  = fe((bitn(k,17)<<3)|(bitn(s, 9)<<2)|(bitn(k, 9)<<1)|bitn(k, 1));
    L[4]  = fd((bitn(s,34)<<4)|(bitn(k,34)<<3)|(bitn(s,26)<<2)|(bitn(k,26)<<1)|bitn(s,18));
    L[5]  = fc((bitn(k,18)<<4)|(bitn(s,10)<<3)|(bitn(k,10)<<2)|(bitn(s, 2)<<1)|bitn(k, 2));
    L[6]  = fb((bitn(s,35)<<4)|(bitn(k,35)<<3)|(bitn(s,27)<<2)|(bitn(k,27)<<1)|bitn(s,19));
    L[7]  = fa((bitn(k,19)<<4)|(bitn(s,11)<<3)|(bitn(k,11)<<2)|(bitn(s, 3)<<1)|bitn(k, 3));
    L[8]  = fd((bitn(s,36)<<4)|(bitn(k,36)<<3)|(bitn(s,28)<<2)|(bitn(k,28)<<1)|bitn(s,20));
    L[9]  = fc((bitn(k,20)<<4)|(bitn(s,12)<<3)|(bitn(k,12)<<2)|(bitn(s, 4)<<1)|bitn(k, 4));
    L[10] = fb((bitn(s,37)<<4)|(bitn(k,37)<<3)|(bitn(s,29)<<2)|(bitn(k,29)<<1)|bitn(s,21));
    L[11] = fa((bitn(k,21)<<4)|(bitn(s,13)<<3)|(bitn(k,13)<<2)|(bitn(s, 5)<<1)|bitn(k, 5));
    L[12] = fd((bitn(s,38)<<4)|(bitn(k,38)<<3)|(bitn(s,30)<<2)|(bitn(k,30)<<1)|bitn(s,22));
    L[13] = fc((bitn(k,22)<<4)|(bitn(s,14)<<3)|(bitn(k,14)<<2)|(bitn(s, 6)<<1)|bitn(k, 6));
    L[14] = fb((bitn(s,39)<<4)|(bitn(k,39)<<3)|(bitn(s,31)<<2)|(bitn(k,31)<<1)|bitn(s,23));
    L[15] = fa((bitn(k,23)<<4)|(bitn(s,15)<<3)|(bitn(k,15)<<2)|(bitn(s, 7)<<1)|bitn(k, 7));
    // R = L reversed.
    int R[16];
    for (int i = 0; i < 16; i++) R[i] = L[15 - i];
    // Four nibbles through fg (bv2i MSB-first), then reverse the 4-tuple for the h-box.
    int g0 = fg((R[0]<<3)|(R[1]<<2)|(R[2]<<1)|R[3]);
    int g1 = fg((R[4]<<3)|(R[5]<<2)|(R[6]<<1)|R[7]);
    int g2 = fg((R[8]<<3)|(R[9]<<2)|(R[10]<<1)|R[11]);
    int g3 = fg((R[12]<<3)|(R[13]<<2)|(R[14]<<1)|R[15]);
    return hbox((g3<<3)|(g2<<2)|(g1<<1)|g0);
}

static inline uint64_t p1(uint64_t x) {
    uint64_t out = x & 0xA5; // keep bits 0,2,5,7
    out |= (uint64_t)bitn(x, 6) << 3;
    out |= (uint64_t)bitn(x, 4) << 1;
    out |= (uint64_t)bitn(x, 3) << 6;
    out |= (uint64_t)bitn(x, 1) << 4;
    return out;
}

static inline uint64_t p2(uint64_t x) {
    uint64_t out = 0;
    for (int i = 0; i < 40; i += 8) {
        uint64_t byte = (x & (((uint64_t)2 << (i + 8)) - 1)) >> i; // bit_slice(x, i+8, i) = 9 bits
        out |= p1(byte) << i;
    }
    return out;
}

static inline uint64_t dst80_merge(uint64_t keyl, uint64_t keyr) {
    keyl = p2(keyl);
    keyr = p2(keyr);
    if (bitn(keyl, 39)) keyl = COMPLEMENT_LOW39 ^ keyl;
    if (bitn(keyr, 39)) keyr = COMPLEMENT_LOW39 ^ keyr;
    uint64_t hl = (keyl & (((uint64_t)2 << 39) - 1)) >> 20; // bit_slice(keyl,39,20) = top 20
    uint64_t hr = (keyr & (((uint64_t)2 << 39) - 1)) >> 20;
    return (hl << 20) | hr;
}

static inline uint64_t lfsr_round(uint64_t x) {
    int fbk = bitn(x, 0) ^ bitn(x, 2) ^ bitn(x, 19) ^ bitn(x, 21);
    return (x >> 1) | ((uint64_t)fbk << 39);
}

uint32_t dst80_response(uint64_t keyl, uint64_t keyr, uint64_t challenge) {
    uint64_t s = challenge;
    for (int i = 0; i < 200; i++) {
        uint64_t k = dst80_merge(keyl, keyr);
        s = (s >> 2) | ((uint64_t)(filter_f(k, s) ^ (int)(s & 3)) << 38);
        keyr = lfsr_round(keyr);
        keyl = lfsr_round(keyl);
    }
    return (uint32_t)(s & MASK24);
}

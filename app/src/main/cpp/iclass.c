#include "iclass.h"
#include <string.h>

// HID iClass / Picopass legacy key diversification + CHECK-command MAC. Faithful C port of
// keeloq-crack/onyx iclass_crypto.py (itself ported from Proxmark3 loclass, Garcia et al. WOOT'11).
// Includes a compact standard DES (ECB single block) to match the Python's PyCryptodome DES.
// Honest limit: this is the cipher math only — it does not talk to a card (no Picopass RF path here).

// ======================= standard DES (ECB, single 8-byte block) =======================
static const int IP[64] = {
 58,50,42,34,26,18,10,2,60,52,44,36,28,20,12,4,62,54,46,38,30,22,14,6,64,56,48,40,32,24,16,8,
 57,49,41,33,25,17,9,1,59,51,43,35,27,19,11,3,61,53,45,37,29,21,13,5,63,55,47,39,31,23,15,7};
static const int FP[64] = {
 40,8,48,16,56,24,64,32,39,7,47,15,55,23,63,31,38,6,46,14,54,22,62,30,37,5,45,13,53,21,61,29,
 36,4,44,12,52,20,60,28,35,3,43,11,51,19,59,27,34,2,42,10,50,18,58,26,33,1,41,9,49,17,57,25};
static const int E[48] = {
 32,1,2,3,4,5,4,5,6,7,8,9,8,9,10,11,12,13,12,13,14,15,16,17,16,17,18,19,20,21,20,21,
 22,23,24,25,24,25,26,27,28,29,28,29,30,31,32,1};
static const int P[32] = {16,7,20,21,29,12,28,17,1,15,23,26,5,18,31,10,2,8,24,14,32,27,3,9,19,13,30,6,22,11,4,25};
static const int PC1[56] = {
 57,49,41,33,25,17,9,1,58,50,42,34,26,18,10,2,59,51,43,35,27,19,11,3,60,52,44,36,
 63,55,47,39,31,23,15,7,62,54,46,38,30,22,14,6,61,53,45,37,29,21,13,5,28,20,12,4};
static const int PC2[48] = {
 14,17,11,24,1,5,3,28,15,6,21,10,23,19,12,4,26,8,16,7,27,20,13,2,
 41,52,31,37,47,55,30,40,51,45,33,48,44,49,39,56,34,53,46,42,50,36,29,32};
static const int SHIFTS[16] = {1,1,2,2,2,2,2,2,1,2,2,2,2,2,2,1};
static const int SBOX[8][64] = {
 {14,4,13,1,2,15,11,8,3,10,6,12,5,9,0,7,0,15,7,4,14,2,13,1,10,6,12,11,9,5,3,8,
  4,1,14,8,13,6,2,11,15,12,9,7,3,10,5,0,15,12,8,2,4,9,1,7,5,11,3,14,10,0,6,13},
 {15,1,8,14,6,11,3,4,9,7,2,13,12,0,5,10,3,13,4,7,15,2,8,14,12,0,1,10,6,9,11,5,
  0,14,7,11,10,4,13,1,5,8,12,6,9,3,2,15,13,8,10,1,3,15,4,2,11,6,7,12,0,5,14,9},
 {10,0,9,14,6,3,15,5,1,13,12,7,11,4,2,8,13,7,0,9,3,4,6,10,2,8,5,14,12,11,15,1,
  13,6,4,9,8,15,3,0,11,1,2,12,5,10,14,7,1,10,13,0,6,9,8,7,4,15,14,3,11,5,2,12},
 {7,13,14,3,0,6,9,10,1,2,8,5,11,12,4,15,13,8,11,5,6,15,0,3,4,7,2,12,1,10,14,9,
  10,6,9,0,12,11,7,13,15,1,3,14,5,2,8,4,3,15,0,6,10,1,13,8,9,4,5,11,12,7,2,14},
 {2,12,4,1,7,10,11,6,8,5,3,15,13,0,14,9,14,11,2,12,4,7,13,1,5,0,15,10,3,9,8,6,
  4,2,1,11,10,13,7,8,15,9,12,5,6,3,0,14,11,8,12,7,1,14,2,13,6,15,0,9,10,4,5,3},
 {12,1,10,15,9,2,6,8,0,13,3,4,14,7,5,11,10,15,4,2,7,12,9,5,6,1,13,14,0,11,3,8,
  9,14,15,5,2,8,12,3,7,0,4,10,1,13,11,6,4,3,2,12,9,5,15,10,11,14,1,7,6,0,8,13},
 {4,11,2,14,15,0,8,13,3,12,9,7,5,10,6,1,13,0,11,7,4,9,1,10,14,3,5,12,2,15,8,6,
  1,4,11,13,12,3,7,14,10,15,6,8,0,5,9,2,6,11,13,8,1,4,10,7,9,5,0,15,14,2,3,12},
 {13,2,8,4,6,15,11,1,10,9,3,14,5,0,12,7,1,15,13,8,10,3,7,4,12,5,6,11,0,14,9,2,
  7,11,4,1,9,12,14,2,0,6,10,13,15,3,5,8,2,1,14,7,4,10,8,13,15,12,9,0,3,5,6,11}};

// `in` is a bit array (one bit per element), as produced by bytes_to_bits and the round buffers.
static void permute(const uint8_t* in, uint8_t* out, const int* tbl, int n) {
    for (int i = 0; i < n; i++) out[i] = in[tbl[i] - 1];
}
static void bytes_to_bits(const uint8_t* by, uint8_t* bits, int nbytes) {
    for (int i = 0; i < nbytes * 8; i++) bits[i] = (by[i >> 3] >> (7 - (i & 7))) & 1;
}
static void bits_to_bytes(const uint8_t* bits, uint8_t* by, int nbits) {
    for (int i = 0; i < nbits / 8; i++) {
        uint8_t v = 0; for (int j = 0; j < 8; j++) v = (uint8_t)((v << 1) | bits[i*8+j]);
        by[i] = v;
    }
}

static void des_subkeys(const uint8_t key8[8], uint8_t sub[16][48]) {
    uint8_t kb[64], pc1[56];
    bytes_to_bits(key8, kb, 8);
    permute(kb, pc1, PC1, 56);
    uint8_t c[28], d[28];
    memcpy(c, pc1, 28); memcpy(d, pc1 + 28, 28);
    for (int r = 0; r < 16; r++) {
        for (int s = 0; s < SHIFTS[r]; s++) {
            uint8_t t0 = c[0], t1 = d[0];
            for (int i = 0; i < 27; i++) { c[i] = c[i+1]; d[i] = d[i+1]; }
            c[27] = t0; d[27] = t1;
        }
        uint8_t cd[56];
        memcpy(cd, c, 28); memcpy(cd + 28, d, 28);
        permute(cd, sub[r], PC2, 48);
    }
}

static void des_block(const uint8_t key8[8], const uint8_t in8[8], uint8_t out8[8], int decrypt) {
    uint8_t sub[16][48];
    des_subkeys(key8, sub);
    uint8_t ib[64], ip[64];
    bytes_to_bits(in8, ib, 8);
    permute(ib, ip, IP, 64);
    uint8_t l[32], rr[32];
    memcpy(l, ip, 32); memcpy(rr, ip + 32, 32);
    for (int r = 0; r < 16; r++) {
        const uint8_t* k = sub[decrypt ? (15 - r) : r];
        uint8_t er[48];
        permute(rr, er, E, 48);
        for (int i = 0; i < 48; i++) er[i] ^= k[i];
        uint8_t sout[32];
        for (int b = 0; b < 8; b++) {
            const uint8_t* g = er + b * 6;
            int row = (g[0] << 1) | g[5];
            int col = (g[1] << 3) | (g[2] << 2) | (g[3] << 1) | g[4];
            int val = SBOX[b][row * 16 + col];
            sout[b*4+0] = (val >> 3) & 1; sout[b*4+1] = (val >> 2) & 1;
            sout[b*4+2] = (val >> 1) & 1; sout[b*4+3] = val & 1;
        }
        uint8_t pout[32];
        permute(sout, pout, P, 32);
        uint8_t nl[32];
        memcpy(nl, rr, 32);
        for (int i = 0; i < 32; i++) rr[i] = l[i] ^ pout[i];
        memcpy(l, nl, 32);
    }
    uint8_t pre[64];
    memcpy(pre, rr, 32); memcpy(pre + 32, l, 32); // note R||L swap before FP
    uint8_t fp[64];
    permute(pre, fp, FP, 64);
    bits_to_bytes(fp, out8, 64);
}

// ======================= hash0 =======================
#define MASK64 0xFFFFFFFFFFFFFFFFULL
static const int PI[35] = {
 0x0F,0x17,0x1B,0x1D,0x1E,0x27,0x2B,0x2D,0x2E,0x33,0x35,0x39,0x36,0x3A,0x3C,0x47,0x4B,0x4D,
 0x4E,0x53,0x55,0x56,0x59,0x5A,0x5C,0x63,0x65,0x66,0x69,0x6A,0x6C,0x71,0x72,0x74,0x78};

static inline int mod64(int v){ int m = v % 64; return m < 0 ? m + 64 : m; }
static inline int six_bit(uint64_t c, int n){ return (int)((c >> mod64(42 - 6*n)) & 0x3F); }
static inline uint64_t pushback6(uint64_t c, int z, int n){
    int sh = mod64(42 - 6*n);
    uint64_t masked = ((uint64_t)(z & 0x3F)) << sh;
    uint64_t eraser = ((uint64_t)0x3F << sh) & MASK64;
    return (c & (~eraser & MASK64)) | masked;
}
static uint64_t swap_z_values(uint64_t c){
    uint64_t newz = 0;
    for (int i = 0; i < 8; i++) newz = pushback6(newz, six_bit(c, i), 7 - i);
    return (newz | (c & 0xFFFF000000000000ULL)) & MASK64;
}
static uint64_t ck(int i, int j, uint64_t z){
    if (i == 1 && j == -1) return z;
    if (j == -1) return ck(i - 1, i - 2, z);
    if (six_bit(z, i) == six_bit(z, j)) {
        uint64_t newz = 0;
        for (int c = 0; c < 4; c++) { int val = six_bit(z, c); newz = pushback6(newz, (c == i) ? j : val, c); }
        return ck(i, j - 1, newz);
    }
    return ck(i, j - 1, z);
}
static uint64_t check_(uint64_t z){
    uint64_t ck1 = ck(3, 2, z) & 0x00000000FFFFFF000000ULL;
    uint64_t ck2 = ck(3, 2, (z << 24) & MASK64) & 0x00000000FFFFFF000000ULL;
    return (ck1 | (ck2 >> 24)) & MASK64;
}
static void permute_groups(int p, uint64_t z, int l, int r, int groups[8]){
    for (int i = 0; i < 8; i++) {
        int pn = (p >> i) & 1;
        if (pn) { groups[i] = (six_bit(z, l) + 1) & 0x3F; l++; }
        else    { groups[i] = six_bit(z, r) & 0x3F; r++; }
    }
}
void iclass_hash0(uint64_t crypted_csn, uint8_t out[8]){
    uint64_t c = swap_z_values(crypted_csn);
    int x = (int)((c >> 56) & 0xFF);
    int y = (int)((c >> 48) & 0xFF);
    uint64_t zp = 0;
    for (int n = 0; n < 4; n++) {
        int zn = six_bit(c, n), zn4 = six_bit(c, n + 4);
        zp = pushback6(zp, (zn % (63 - n)) + n, n);
        zp = pushback6(zp, (zn4 % (64 - n)) + n, n + 4);
    }
    uint64_t z_caret = check_(zp);
    int p = PI[x % 35];
    if (x & 1) p = (~p) & 0xFF;
    int groups[8];
    permute_groups(p, z_caret, 0, 4, groups);
    uint64_t z_tilde = 0;
    for (int g = 0; g < 8; g++) z_tilde = (z_tilde << 6) | (uint64_t)(groups[g] & 0x3F);
    for (int i = 0; i < 8; i++) {
        int ki = (y << (7 - i)) & 0x80;
        int zt_i = (six_bit(z_tilde, i) << 1) & 0xFF;
        int p_i = (p >> i) & 1;
        if (ki) {
            ki |= (~zt_i) & 0x7E;
            ki |= p_i & 1;
            ki = (ki + 1) & 0xFF;
        } else {
            ki |= zt_i & 0x7E;
            ki |= (~p_i) & 1;
        }
        out[i] = (uint8_t)(ki & 0xFF);
    }
}

void iclass_diversify_key(const uint8_t csn[8], const uint8_t master_key[8], uint8_t out[8]){
    uint8_t crypted[8];
    des_block(master_key, csn, crypted, 0);
    uint64_t v = 0; for (int i = 0; i < 8; i++) v = (v << 8) | crypted[i];
    iclass_hash0(v, out);
}

// ======================= hash1 / hash2 (Elite) =======================
static inline int rr8(int v){ return ((v >> 1) | ((v & 1) << 7)) & 0xFF; }
static inline int rl8(int v){ return ((v << 1) | ((v & 0x80) >> 7)) & 0xFF; }
static inline int swap_nib(int v){ return (((v >> 4) & 0xFF) | ((v & 0xFF) << 4)) & 0xFF; }

void iclass_hash1(const uint8_t csn[8], uint8_t out[8]){
    int k[8] = {0};
    for (int i = 0; i < 8; i++) k[0] ^= csn[i];
    int sum = 0; for (int i = 0; i < 8; i++) sum += csn[i];
    k[1] = sum & 0xFF;
    k[2] = rr8(swap_nib((csn[2] + k[1]) & 0xFF));
    k[3] = rl8(swap_nib((csn[3] + k[0]) & 0xFF));
    k[4] = (-rr8((csn[4] + k[2]) & 0xFF)) & 0xFF;
    k[5] = (-rl8((csn[5] + k[3]) & 0xFF)) & 0xFF;
    k[6] = rr8((csn[6] + (k[4] ^ 0x3C)) & 0xFF);
    k[7] = rl8((csn[7] + (k[5] ^ 0xC3)) & 0xFF);
    for (int i = 0; i < 8; i++) out[i] = (uint8_t)(k[i] & 0x7F);
}

static void permutekey_rev(const uint8_t key[8], uint8_t dest[8]){
    for (int i = 0; i < 8; i++) {
        int v = 0;
        for (int j = 0; j < 8; j++) {
            int kb = key[j];
            v |= (((kb & (0x80 >> i)) >> (7 - i)) & 1) << (7 - j);
        }
        dest[7 - i] = (uint8_t)v;
    }
}
static void rk(const uint8_t key[8], int n, uint8_t out[8]){
    memcpy(out, key, 8);
    for (int s = 0; s < n; s++) for (int i = 0; i < 8; i++) out[i] = (uint8_t)rl8(out[i]);
}
static void des_enc_iclass(const uint8_t iclass_key[8], const uint8_t data[8], uint8_t out[8]){
    uint8_t dk[8]; permutekey_rev(iclass_key, dk); des_block(dk, data, out, 0);
}
static void des_dec_iclass(const uint8_t iclass_key[8], const uint8_t data[8], uint8_t out[8]){
    uint8_t dk[8]; permutekey_rev(iclass_key, dk); des_block(dk, data, out, 1);
}

void iclass_hash2(const uint8_t custom_key[8], uint8_t table[128]){
    uint8_t neg[8]; for (int i = 0; i < 8; i++) neg[i] = (uint8_t)(~custom_key[i]);
    uint8_t z[8][8], y[8][8];
    des_enc_iclass(custom_key, neg, z[0]);
    des_dec_iclass(z[0], neg, y[0]);
    for (int i = 1; i < 8; i++) {
        uint8_t tmp[8]; rk(custom_key, i, tmp);
        des_dec_iclass(tmp, z[i-1], z[i]);
        des_enc_iclass(tmp, y[i-1], y[i]);
    }
    for (int i = 0; i < 8; i++) { memcpy(table + i*16, y[i], 8); memcpy(table + 8 + i*16, z[i], 8); }
}

void iclass_elite_diversify_key(const uint8_t csn[8], const uint8_t custom_key[8], uint8_t out[8]){
    uint8_t table[128]; iclass_hash2(custom_key, table);
    uint8_t idx[8]; iclass_hash1(csn, idx);
    uint8_t picked[8]; for (int i = 0; i < 8; i++) picked[i] = table[idx[i]];
    uint8_t key_sel[8]; permutekey_rev(picked, key_sel);
    iclass_diversify_key(csn, key_sel, out);
}

// ======================= successor / doMAC =======================
static const uint8_t OPT_LUT[256] = {
 0,3,2,1,2,3,0,1,4,7,7,4,6,7,5,4, 1,2,3,0,2,3,0,1,5,6,6,5,6,7,5,4,
 6,5,4,7,4,5,6,7,6,5,5,6,4,5,7,6, 7,4,5,6,4,5,6,7,7,4,4,7,4,5,7,6,
 6,5,4,7,4,5,6,7,2,1,1,2,0,1,3,2, 3,0,1,2,0,1,2,3,7,4,4,7,4,5,7,6,
 0,3,2,1,2,3,0,1,0,3,3,0,2,3,1,0, 5,6,7,4,6,7,4,5,5,6,6,5,6,7,5,4,
 2,1,0,3,0,1,2,3,6,5,5,6,4,5,7,6, 3,0,1,2,0,1,2,3,7,4,4,7,4,5,7,6,
 2,1,0,3,0,1,2,3,2,1,1,2,0,1,3,2, 3,0,1,2,0,1,2,3,3,0,0,3,0,1,3,2,
 4,7,6,5,6,7,4,5,0,3,3,0,2,3,1,0, 1,2,3,0,2,3,0,1,5,6,6,5,6,7,5,4,
 4,7,6,5,6,7,4,5,4,7,7,4,6,7,5,4, 1,2,3,0,2,3,0,1,1,2,2,1,2,3,1,0};

typedef struct { int l, r, b, t; } icstate;

static void successor(const uint8_t k[8], icstate* s, int y){
    int tt = s->t & 0xC533;
    tt ^= (tt >> 1) & 0xFFFF;
    tt ^= (tt >> 4) & 0xFFFF;
    tt ^= (tt >> 10) & 0xFFFF;
    tt ^= (tt >> 8) & 0xFFFF;
    int tt_bit = tt & 1;
    int new_t = ((s->t >> 1) | (((tt_bit ^ (s->r >> 7) ^ (s->r >> 3)) & 1) << 15)) & 0xFFFF;
    int opt_b = (s->b ^ (s->b >> 6) ^ (s->b >> 5) ^ (s->b >> 4)) & 1;
    int new_b = ((s->b >> 1) | ((opt_b ^ (s->r & 1)) << 7)) & 0xFF;
    int lut = OPT_LUT[s->r & 0xFF];
    int sel = lut & 0x04;
    sel |= (lut ^ ((tt_bit ^ y) << 1)) & 0x02;
    sel |= (lut ^ tt_bit) & 0x01;
    int r_old = s->r;
    int new_r = ((k[sel] ^ new_b) + s->l) & 0xFF;
    int new_l = (new_r + r_old) & 0xFF;
    s->t = new_t; s->b = new_b; s->r = new_r; s->l = new_l;
}

void iclass_do_mac(const uint8_t cc_nr[12], const uint8_t div_key[8], uint8_t mac[4]){
    icstate s;
    s.l = ((div_key[0] ^ 0x4C) + 0xEC) & 0xFF;
    s.r = ((div_key[0] ^ 0x4C) + 0x21) & 0xFF;
    s.b = 0x4C; s.t = 0xE012;
    for (int i = 0; i < 12; i++) {
        int b = cc_nr[i];
        for (int j = 0; j < 8; j++) { successor(div_key, &s, b & 1); b >>= 1; }
    }
    for (int i = 0; i < 4; i++) {
        int bout = 0;
        bout |= (s.r & 0x4) >> 2; successor(div_key, &s, 0);
        bout |= (s.r & 0x4) >> 1; successor(div_key, &s, 0);
        bout |= (s.r & 0x4);      successor(div_key, &s, 0);
        bout |= (s.r & 0x4) << 1; successor(div_key, &s, 0);
        bout |= (s.r & 0x4) << 2; successor(div_key, &s, 0);
        bout |= (s.r & 0x4) << 3; successor(div_key, &s, 0);
        bout |= (s.r & 0x4) << 4; successor(div_key, &s, 0);
        bout |= (s.r & 0x4) << 5;
        if (i < 3) successor(div_key, &s, 0);
        mac[i] = (uint8_t)(bout & 0xFF);
    }
}

#ifdef ICLASS_DEBUG
void iclass_des_debug(const uint8_t key[8], const uint8_t in[8], uint8_t out[8], int dec){ des_block(key,in,out,dec); }
#endif

void iclass_with_des_parity(const uint8_t in8[8], uint8_t out8[8]){
    for (int i = 0; i < 8; i++) {
        int b = in8[i] & 0xFE;
        int ones = 0; for (int j = 1; j < 8; j++) ones += (b >> j) & 1;
        if ((ones & 1) == 0) b |= 1;
        out8[i] = (uint8_t)b;
    }
}

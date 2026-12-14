// Host KAT for jlr.c (scalar path). NOT in the APK build. Verifies the FIPS-197 AES vector,
// encipher/decipher round-trip, the key_from_x structure, and a windowed sweep recovery (synthetic X).
#include "jlr.h"
#include <stdio.h>
#include <string.h>

static void key_from_x(uint32_t x, uint8_t key[16]) {
    uint8_t xb[4] = {(uint8_t)(x>>24),(uint8_t)(x>>16),(uint8_t)(x>>8),(uint8_t)x};
    for (int i=0;i<4;i++){ key[i]=xb[i]; key[4+i]=(uint8_t)~xb[i]; key[8+i]=(uint8_t)~xb[i]; key[12+i]=xb[i]; }
}
static void plain_bytes(uint8_t btn, uint32_t cnt, uint32_t serial, uint8_t out[8]) {
    out[0]=btn; out[1]=(cnt>>16)&0xFF; out[2]=(cnt>>8)&0xFF; out[3]=cnt&0xFF;
    out[4]=(serial>>24)&0xFF; out[5]=(serial>>16)&0xFF; out[6]=(serial>>8)&0xFF; out[7]=serial&0xFF;
}

int main(void) {
    int fails = 0;
    // 1. FIPS-197 AES-128 self-check (via a full-zero-IV single block through jlr_aes_block).
    uint8_t fkey[16], fpt[16], frk[176], fgot[16];
    uint8_t fwant[16] = {0x69,0xc4,0xe0,0xd8,0x6a,0x7b,0x04,0x30,0xd8,0xcd,0xb7,0x80,0x70,0xb4,0xc5,0x5a};
    for (int i=0;i<16;i++){ fkey[i]=(uint8_t)i; fpt[i]=(uint8_t)(i*0x11); }
    jlr_aes128_expand(fkey, frk); jlr_aes_block(frk, fpt, fgot);
    int ok = memcmp(fgot, fwant, 16) == 0;
    printf("[AES FIPS-197] %s\n", ok?"ok":"FAIL"); if(!ok) fails++;

    // 2. key_from_x structure: key must be X||~X||~X||X (synthetic X — no real car key in-tree)
    uint32_t X = 0x12345678u;
    uint8_t key[16], want[16];
    key_from_x(X, key);
    { uint8_t xb[4]={0x12,0x34,0x56,0x78};
      for (int i=0;i<4;i++){ want[i]=xb[i]; want[4+i]=(uint8_t)~xb[i]; want[8+i]=(uint8_t)~xb[i]; want[12+i]=xb[i]; } }
    ok = memcmp(key, want, 16) == 0;
    printf("[key_from_x structure] %s\n", ok?"ok":"FAIL"); if(!ok) fails++;

    // 3. encipher/decipher round-trip (synthetic fob id), all three buttons
    uint32_t serial = 0x11223344u;
    for (int bi=0; bi<3; bi++) {
        uint8_t btn = (uint8_t)(1 << bi); // 1,2,4
        uint8_t plain[8], payload[8], back[8];
        plain_bytes(btn, 1000002, serial, plain);
        jlr_encipher(key, plain, payload);
        jlr_decipher(key, payload, back);
        ok = memcmp(plain, back, 8) == 0;
        printf("[round-trip btn=%u] %s\n", btn, ok?"ok":"FAIL"); if(!ok) fails++;
    }

    // 4. windowed 2^32 sweep: recover X from two real-structured payloads (counter, counter+2)
    uint8_t p1[8], p2[8], c1[8], c2[8];
    plain_bytes(0x02, 500000, serial, p1); jlr_encipher(key, p1, c1);
    plain_bytes(0x02, 500002, serial, p2); jlr_encipher(key, p2, c2);
    uint16_t folded = (uint16_t)(((serial>>16)&0xFFFF) ^ (serial&0xFFFF));
    volatile int cancel=0; volatile uint64_t scanned=0;
    uint32_t target = X, window = 500;
    int64_t found = jlr_sweep(c1, folded, c2, 1, target-window, 2*window, 4, &cancel, &scanned);
    ok = (found == (int64_t)target);
    printf("[sweep window] found=%08llx (want %08x) [%s] scanned=%llu\n",
           (unsigned long long)found, target, ok?"ok":"FAIL", (unsigned long long)scanned);
    if(!ok) fails++;

    printf(fails ? "KAT FAIL\n" : "KAT PASS\n");
    return fails ? 1 : 0;
}

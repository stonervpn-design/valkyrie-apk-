// Host KAT for iclass.c. NOT in the APK build. Verifies the published loclass vectors
// (the same ones iclass_crypto.py::self_test checks).
#include "iclass.h"
#include <stdio.h>
#include <string.h>

static int eq(const char* name, const uint8_t* got, const char* wanthex, int n) {
    uint8_t want[128];
    for (int i = 0; i < n; i++) sscanf(wanthex + 2*i, "%2hhx", &want[i]);
    int ok = memcmp(got, want, n) == 0;
    printf("[%s] %s", name, ok ? "ok" : "FAIL got=");
    if (!ok) { for (int i = 0; i < n; i++) printf("%02x", got[i]); }
    printf("\n");
    return ok;
}
static void hx(const char* s, uint8_t* o, int n){ for (int i=0;i<n;i++) sscanf(s+2*i,"%2hhx",&o[i]); }

int main(void) {
    int fails = 0;
    uint8_t out[8], csn[8], master[8], div[8], mac[4], table[128];

    iclass_hash0(0x0102030405060708ULL, out);
    if (!eq("hash0", out, "0bdd6512073c460a", 8)) fails++;

    hx("01020304f7ff12e0", csn, 8);
    iclass_hash1(csn, out);
    if (!eq("hash1", out, "7e722f402d025142", 8)) fails++;

    uint8_t kcus[8]; hx("5b7c62c491c11b39", kcus, 8);
    iclass_hash2(kcus, table);
    const char* wt =
      "f13559a10d5a267f18600b968ac025c1bfa13bb0ff852875f21fc68f0e748f21"
      "147a5516c8a97db3130c5dc9318da9b2a356830f557ede457121d26dc1571c9c"
      "782f6451427b6430fa265176d3e0fbb6319fbf2f7e4f94b4bd4f7591e31beb42"
      "3f886fb86c2c930d692cd5203cc161954308a02ffeb326d7980b347b4770a0ab";
    if (!eq("hash2", table, wt, 128)) fails++;

    uint8_t raw[8]; hx("aea684a6dab23278", raw, 8);
    iclass_with_des_parity(raw, master);
    hx("8bac601f53b8ed11", csn, 8);
    iclass_diversify_key(csn, master, div);
    if (!eq("diversify row0", div, "0204060801030507", 8)) fails++;
    hx("b6ddd1adaa156f29", csn, 8);
    iclass_diversify_key(csn, master, div);
    if (!eq("diversify rowlast", div, "0103050207040608", 8)) fails++;

    uint8_t ccnr[12], dk[8];
    hx("feffffffffffffff00000000", ccnr, 12);
    hx("e033ca419aee43f9", dk, 8);
    iclass_do_mac(ccnr, dk, mac);
    if (!eq("do_mac", mac, "1d49c9da", 4)) fails++;

    printf(fails ? "KAT FAIL\n" : "KAT PASS\n");
    return fails ? 1 : 0;
}

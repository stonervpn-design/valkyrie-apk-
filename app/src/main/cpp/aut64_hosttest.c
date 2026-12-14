// Host KAT for aut64.c. NOT in the APK build.
//   ./a.out <packed16hex> <block8hex>   -> prints "enc=<hex> dec=<hex> rt=<ok|FAIL>"
// A Python driver (the proven aut64.py reference) checks enc; rt verifies decrypt(encrypt(x))==x.
#include "aut64.h"
#include <stdio.h>
#include <string.h>

static int hx(const char* s, uint8_t* o, int n) {
    for (int i = 0; i < n; i++) { if (sscanf(s + 2*i, "%2hhx", &o[i]) != 1) return 0; }
    return 1;
}
int main(int argc, char** argv) {
    if (argc != 3) { fprintf(stderr, "usage: %s packed16hex block8hex\n", argv[0]); return 2; }
    uint8_t packed[16], block[8], orig[8];
    if (!hx(argv[1], packed, 16) || !hx(argv[2], block, 8)) { fprintf(stderr, "bad hex\n"); return 2; }
    memcpy(orig, block, 8);
    struct aut64_key key;
    if (aut64_unpack(&key, packed) != AUT64_OK) { printf("INVALID_KEY\n"); return 1; }
    if (aut64_encrypt(&key, block) != AUT64_OK) { printf("ENC_ERR\n"); return 1; }
    printf("enc=");
    for (int i = 0; i < 8; i++) printf("%02x", block[i]);
    if (aut64_decrypt(&key, block) != AUT64_OK) { printf(" DEC_ERR\n"); return 1; }
    printf(" dec=");
    for (int i = 0; i < 8; i++) printf("%02x", block[i]);
    printf(" rt=%s\n", memcmp(block, orig, 8) == 0 ? "ok" : "FAIL");
    return 0;
}

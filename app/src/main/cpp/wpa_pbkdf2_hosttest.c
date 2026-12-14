// Host KAT harness for wpa_pbkdf2 (scalar path). NOT in the APK build.
//   ./a.out <password> <salt> <iterations> <dkLen>
// prints the PBKDF2-HMAC-SHA1 result as lowercase hex. A Python driver (hashlib) checks it.
#include "wpa_pbkdf2.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

int main(int argc, char** argv) {
    if (argc != 5) { fprintf(stderr, "usage: %s pw salt iters dklen\n", argv[0]); return 2; }
    const char* pw = argv[1];
    const char* salt = argv[2];
    uint32_t iters = (uint32_t)strtoul(argv[3], NULL, 10);
    size_t dklen = (size_t)strtoul(argv[4], NULL, 10);
    uint8_t out[64];
    if (dklen > sizeof out) dklen = sizeof out;
    wpa_pbkdf2_hmac_sha1((const uint8_t*)pw, strlen(pw), (const uint8_t*)salt, strlen(salt),
                         iters, out, dklen);
    for (size_t i = 0; i < dklen; i++) printf("%02x", out[i]);
    printf("\n");
    return 0;
}

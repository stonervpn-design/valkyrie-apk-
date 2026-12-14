// Host KAT for dst80.c. NOT in the APK build. Verifies the 4 published rqu1 gist vectors.
#include "dst80.h"
#include <stdio.h>

int main(void) {
    struct { uint64_t keyl, keyr, chal; uint32_t exp; } v[] = {
        {0x0000000000ULL, 0x0000000000ULL, 0xC212345678ULL, 0xCEEA8F},
        {0xAAAAAAAAAAULL, 0x0000000000ULL, 0xC212345678ULL, 0x28603A},
        {0x0000000000ULL, 0xAAAAAAAAAAULL, 0xC212345678ULL, 0x953D0A},
        {0xAAAAAAAAAAULL, 0xAAAAAAAAAAULL, 0xC212345678ULL, 0xC06085},
    };
    int fails = 0;
    for (int i = 0; i < 4; i++) {
        uint32_t got = dst80_response(v[i].keyl, v[i].keyr, v[i].chal);
        int ok = (got == v[i].exp);
        printf("  keyl=%010llX keyr=%010llX chal=%010llX -> %06X (want %06X) [%s]\n",
               (unsigned long long)v[i].keyl, (unsigned long long)v[i].keyr,
               (unsigned long long)v[i].chal, got, v[i].exp, ok?"ok":"FAIL");
        if (!ok) fails++;
    }
    printf(fails ? "KAT FAIL\n" : "KAT PASS\n");
    return fails ? 1 : 0;
}

// Host KAT for dst40.c. NOT in the APK build. Verifies the published jok40/dst40 vectors + a
// windowed two-pair crack recovery (same checks as dst40.py::_selftest).
#include "dst40.h"
#include <stdio.h>

int main(void) {
    struct { uint64_t key, chal; uint32_t exp; } v[] = {
        {0x0000260000ULL, 0x1ULL, 0x5CA1BA},
        {0x0000260000ULL, 0x2ULL, 0x07F2C0},
        {0x7991F53219ULL, 0x1ULL, 0xCD6504},
        {0x7991F53219ULL, 0x2ULL, 0xDF2F1D},
    };
    int fails = 0;
    for (int i = 0; i < 4; i++) {
        uint32_t got = dst40_sign(v[i].chal, v[i].key);
        int ok = (got == v[i].exp);
        printf("  key=%010llX chal=%010llX -> %06X (want %06X) [%s]\n",
               (unsigned long long)v[i].key, (unsigned long long)v[i].chal, got, v[i].exp, ok?"ok":"FAIL");
        if (!ok) fails++;
    }
    // Two-pair windowed recovery of 0x0000260000.
    uint64_t target = 0x0000260000ULL, window = 300;
    volatile int cancel = 0; volatile uint64_t scanned = 0;
    int64_t found = dst40_crack(0x1ULL, 0x5CA1BA, 0x2ULL, 0x07F2C0, 1,
                                target - window, 2 * window, 2, &cancel, &scanned);
    int ok = (found == (int64_t)target);
    printf("  crack() window -> %010llX (want %010llX) [%s] scanned=%llu\n",
           (unsigned long long)found, (unsigned long long)target, ok?"ok":"FAIL",
           (unsigned long long)scanned);
    if (!ok) fails++;
    printf(fails ? "KAT FAIL\n" : "KAT PASS\n");
    return fails ? 1 : 0;
}

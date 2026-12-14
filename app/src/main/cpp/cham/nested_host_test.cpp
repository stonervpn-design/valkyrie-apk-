// Nested solver round-trip KAT.
//
// For a chosen key K we synthesize nested-acquire samples exactly as a real tag would
// (run crapto1 FORWARD: encrypt the tag's clear target nonce under K to get nt_enc and
// the 3 transmitted parity bits), inject a small PRNG-distance jitter the solver is NOT
// told about, then hand the samples to nested_recover and assert it recovers K.
//
// The recovery itself is genuine cryptanalysis (lfsr_recovery32 + rollback + candidate
// intersection over a parity-filtered distance window), not a lookup, so this exercises
// real key recovery.
//
// Two samples uniquely recover ordinary keys. The well-known weak default key
// FFFFFFFFFFFF produces a handful of genuine Crypto1 aliases from two samples (a real
// property of that key, not a solver defect); a third sample collapses it to unique --
// both are shown below, and in the field the caller also validates candidates by auth.
#include "signal/nested.h"

#include <cstdio>
#include <cstdint>

extern "C" {
#include "signal/crapto1/crapto1.h"
}

using namespace onyx;

static int fails = 0;
#define CHECK(c) do{ if(!(c)){ printf("FAIL %d: %s\n", __LINE__, #c); fails++; } }while(0)

// ODD parity bit, same convention MIFARE transmits (matches nested.cpp).
static uint8_t oddparity8(uint8_t b) {
  b ^= (uint8_t)(b >> 4);
  b ^= (uint8_t)(b >> 2);
  b ^= (uint8_t)(b >> 1);
  return (uint8_t)((b & 1u) ^ 1u);
}

// Forward-synthesize one nested sample under known key K.
//   clear target nonce  nt   = prng_successor(nt1, actual_dist)
//   first keystream word ks1  = crypto1_word(K, uid ^ nt, 0)      (tag encrypting its nonce)
//   encrypted nonce      nt2  = nt ^ ks1
//   parity bit i (0..2)       = oddparity(clear byte i) ^ ks1 bit (24 - 8*(i+1))
static ChNestedSet make_set(uint64_t K, uint32_t uid, uint32_t nt1, int actual_dist) {
  uint32_t nt  = prng_successor(nt1, (uint32_t)actual_dist);
  struct Crypto1State* s = crypto1_create(K);
  uint32_t ks1 = crypto1_word(s, uid ^ nt, 0);
  crypto1_destroy(s);

  uint32_t nt2 = nt ^ ks1;
  uint8_t  par = 0;
  for (int i = 0; i < 3; ++i) {
    uint8_t clear_byte = (uint8_t)(nt >> (24 - 8 * i));
    uint8_t ks_bit     = (uint8_t)((ks1 >> (24 - 8 * (i + 1))) & 1u);
    uint8_t p          = (uint8_t)(oddparity8(clear_byte) ^ ks_bit);
    par |= (uint8_t)(p << i);
  }

  ChNestedSet set;
  set.nt1 = nt1;
  set.nt2 = nt2;
  set.par = par;
  return set;
}

// Run one recovery case. The solver receives only the NOMINAL dist; the real samples
// sit at dist+jitter, so it must sweep the window and lean on parity to lock on.
static void run(const char* label, uint64_t K, uint32_t uid, uint32_t dist,
                const uint32_t* nt1s, const int* jits, int nsets, bool expect_unique) {
  ChNestedSet sets[4];
  for (int i = 0; i < nsets; ++i)
    sets[i] = make_set(K, uid, nt1s[i], (int)dist + jits[i]);

  uint64_t keys[32] = {0};
  int n = nested_recover(uid, dist, sets, nsets, keys, 32);

  bool found = false;
  for (int i = 0; i < n; ++i)
    if (keys[i] == K) found = true;

  printf("  %-26s K=%012llX  %d set(s) -> %2d candidate(s)  %s\n",
         label, (unsigned long long)K, nsets, n, found ? "[K RECOVERED]" : "[MISS]");

  CHECK(n >= 1);                       // something recovered
  CHECK(found);                        // and it is the real key
  if (expect_unique) CHECK(n == 1);    // unique after intersection
  else               CHECK(n <= 16);   // weak default key: a small alias set
}

// Forward-synthesize one static-nested sample: clear target nonce = prng_successor(nt1, dist)
// for the fixed static nonce nt1, encrypted under known key K.
static ChStaticNestedSet make_static_set(uint64_t K, uint32_t uid, uint32_t nt1, int dist) {
  uint32_t ntp = prng_successor(nt1, (uint32_t)dist);
  struct Crypto1State* s = crypto1_create(K);
  uint32_t ks1 = crypto1_word(s, uid ^ ntp, 0);
  crypto1_destroy(s);
  ChStaticNestedSet set; set.nt1 = nt1; set.nt2 = ntp ^ ks1; return set;
}

// Static-nested recovery case. Samples sit at the fixed static distances (160, 320, ...);
// the solver derives them from the static nonce, so there is no jitter/parity to sweep.
static void run_static(const char* label, uint64_t K, uint32_t uid, uint32_t nt1,
                       uint8_t keyType, int nsets, bool expect_unique) {
  ChStaticNestedSet sets[4];
  // gen2 (0x009080A2) KEY_B starts at 161; everything else at 160. Then +160 per sample.
  int dist = (nt1 == 0x009080A2u && keyType == 0x61) ? 161 : 160;
  for (int i = 0; i < nsets; ++i) { sets[i] = make_static_set(K, uid, nt1, dist); dist += 160; }

  uint64_t keys[32] = {0};
  int n = static_nested_recover(uid, keyType, sets, nsets, keys, 32);
  bool found = false;
  for (int i = 0; i < n; ++i) if (keys[i] == K) found = true;
  printf("  %-26s K=%012llX  %d set(s) -> %2d candidate(s)  %s\n",
         label, (unsigned long long)K, nsets, n, found ? "[K RECOVERED]" : "[MISS]");
  CHECK(n >= 1);
  CHECK(found);
  if (expect_unique) CHECK(n == 1); else CHECK(n <= 16);
}

int main(void) {
  printf("nested solver KAT (plain nested, PRNG_WEAK)\n");

  const uint32_t nA[3] = {0x50E7C2A1, 0x9B2D41F0, 0x33445566};
  const int      jA[3] = {+3, +5, +2};
  const uint32_t nB[2] = {0x1234ABCD, 0x77EE33AA};
  const int      jB[2] = {0, +7};
  const uint32_t nC[2] = {0x01200145, 0xA1B2C3D4};
  const int      jC[2] = {+2, +4};
  const uint32_t nD[2] = {0x0BADF00D, 0xFEEDFACE};
  const int      jD[2] = {+6, +1};

  // Ordinary keys: two samples recover a unique key.
  run("ordinary key #1",          0xA0B1C2D3E4F5ULL, 0x11223344, 200, nB, jB, 2, true);
  run("ordinary key #2",          0x123456789ABCULL, 0xDEADBEEF, 176, nD, jD, 2, true);
  run("all-zero key",             0x000000000000ULL, 0x9C599B32, 128, nC, jC, 2, true);

  // Weak default key FFFFFFFFFFFF: two samples leave a small alias set ...
  run("default key (2 samples)",  0xFFFFFFFFFFFFULL, 0xCAFEBABE, 160, nA, jA, 2, false);
  // ... a third sample collapses it to the unique key.
  run("default key (3 samples)",  0xFFFFFFFFFFFFULL, 0xCAFEBABE, 160, nA, jA, 3, true);

  printf("static-nested KAT (PRNG_STATIC)\n");
  run_static("st gen1 ordinary",   0xA0B1C2D3E4F5ULL, 0x11223344, 0x01200145, 0x60, 2, true);
  run_static("st gen2 KEY_A",      0x123456789ABCULL, 0xDEADBEEF, 0x009080A2, 0x60, 2, true);
  run_static("st gen2 KEY_B",      0x0102030405FFULL, 0xCAFED00D, 0x009080A2, 0x61, 2, true);
  run_static("st gen1 all-zero",   0x000000000000ULL, 0x9C599B32, 0x01200145, 0x60, 2, true);

  int checks = 5 * 3 + 4 * 3;
  if (!fails) printf("ALL PASS  (9 cases, %d checks)\n", checks);
  else        printf("nested KAT FAILED  (%d of %d checks failed)\n", fails, checks);
  return fails ? 1 : 0;
}

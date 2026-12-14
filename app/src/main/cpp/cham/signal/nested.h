// On-device MIFARE Classic *nested* key-recovery solver (plain nested, PRNG_WEAK tags).
//
// Consumes already-parsed acquire data (BLE wire parsing lives elsewhere) and produces
// candidate 48-bit sector keys using only the vendored crapto1 (src/signal/crapto1).
// Board-independent: no Arduino / BLE / PSRAM. Compiles with g++ -std=c++17.
//
// Not for hardnested or static-encrypted nonces -- those need a different attack.
#ifndef ONYX_NESTED_H
#define ONYX_NESTED_H

#include <stdint.h>

namespace onyx {

// One nested-acquire sample (mirrors the CH_MF1_NESTED_ACQUIRE / ChNestedSet wire struct):
//   nt1 : reference tag nonce, recovered *in clear* via the known key (PRNG seed).
//   nt2 : target-sector tag nonce as received *encrypted* (nt_enc).
//   par : 3 transmitted (encrypted) parity bits for nt2 bytes 0..2 in bits 0..2.
struct ChNestedSet { uint32_t nt1, nt2; uint8_t par; };

// Recover candidate target-sector keys from >=2 nested samples.
//   uid      : tag UID (big-endian word, same value used during authentication).
//   dist     : nominal PRNG distance nt1 -> target nonce (from CH_MF1_DETECT_NT_DIST).
//   sets     : array of nsets samples; >=2 are needed to collapse to a unique key.
//   keys_out : caller buffer receiving up to max_keys recovered 48-bit keys.
// Returns the number of candidate keys written (0 on failure). The caller validates
// each candidate by attempting a real authentication.
int nested_recover(uint32_t uid, uint32_t dist, const ChNestedSet* sets, int nsets,
                   uint64_t* keys_out, int max_keys);

// One static-nested sample (CH_MF1_STATIC_NESTED_ACQUIRE / PRNG_STATIC tags):
//   nt1 : the tag's fixed static nonce (0x01200145 gen1, or 0x009080A2 gen2).
//   nt2 : target-sector tag nonce received encrypted (nt_enc).
struct ChStaticNestedSet { uint32_t nt1, nt2; };

// Recover candidate target-sector keys from static-PRNG nested samples. Ports the
// ChameleonUltra staticnested.c: the clear target nonce is a known PRNG distance from
// the fixed static nonce (160 for gen1; 160/161 by key type for gen2), incremented by
// 160 per successive sample, so no parity sweep is needed. keyType is the MIFARE auth
// byte of the TARGET key (0x60 = KEY_A, 0x61 = KEY_B). Returns candidates written; the
// caller validates each by auth. Returns 0 on an unrecognised static nonce.
int static_nested_recover(uint32_t uid, uint8_t keyType, const ChStaticNestedSet* sets,
                          int nsets, uint64_t* keys_out, int max_keys);

} // namespace onyx

#endif // ONYX_NESTED_H

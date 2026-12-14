// HID iClass / Picopass legacy crypto: key diversification (standard + Elite) + CHECK-command MAC.
// Faithful port of keeloq-crack/onyx iclass_crypto.py (Proxmark3 loclass; Garcia et al. WOOT'11).
// Cipher math only — no card RF path. See iclass.c header for the honest limit.
#ifndef ICLASS_H
#define ICLASS_H
#include <stdint.h>

// hash0: diversify the 8-byte DES(master,csn) result (as a big-endian u64) into the 8-byte div key.
void iclass_hash0(uint64_t crypted_csn, uint8_t out[8]);

// Standard Security: div_key = hash0(DES_ECB_encrypt(master_key, csn)).
void iclass_diversify_key(const uint8_t csn[8], const uint8_t master_key[8], uint8_t out[8]);

// Elite hash1: pick 8 indices (0..0x7F) into the hash2 keytable for a given csn.
void iclass_hash1(const uint8_t csn[8], uint8_t out[8]);

// Elite hash2: expand an 8-byte dealer custom key into the 128-byte keytable.
void iclass_hash2(const uint8_t custom_key[8], uint8_t table[128]);

// Elite Security full diversification: hash2 -> keytable, hash1 -> indices, permute, then diversify.
void iclass_elite_diversify_key(const uint8_t csn[8], const uint8_t custom_key[8], uint8_t out[8]);

// CHECK-command MAC: 12-byte reader challenge||nonce + 8-byte div key -> 4-byte MAC.
void iclass_do_mac(const uint8_t cc_nr[12], const uint8_t div_key[8], uint8_t mac[4]);

// Set odd DES parity on each byte (needed on the published HID default key before use).
void iclass_with_des_parity(const uint8_t in8[8], uint8_t out8[8]);

#endif

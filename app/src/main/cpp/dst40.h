// Texas Instruments DST40 challenge-response cipher (40-bit key, 40-bit challenge, 24-bit signature).
// Faithful C port of keeloq-crack/dst40.py (itself a port of jok40/dst40, cross-validated vs an FPGA
// core). ~192 iterations of a 2-bit Feistel round, key clocked as a 40-bit LFSR (taps 0,2,19,21)
// every third round. Used in first-gen vehicle immobilisers / ExxonMobil Speedpass (Bono et al. 2005).
#ifndef DST40_H
#define DST40_H
#include <stdint.h>

// 24-bit DST40 signature for a 40-bit challenge under a 40-bit key. Argument order matches the C ref.
uint32_t dst40_sign(uint64_t challenge, uint64_t key);

// Brute-force recover a 40-bit key from challenge/response pair(s), over [key_start, key_start+count).
// With a second pair (has2=1) the key is pinned uniquely (one 24-bit response leaves ~2^16 candidates).
// Multi-threaded with work-stealing; *cancel != 0 aborts; *scanned tracks keys tried (progress).
// Returns the key, or -1 if none in range matches.
int64_t dst40_crack(uint64_t chal, uint32_t resp,
                    uint64_t chal2, uint32_t resp2, int has2,
                    uint64_t key_start, uint64_t key_count, int threads,
                    volatile int* cancel, volatile uint64_t* scanned);

#endif

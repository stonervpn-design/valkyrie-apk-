// Jaguar/Land Rover (Ford V1 JLR) fob cipher + 2^32 key sweep. Port of keeloq-crack/arke_jaguar_jlr.py.
#ifndef JLR_H
#define JLR_H
#include <stdint.h>

typedef void (*jlr_aes_block_fn)(const uint8_t rk[176], const uint8_t in[16], uint8_t out[16]);
extern jlr_aes_block_fn jlr_aes_block; // scalar default; hardware installed by jlr_init()

void jlr_aes128_expand(const uint8_t key[16], uint8_t rk[176]);
void jlr_decipher_rk(const uint8_t rk[176], const uint8_t payload[8], uint8_t plain[8]);
void jlr_decipher(const uint8_t key[16], const uint8_t payload[8], uint8_t plain[8]);
void jlr_encipher(const uint8_t key[16], const uint8_t plain[8], uint8_t payload[8]);

// Recover the 32-bit key entropy X (key = X||~X||~X||X) from captured ciphertext payload(s) over
// [x_start, x_start+x_count). Validity: deciphered btn in {1,2,4} AND fold_id(serial)==folded; a
// second payload (has2) pins it uniquely. Returns X, or -1 if none in range. Multi-threaded with
// hardware AES when available. The full 2^32 is minutes on the 808 across all cores.
int64_t jlr_sweep(const uint8_t payload1[8], uint16_t folded,
                  const uint8_t payload2[8], int has2,
                  uint64_t x_start, uint64_t x_count, int threads,
                  volatile int* cancel, volatile uint64_t* scanned);

// Detect + self-test hardware AES; install it iff it matches scalar. Returns 1 if hardware is active.
int jlr_init(void);

#endif

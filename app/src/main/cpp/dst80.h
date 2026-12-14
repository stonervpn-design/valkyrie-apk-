// TI DST80 cipher (80-bit key, 40-bit challenge, 24-bit response). Response generator only — the
// 2^80 key space has no tractable offline recovery. Faithful port of keeloq-crack/dst80.py.
#ifndef DST80_H
#define DST80_H
#include <stdint.h>

// 24-bit DST80 response from the two raw 40-bit key halves and a 40-bit challenge.
uint32_t dst80_response(uint64_t keyl, uint64_t keyr, uint64_t challenge);

#endif

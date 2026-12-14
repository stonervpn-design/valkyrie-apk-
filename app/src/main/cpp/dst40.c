#include "dst40.h"
#include <pthread.h>

#define MASK40 ((uint64_t)((1ULL << 40) - 1))
#define MASK24 ((uint32_t)0xFFFFFF)

// S-boxes — exact transcription of block192() tables (jok40/dst40 via dst40.py).
static const uint8_t FA[32] = {0,1,0,1,1,0,1,1,1,1,0,0,1,0,0,0, 0,0,1,1,0,0,0,1,1,0,1,0,1,1,0,1};
static const uint8_t FB[32] = {0,1,1,0,0,0,0,0,0,1,1,0,1,1,1,1, 1,1,1,1,0,1,1,0,0,0,0,0,0,1,1,0};
static const uint8_t FC[32] = {0,0,1,0,1,1,1,0,1,0,1,1,1,0,0,0, 0,0,1,1,1,1,0,0,0,1,0,1,0,1,0,1};
static const uint8_t FD[32] = {0,1,0,1,1,1,0,0,0,0,1,1,1,0,1,0, 0,0,1,1,1,0,1,0,0,1,0,1,1,1,0,0};
static const uint8_t FE[16] = {0,1,0,1,0,0,1,1,1,1,0,0,1,0,1,0};
static const uint8_t FG[16] = {0,1,1,1,0,0,1,0,0,1,0,0,1,1,1,0};
static const uint8_t FH[16] = {0,0,2,3,3,1,2,1,1,2,1,3,3,2,0,0};

static inline uint32_t block192(uint64_t h, uint64_t k) {
    uint8_t fa1  = FA[(((k>>39)&1)<<4)|(((k>>31)&1)<<3)|(((h>>39)&1)<<2)|(((h>>31)&1)<<1)|((h>>23)&1)];
    uint8_t fb2  = FB[(((k>>38)&1)<<4)|(((k>>30)&1)<<3)|(((h>>38)&1)<<2)|(((h>>30)&1)<<1)|((h>>22)&1)];
    uint8_t fc3  = FC[(((k>>23)&1)<<4)|(((k>>15)&1)<<3)|(((k>>7)&1)<<2)|(((h>>15)&1)<<1)|((h>>7)&1)];
    uint8_t fd4  = FD[(((k>>22)&1)<<4)|(((k>>14)&1)<<3)|(((k>>6)&1)<<2)|(((h>>14)&1)<<1)|((h>>6)&1)];
    uint8_t fa5  = FA[(((k>>37)&1)<<4)|(((k>>29)&1)<<3)|(((h>>37)&1)<<2)|(((h>>29)&1)<<1)|((h>>21)&1)];
    uint8_t fb6  = FB[(((k>>36)&1)<<4)|(((k>>28)&1)<<3)|(((h>>36)&1)<<2)|(((h>>28)&1)<<1)|((h>>20)&1)];
    uint8_t fc7  = FC[(((k>>21)&1)<<4)|(((k>>13)&1)<<3)|(((k>>5)&1)<<2)|(((h>>13)&1)<<1)|((h>>5)&1)];
    uint8_t fd8  = FD[(((k>>20)&1)<<4)|(((k>>12)&1)<<3)|(((k>>4)&1)<<2)|(((h>>12)&1)<<1)|((h>>4)&1)];
    uint8_t fa9  = FA[(((k>>35)&1)<<4)|(((k>>27)&1)<<3)|(((h>>35)&1)<<2)|(((h>>27)&1)<<1)|((h>>19)&1)];
    uint8_t fb10 = FB[(((k>>34)&1)<<4)|(((k>>26)&1)<<3)|(((h>>34)&1)<<2)|(((h>>26)&1)<<1)|((h>>18)&1)];
    uint8_t fc11 = FC[(((k>>19)&1)<<4)|(((k>>11)&1)<<3)|(((k>>3)&1)<<2)|(((h>>11)&1)<<1)|((h>>3)&1)];
    uint8_t fd12 = FD[(((k>>18)&1)<<4)|(((k>>10)&1)<<3)|(((k>>2)&1)<<2)|(((h>>10)&1)<<1)|((h>>2)&1)];
    uint8_t fa13 = FA[(((k>>33)&1)<<4)|(((k>>25)&1)<<3)|(((h>>33)&1)<<2)|(((h>>25)&1)<<1)|((h>>17)&1)];
    uint8_t fb14 = FB[(((k>>32)&1)<<4)|(((k>>24)&1)<<3)|(((h>>32)&1)<<2)|(((h>>24)&1)<<1)|((h>>16)&1)];
    uint8_t fe15 = FE[(((k>>17)&1)<<3)|(((k>>9)&1)<<2)|(((k>>1)&1)<<1)|((h>>9)&1)];
    uint8_t fe16 = FE[(((k>>16)&1)<<3)|(((k>>8)&1)<<2)|(((k>>0)&1)<<1)|((h>>8)&1)];

    uint8_t fg1 = FG[(fa1<<3)|(fb2<<2)|(fc3<<1)|fd4];
    uint8_t fg2 = FG[(fa5<<3)|(fb6<<2)|(fc7<<1)|fd8];
    uint8_t fg3 = FG[(fa9<<3)|(fb10<<2)|(fc11<<1)|fd12];
    uint8_t fg4 = FG[(fa13<<3)|(fb14<<2)|(fe15<<1)|fe16];

    uint8_t fh1 = FH[(fg1<<3)|(fg2<<2)|(fg3<<1)|fg4];
    return fh1 ^ (uint32_t)((((h>>1)&1)<<1)|(h&1));
}

uint32_t dst40_sign(uint64_t challenge, uint64_t key) {
    uint64_t h = challenge & MASK40;
    uint64_t k = key & MASK40;
    int cnt = 0;
    for (int i = 0; i < 192; i++) {
        h = (((uint64_t)block192(h, k) << 38) | (h >> 2)) & MASK40;
        if (cnt == 1) {
            uint64_t fb = (k ^ (k >> 2) ^ (k >> 19) ^ (k >> 21)) & 1;
            k = ((fb << 39) | (k >> 1)) & MASK40;
        }
        if (++cnt == 3) cnt = 0;
    }
    return (uint32_t)((h >> 16) & MASK24);
}

// ---- multi-threaded brute, work-stealing over fixed-size key chunks ----
#define DST40_CHUNK (1ULL << 22)

typedef struct {
    uint64_t chal, chal2; uint32_t resp, resp2; int has2;
    uint64_t start, end;
    volatile int* cancel;
    volatile uint64_t* scanned;
    uint64_t* next;     // next chunk base to claim (work-stealing); accessed via __atomic_*
    int64_t* found;     // -1 until a key is found; accessed via __atomic_*
} dst40_ctx;

static void* dst40_worker(void* arg) {
    dst40_ctx* c = (dst40_ctx*)arg;
    for (;;) {
        if (*c->cancel || __atomic_load_n(c->found, __ATOMIC_RELAXED) >= 0) return NULL;
        uint64_t base = __atomic_fetch_add(c->next, DST40_CHUNK, __ATOMIC_RELAXED);
        if (base >= c->end) return NULL;
        uint64_t lim = base + DST40_CHUNK; if (lim > c->end) lim = c->end;
        for (uint64_t k = base; k < lim; k++) {
            if (dst40_sign(c->chal, k) == c->resp) {
                if (!c->has2 || dst40_sign(c->chal2, k) == c->resp2) {
                    int64_t exp = -1;
                    __atomic_compare_exchange_n(c->found, &exp, (int64_t)k, 0, __ATOMIC_RELAXED, __ATOMIC_RELAXED);
                    return NULL;
                }
            }
        }
        __atomic_fetch_add(c->scanned, lim - base, __ATOMIC_RELAXED);
        if ((base & ((DST40_CHUNK << 4) - 1)) == 0) { if (*c->cancel) return NULL; }
    }
}

int64_t dst40_crack(uint64_t chal, uint32_t resp,
                    uint64_t chal2, uint32_t resp2, int has2,
                    uint64_t key_start, uint64_t key_count, int threads,
                    volatile int* cancel, volatile uint64_t* scanned) {
    if (threads < 1) threads = 1;
    if (threads > 64) threads = 64;
    uint64_t end = key_start + key_count;
    if (end > (MASK40 + 1)) end = MASK40 + 1;
    uint64_t next = key_start;
    int64_t found = -1;
    *scanned = 0;
    dst40_ctx ctx = { chal, chal2, resp & MASK24, resp2 & MASK24, has2, key_start, end,
                      cancel, scanned, &next, &found };
    pthread_t th[64];
    int n = 0;
    for (int t = 0; t < threads; t++) if (pthread_create(&th[t], NULL, dst40_worker, &ctx) == 0) n++;
    for (int t = 0; t < n; t++) pthread_join(th[t], NULL);
    return __atomic_load_n(&found, __ATOMIC_RELAXED);
}

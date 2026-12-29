/* psa_seed.c - full 32-bit PSA GROUP (type 0x36 TEA) seed recovery.
 *
 * Ported verbatim from keeloq-crack/psa_seed_crack/psa_seed_crack.c (the proven
 * PC tool). The old on-device / in-app brute only scanned two 2^24 windows
 * (seed top byte 0x23 / 0xF3); real PSA remotes have an ARBITRARY top byte, so
 * those windows miss almost every fob and decrypt "fails". This searches the
 * whole 2^32 space in both BF1 and BF2 key-derivations.
 *
 * Shared by the JNI wrapper (native_solver.c) and the host test (psa_host_test.c).
 * Pure C + pthreads, no Android/JNI headers here.
 */
#include "psa_seed.h"
#include <string.h>
#include <pthread.h>

#define TEA_DELTA 0x9E3779B9U
#define TEA_ROUNDS 32
#define BF1_U4 0x0E0F5C41U
#define BF1_U5 0x0F5C4123U

static const uint32_t BF1K[4] = {0x4A434915U, 0xD6743C2BU, 0x1F29D308U, 0xE6B79A64U};
static const uint32_t BF2K[4] = {0x4039C240U, 0xEDA92CABU, 0x4306C02AU, 0x02192A04U};

#define F(x) ((((x) >> 5) ^ ((x) << 4)) + (x))

void psa_tea_dec(uint32_t* v0, uint32_t* v1, const uint32_t* k) {
    uint32_t a = *v0, b = *v1, sum = TEA_DELTA * TEA_ROUNDS;
    for(int i = 0; i < TEA_ROUNDS; i++) {
        uint32_t t = k[(sum >> 11) & 3] + sum;
        sum -= TEA_DELTA;
        b -= (t ^ F(a));
        t = k[sum & 3] + sum;
        a -= (t ^ F(b));
    }
    *v0 = a;
    *v1 = b;
}

/* exact inverse of psa_tea_dec (used only by the host test to synthesize vectors) */
void psa_tea_enc(uint32_t* v0, uint32_t* v1, const uint32_t* k) {
    uint32_t a = *v0, b = *v1, sum = 0;
    for(int i = 0; i < TEA_ROUNDS; i++) {
        uint32_t t = k[sum & 3] + sum;
        a += (t ^ F(b));
        uint32_t snext = sum + TEA_DELTA;
        t = k[(snext >> 11) & 3] + snext;
        b += (t ^ F(a));
        sum = snext;
    }
    *v0 = a;
    *v1 = b;
}

static void tea_build(const uint32_t* key, PsaSched* o) {
    for(int i = 0; i < TEA_ROUNDS; i++) {
        uint32_t s0 = (uint32_t)((uint64_t)i * TEA_DELTA);
        uint32_t s1 = (uint32_t)((uint64_t)(i + 1) * TEA_DELTA);
        o->s0[i] = key[s0 & 3] + s0;
        o->s1[i] = key[(s1 >> 11) & 3] + s1;
    }
}

/* Scalar schedule-TEA encrypt. Used by the x86/non-ARM BF1 fallback and the
 * host tests; on ARM the BF1 derivation goes through psa_tea_enc_s_x4, so this
 * is unused in the arm64 .so — hence maybe_unused. */
__attribute__((unused)) static void tea_enc_s(
    uint32_t* v0, uint32_t* v1, const PsaSched* s) {
    uint32_t a = *v0, b = *v1;
    for(int i = 0; i < TEA_ROUNDS; i++) {
        a += (s->s0[i] ^ F(b));
        b += (s->s1[i] ^ F(a));
    }
    *v0 = a;
    *v1 = b;
}

static uint8_t teacrc(uint32_t v0, uint32_t v1) {
    uint32_t c = ((v0 >> 24) & 0xFF) + ((v0 >> 16) & 0xFF) + ((v0 >> 8) & 0xFF) + (v0 & 0xFF);
    c += ((v1 >> 24) & 0xFF) + ((v1 >> 16) & 0xFF) + ((v1 >> 8) & 0xFF);
    return (uint8_t)(c & 0xFF);
}

static const uint16_t crc16t[256] = {
    0x0000,0x8005,0x800F,0x000A,0x801B,0x001E,0x0014,0x8011,0x8033,0x0036,0x003C,0x8039,0x0028,0x802D,0x8027,0x0022,
    0x8063,0x0066,0x006C,0x8069,0x0078,0x807D,0x8077,0x0072,0x0050,0x8055,0x805F,0x005A,0x804B,0x004E,0x0044,0x8041,
    0x80C3,0x00C6,0x00CC,0x80C9,0x00D8,0x80DD,0x80D7,0x00D2,0x00F0,0x80F5,0x80FF,0x00FA,0x80EB,0x00EE,0x00E4,0x80E1,
    0x00A0,0x80A5,0x80AF,0x00AA,0x80BB,0x00BE,0x00B4,0x80B1,0x8093,0x0096,0x009C,0x8099,0x0088,0x808D,0x8087,0x0082,
    0x8183,0x0186,0x018C,0x8189,0x0198,0x819D,0x8197,0x0192,0x01B0,0x81B5,0x81BF,0x01BA,0x81AB,0x01AE,0x01A4,0x81A1,
    0x01E0,0x81E5,0x81EF,0x01EA,0x81FB,0x01FE,0x01F4,0x81F1,0x81D3,0x01D6,0x01DC,0x81D9,0x01C8,0x81CD,0x81C7,0x01C2,
    0x0140,0x8145,0x814F,0x014A,0x815B,0x015E,0x0154,0x8151,0x8173,0x0176,0x017C,0x8179,0x0168,0x816D,0x8167,0x0162,
    0x8123,0x0126,0x012C,0x8129,0x0138,0x813D,0x8137,0x0132,0x0110,0x8115,0x811F,0x011A,0x810B,0x010E,0x0104,0x8101,
    0x8303,0x0306,0x030C,0x8309,0x0318,0x831D,0x8317,0x0312,0x0330,0x8335,0x833F,0x033A,0x832B,0x032E,0x0324,0x8321,
    0x0360,0x8365,0x836F,0x036A,0x837B,0x037E,0x0374,0x8371,0x8353,0x0356,0x035C,0x8359,0x0348,0x834D,0x8347,0x0342,
    0x03C0,0x83C5,0x83CF,0x03CA,0x83DB,0x03DE,0x03D4,0x83D1,0x83F3,0x03F6,0x03FC,0x83F9,0x03E8,0x83ED,0x83E7,0x03E2,
    0x83A3,0x03A6,0x03AC,0x83A9,0x03B8,0x83BD,0x83B7,0x03B2,0x0390,0x8395,0x839F,0x039A,0x838B,0x038E,0x0384,0x8381,
    0x0280,0x8285,0x828F,0x028A,0x829B,0x029E,0x0294,0x8291,0x82B3,0x02B6,0x02BC,0x82B9,0x02A8,0x82AD,0x82A7,0x02A2,
    0x82E3,0x02E6,0x02EC,0x82E9,0x02F8,0x82FD,0x82F7,0x02F2,0x02D0,0x82D5,0x82DF,0x02DA,0x82CB,0x02CE,0x02C4,0x82C1,
    0x8243,0x0246,0x024C,0x8249,0x0258,0x825D,0x8257,0x0252,0x0270,0x8275,0x827F,0x027A,0x826B,0x026E,0x0264,0x8261,
    0x0220,0x8225,0x822F,0x022A,0x823B,0x023E,0x0234,0x8231,0x8213,0x0216,0x021C,0x8219,0x0208,0x820D,0x8207,0x0202};

static uint16_t crc16(const uint8_t* b, int n) {
    uint16_t c = 0;
    for(int i = 0; i < n; i++) c = (c << 8) ^ crc16t[((c >> 8) ^ b[i]) & 0xFF];
    return c;
}

/* ---- NEON 4-wide BF2 decrypt --------------------------------------------
 * Decrypt the same ciphertext (w0,w1) under four BF2 keys at once, where
 * lane j uses key = BF2K ^ c[j]. BF2's key derivation is a plain XOR and the
 * TEA round schedule (sum, key-word indices) is identical across lanes, so the
 * four independent seed candidates map cleanly onto uint32x4 lanes. Output is
 * bit-identical to four scalar psa_tea_dec() calls (proven by the differential
 * test psa_neon_test.c under qemu-aarch64). Off ARM it IS four scalar calls. */
#if defined(__ARM_NEON)
#include <arm_neon.h>
static inline uint32x4_t psa_F_x4(uint32x4_t x) {
    /* F(x) = ((x>>5) ^ (x<<4)) + x, lane-wise (wraps mod 2^32, as the scalar). */
    return vaddq_u32(veorq_u32(vshrq_n_u32(x, 5), vshlq_n_u32(x, 4)), x);
}
void psa_bf2_decrypt_x4(
    uint32_t w0, uint32_t w1, const uint32_t c[4], uint32_t d0[4], uint32_t d1[4]) {
    const uint32x4_t cv = vld1q_u32(c);
    uint32x4_t K[4];
    K[0] = veorq_u32(vdupq_n_u32(BF2K[0]), cv);
    K[1] = veorq_u32(vdupq_n_u32(BF2K[1]), cv);
    K[2] = veorq_u32(vdupq_n_u32(BF2K[2]), cv);
    K[3] = veorq_u32(vdupq_n_u32(BF2K[3]), cv);
    uint32x4_t a = vdupq_n_u32(w0);
    uint32x4_t b = vdupq_n_u32(w1);
    uint32_t sum = TEA_DELTA * TEA_ROUNDS;
    for(int i = 0; i < TEA_ROUNDS; i++) {
        uint32x4_t t = vaddq_u32(K[(sum >> 11) & 3], vdupq_n_u32(sum));
        sum -= TEA_DELTA;
        b = vsubq_u32(b, veorq_u32(t, psa_F_x4(a)));
        t = vaddq_u32(K[sum & 3], vdupq_n_u32(sum));
        a = vsubq_u32(a, veorq_u32(t, psa_F_x4(b)));
    }
    vst1q_u32(d0, a);
    vst1q_u32(d1, b);
}
/* tea_enc_s, 4 lanes: the PsaSched words are scalar (lane-identical), only the
 * data a/b are per-lane. Matches the scalar tea_enc_s() round-for-round. */
static inline void psa_tea_enc_s_x4(uint32x4_t* v0, uint32x4_t* v1, const PsaSched* s) {
    uint32x4_t a = *v0, b = *v1;
    for(int i = 0; i < TEA_ROUNDS; i++) {
        a = vaddq_u32(a, veorq_u32(vdupq_n_u32(s->s0[i]), psa_F_x4(b)));
        b = vaddq_u32(b, veorq_u32(vdupq_n_u32(s->s1[i]), psa_F_x4(a)));
    }
    *v0 = a;
    *v1 = b;
}
void psa_bf1_decrypt_x4(
    uint32_t w0, uint32_t w1, const uint32_t c[4], const PsaSched* sched, uint32_t d0[4],
    uint32_t d1[4]) {
    const uint32x4_t cv = vld1q_u32(c);
    /* derive the four 128-bit BF1 keys in parallel (two schedule TEA encrypts) */
    uint32x4_t wk2 = vdupq_n_u32(BF1_U4), wk3 = cv;
    psa_tea_enc_s_x4(&wk2, &wk3, sched);
    uint32x4_t wk0 = vorrq_u32(vshlq_n_u32(cv, 8), vdupq_n_u32(0x0EU));
    uint32x4_t wk1 = vdupq_n_u32(BF1_U5);
    psa_tea_enc_s_x4(&wk0, &wk1, sched);
    const uint32x4_t K[4] = {wk0, wk1, wk2, wk3};
    uint32x4_t a = vdupq_n_u32(w0), b = vdupq_n_u32(w1);
    uint32_t sum = TEA_DELTA * TEA_ROUNDS;
    for(int i = 0; i < TEA_ROUNDS; i++) {
        uint32x4_t t = vaddq_u32(K[(sum >> 11) & 3], vdupq_n_u32(sum));
        sum -= TEA_DELTA;
        b = vsubq_u32(b, veorq_u32(t, psa_F_x4(a)));
        t = vaddq_u32(K[sum & 3], vdupq_n_u32(sum));
        a = vsubq_u32(a, veorq_u32(t, psa_F_x4(b)));
    }
    vst1q_u32(d0, a);
    vst1q_u32(d1, b);
}
#else
void psa_bf2_decrypt_x4(
    uint32_t w0, uint32_t w1, const uint32_t c[4], uint32_t d0[4], uint32_t d1[4]) {
    for(int j = 0; j < 4; j++) {
        uint32_t key[4] = {BF2K[0] ^ c[j], BF2K[1] ^ c[j], BF2K[2] ^ c[j], BF2K[3] ^ c[j]};
        uint32_t a = w0, b = w1;
        psa_tea_dec(&a, &b, key);
        d0[j] = a;
        d1[j] = b;
    }
}
void psa_bf1_decrypt_x4(
    uint32_t w0, uint32_t w1, const uint32_t c[4], const PsaSched* sched, uint32_t d0[4],
    uint32_t d1[4]) {
    for(int j = 0; j < 4; j++) {
        uint32_t wk2 = BF1_U4, wk3 = c[j];
        tea_enc_s(&wk2, &wk3, sched);
        uint32_t wk0 = (c[j] << 8) | 0x0E, wk1 = BF1_U5;
        tea_enc_s(&wk0, &wk1, sched);
        uint32_t key[4] = {wk0, wk1, wk2, wk3};
        uint32_t a = w0, b = w1;
        psa_tea_dec(&a, &b, key);
        d0[j] = a;
        d1[j] = b;
    }
}
#endif

/* ---- priority-ordered, work-stealing full-space search ----
 *
 * The seed's top byte is arbitrary but, in practice, clusters on a handful of
 * values. We scan the 256 top-byte windows in PRIORITY order (observed device
 * bytes first) via a shared logical cursor: all threads cooperate on the most
 * likely windows first and early-exit on a hit. The space covered is still the
 * full 2^32 (every top byte is in the order list exactly once), so correctness
 * is identical to a linear scan — only the expected time drops, sharply, for the
 * common remotes. Worst case (an unseen top byte) is unchanged.
 */
#define PSA_CHUNK (1u << 20) /* counters claimed per cursor grab; divides 2^24 evenly (no window straddle) */

/* Top bytes seen on real PSA type-0x36 remotes, tried first; then the rest 0x00..0xFF. */
static const uint8_t PSA_PRIO[] = {0x1C, 0x32, 0x3F, 0x06, 0xAB, 0xFF, 0xE2, 0x5D, 0x23, 0xF3};

/* Fill order[256] with PSA_PRIO first, then every remaining byte in ascending order. */
void psa_build_topbyte_order(uint8_t order[256]) {
    uint8_t used[256] = {0};
    int n = 0;
    for(unsigned i = 0; i < sizeof(PSA_PRIO); i++) {
        if(!used[PSA_PRIO[i]]) { order[n++] = PSA_PRIO[i]; used[PSA_PRIO[i]] = 1; }
    }
    for(int b = 0; b < 256; b++) {
        if(!used[b]) order[n++] = (uint8_t)b;
    }
}

typedef struct {
    uint32_t w0, w1;
    int bf1;                   /* 1 = BF1 derivation, 0 = BF2 */
    const PsaSched* sched;     /* BF1 schedule (shared) */
    const uint8_t* order;      /* 256 top bytes, priority order (shared) */
    volatile uint64_t* cursor; /* shared next-logical-index to claim (0..2^32) */
    volatile int* found;       /* shared stop flag */
    volatile int* cancel;
    uint64_t* scanned;         /* shared running candidate count (GCC __atomic) */
    PsaSeedResult* out;        /* written under found CAS */
} PsaWorker;

static void* psa_worker(void* arg) {
    PsaWorker* w = arg;
    const uint64_t TOTAL = 0x100000000ULL; /* 256 windows * 2^24 */
    uint64_t local = 0;                    /* candidates since the last progress flush */
    for(;;) {
        if(__atomic_load_n(w->found, __ATOMIC_RELAXED) ||
           (w->cancel && __atomic_load_n(w->cancel, __ATOMIC_RELAXED)))
            break;
        /* claim the next chunk of logical indices */
        uint64_t base = __atomic_fetch_add(w->cursor, (uint64_t)PSA_CHUNK, __ATOMIC_RELAXED);
        if(base >= TOTAL) break;
        /* a chunk never straddles a window (PSA_CHUNK divides 2^24), so the top byte is fixed */
        uint32_t topbyte = w->order[(uint32_t)(base >> 24)];
        uint32_t off0 = (uint32_t)(base & 0xFFFFFF);
        if(!w->bf1) {
            /* BF2 NEON 4-wide fast path. PSA_CHUNK (2^20) and off0 (multiple of
             * 2^20) are both divisible by 4, so a group of 4 never straddles a
             * window: topbyte is constant across the group. Output is identical
             * to the scalar path (proven by psa_neon_test.c under qemu). */
            for(uint32_t j = 0; j < PSA_CHUNK; j += 4) {
                uint32_t base_c = (topbyte << 24) | (off0 + j);
                uint32_t cc[4] = {base_c, base_c + 1, base_c + 2, base_c + 3};
                uint32_t dd0[4], dd1[4];
                psa_bf2_decrypt_x4(w->w0, w->w1, cc, dd0, dd1);
                local += 4;
                for(int l = 0; l < 4; l++) {
                    if((cc[l] & 0xFFFFFF) != (dd0[l] >> 8)) continue;
                    uint8_t cb[6] = {
                        (uint8_t)((dd0[l] >> 24) & 0xFF), (uint8_t)((dd0[l] >> 16) & 0xFF),
                        (uint8_t)((dd0[l] >> 8) & 0xFF),  (uint8_t)(dd0[l] & 0xFF),
                        (uint8_t)((dd1[l] >> 24) & 0xFF), (uint8_t)((dd1[l] >> 16) & 0xFF)};
                    if(crc16(cb, 6) != ((((dd1[l] >> 16) & 0xFF) << 8) | (dd1[l] & 0xFF))) continue;
                    int expected = 0; /* first finder wins */
                    if(__atomic_compare_exchange_n(
                           w->found, &expected, 1, 0, __ATOMIC_RELAXED, __ATOMIC_RELAXED)) {
                        w->out->seed = cc[l];
                        w->out->d0 = dd0[l];
                        w->out->d1 = dd1[l];
                        w->out->bf_type = 2;
                    }
                    __atomic_add_fetch(w->scanned, local, __ATOMIC_RELAXED);
                    return NULL;
                }
                if((local & 0xFFFF) == 0) {
                    __atomic_add_fetch(w->scanned, local, __ATOMIC_RELAXED);
                    local = 0;
                    if(__atomic_load_n(w->found, __ATOMIC_RELAXED) ||
                       (w->cancel && __atomic_load_n(w->cancel, __ATOMIC_RELAXED))) {
                        return NULL;
                    }
                }
            }
        } else {
            /* BF1 NEON 4-wide fast path: derive 4 keys + decrypt per group of 4
             * (same window; off0 and PSA_CHUNK are multiples of 4). */
            for(uint32_t j = 0; j < PSA_CHUNK; j += 4) {
                uint32_t base_c = (topbyte << 24) | (off0 + j);
                uint32_t cc[4] = {base_c, base_c + 1, base_c + 2, base_c + 3};
                uint32_t dd0[4], dd1[4];
                psa_bf1_decrypt_x4(w->w0, w->w1, cc, w->sched, dd0, dd1);
                local += 4;
                for(int l = 0; l < 4; l++) {
                    if((cc[l] & 0xFFFFFF) != (dd0[l] >> 8)) continue;
                    if(teacrc(dd0[l], dd1[l]) != (dd1[l] & 0xFF)) continue;
                    int expected = 0; /* first finder wins */
                    if(__atomic_compare_exchange_n(
                           w->found, &expected, 1, 0, __ATOMIC_RELAXED, __ATOMIC_RELAXED)) {
                        w->out->seed = cc[l];
                        w->out->d0 = dd0[l];
                        w->out->d1 = dd1[l];
                        w->out->bf_type = 1;
                    }
                    __atomic_add_fetch(w->scanned, local, __ATOMIC_RELAXED);
                    return NULL;
                }
                if((local & 0xFFFF) == 0) {
                    __atomic_add_fetch(w->scanned, local, __ATOMIC_RELAXED);
                    local = 0;
                    if(__atomic_load_n(w->found, __ATOMIC_RELAXED) ||
                       (w->cancel && __atomic_load_n(w->cancel, __ATOMIC_RELAXED))) {
                        return NULL;
                    }
                }
            }
        }
    }
    __atomic_add_fetch(w->scanned, local, __ATOMIC_RELAXED);
    return NULL;
}

static int run_phase(
    uint32_t w0, uint32_t w1, int bf1, int nthreads, const uint8_t* order,
    volatile int* cancel, uint64_t* scanned, PsaSeedResult* out) {
    if(nthreads < 1) nthreads = 1;
    if(nthreads > PSA_MAX_THREADS) nthreads = PSA_MAX_THREADS;

    PsaSched sched;
    if(bf1) tea_build(BF1K, &sched);

    volatile int found = 0;
    volatile uint64_t cursor = 0;
    pthread_t th[PSA_MAX_THREADS];
    PsaWorker wk[PSA_MAX_THREADS];
    for(int i = 0; i < nthreads; i++) {
        wk[i].w0 = w0; wk[i].w1 = w1; wk[i].bf1 = bf1;
        wk[i].sched = &sched; wk[i].order = order; wk[i].cursor = &cursor;
        wk[i].found = &found; wk[i].cancel = cancel;
        wk[i].scanned = scanned; wk[i].out = out;
    }
    for(int i = 0; i < nthreads; i++) pthread_create(&th[i], NULL, psa_worker, &wk[i]);
    for(int i = 0; i < nthreads; i++) pthread_join(th[i], NULL);
    return found;
}

int psa_seed_crack(
    uint32_t w0, uint32_t w1, int nthreads, volatile int* cancel,
    uint64_t* scanned_out, PsaSeedResult* out) {
    /* Workers accumulate into *sc live so a progress poller sees it during the run. */
    uint64_t local_scanned = 0;
    uint64_t* sc = scanned_out ? scanned_out : &local_scanned;
    __atomic_store_n(sc, (uint64_t)0, __ATOMIC_RELAXED);
    memset(out, 0, sizeof(*out));

    uint8_t order[256];
    psa_build_topbyte_order(order);

    int found = run_phase(w0, w1, 1, nthreads, order, cancel, sc, out);
    if(found) return 1;
    if(cancel && *cancel) return 0;

    found = run_phase(w0, w1, 0, nthreads, order, cancel, sc, out);
    return found;
}

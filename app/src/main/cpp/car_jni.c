// JNI bridge for the automotive/access cipher engines (CarCipher.kt). Each cipher is a faithful C
// port of the user's proven keeloq-crack/onyx reference, host-KAT'd before shipping. Progress/cancel
// for the long brute searches go through the shared atomics below.
#include <jni.h>
#include <stdint.h>
#include <string.h>
#include "dst40.h"
#include "dst80.h"
#include "aut64.h"
#include "iclass.h"
#include "jlr.h"

// Copy an 8-byte jbyteArray into buf; returns 0 on wrong length.
static int get8(JNIEnv* env, jbyteArray a, uint8_t* buf) {
    if ((*env)->GetArrayLength(env, a) != 8) return 0;
    (*env)->GetByteArrayRegion(env, a, 0, 8, (jbyte*)buf);
    return 1;
}

static volatile int   g_car_cancel = 0;
static volatile uint64_t g_car_scanned = 0;

// ---- DST40 ----
JNIEXPORT jlong JNICALL
Java_com_valkyrie_companion_CarCipher_dst40Sign(JNIEnv* env, jobject thiz, jlong challenge, jlong key) {
    (void)env; (void)thiz;
    return (jlong)dst40_sign((uint64_t)challenge, (uint64_t)key);
}

JNIEXPORT jlong JNICALL
Java_com_valkyrie_companion_CarCipher_dst40Crack(JNIEnv* env, jobject thiz,
    jlong chal, jint resp, jlong chal2, jint resp2, jboolean has2,
    jlong keyStart, jlong keyCount, jint threads) {
    (void)env; (void)thiz;
    g_car_cancel = 0; g_car_scanned = 0;
    return (jlong)dst40_crack((uint64_t)chal, (uint32_t)resp, (uint64_t)chal2, (uint32_t)resp2,
                              has2 ? 1 : 0, (uint64_t)keyStart, (uint64_t)keyCount, threads,
                              &g_car_cancel, &g_car_scanned);
}

// ---- DST80 (TI 80-bit; Toyota/Lexus etc.) — response generator ----
JNIEXPORT jlong JNICALL
Java_com_valkyrie_companion_CarCipher_dst80Response(JNIEnv* env, jobject thiz,
    jlong keyl, jlong keyr, jlong challenge) {
    (void)env; (void)thiz;
    return (jlong)dst80_response((uint64_t)keyl, (uint64_t)keyr, (uint64_t)challenge);
}

// ---- AUT64 (64-bit Feistel immobiliser; VAG/Mazda) ----
// packedKey = 16 bytes (index + key nibbles + pbox + sbox); block = 8 bytes. Returns the
// transformed 8-byte block, or null if the packed key is not a valid permutation (validated).
static jbyteArray aut64_apply(JNIEnv* env, jbyteArray jkey, jbyteArray jblock, int decrypt) {
    if ((*env)->GetArrayLength(env, jkey) != AUT64_PACKED_KEY_SIZE) return NULL;
    if ((*env)->GetArrayLength(env, jblock) != AUT64_BLOCK_SIZE) return NULL;
    uint8_t packed[AUT64_PACKED_KEY_SIZE], block[AUT64_BLOCK_SIZE];
    (*env)->GetByteArrayRegion(env, jkey, 0, AUT64_PACKED_KEY_SIZE, (jbyte*)packed);
    (*env)->GetByteArrayRegion(env, jblock, 0, AUT64_BLOCK_SIZE, (jbyte*)block);
    struct aut64_key key;
    if (aut64_unpack(&key, packed) != AUT64_OK) return NULL;
    int rc = decrypt ? aut64_decrypt(&key, block) : aut64_encrypt(&key, block);
    if (rc != AUT64_OK) return NULL;
    jbyteArray out = (*env)->NewByteArray(env, AUT64_BLOCK_SIZE);
    (*env)->SetByteArrayRegion(env, out, 0, AUT64_BLOCK_SIZE, (const jbyte*)block);
    return out;
}

JNIEXPORT jbyteArray JNICALL
Java_com_valkyrie_companion_CarCipher_aut64Encrypt(JNIEnv* env, jobject thiz, jbyteArray k, jbyteArray b) {
    (void)thiz; return aut64_apply(env, k, b, 0);
}

JNIEXPORT jbyteArray JNICALL
Java_com_valkyrie_companion_CarCipher_aut64Decrypt(JNIEnv* env, jobject thiz, jbyteArray k, jbyteArray b) {
    (void)thiz; return aut64_apply(env, k, b, 1);
}

// ---- HID iClass / Picopass legacy ----
JNIEXPORT jbyteArray JNICALL
Java_com_valkyrie_companion_CarCipher_iclassDiversify(JNIEnv* env, jobject thiz, jbyteArray jcsn, jbyteArray jmaster) {
    (void)thiz;
    uint8_t csn[8], master[8], out[8];
    if (!get8(env, jcsn, csn) || !get8(env, jmaster, master)) return NULL;
    iclass_diversify_key(csn, master, out);
    jbyteArray r = (*env)->NewByteArray(env, 8); (*env)->SetByteArrayRegion(env, r, 0, 8, (const jbyte*)out); return r;
}
JNIEXPORT jbyteArray JNICALL
Java_com_valkyrie_companion_CarCipher_iclassEliteDiversify(JNIEnv* env, jobject thiz, jbyteArray jcsn, jbyteArray jcustom) {
    (void)thiz;
    uint8_t csn[8], custom[8], out[8];
    if (!get8(env, jcsn, csn) || !get8(env, jcustom, custom)) return NULL;
    iclass_elite_diversify_key(csn, custom, out);
    jbyteArray r = (*env)->NewByteArray(env, 8); (*env)->SetByteArrayRegion(env, r, 0, 8, (const jbyte*)out); return r;
}
JNIEXPORT jbyteArray JNICALL
Java_com_valkyrie_companion_CarCipher_iclassDoMac(JNIEnv* env, jobject thiz, jbyteArray jccnr, jbyteArray jdiv) {
    (void)thiz;
    if ((*env)->GetArrayLength(env, jccnr) != 12) return NULL;
    uint8_t ccnr[12], div[8], mac[4];
    (*env)->GetByteArrayRegion(env, jccnr, 0, 12, (jbyte*)ccnr);
    if (!get8(env, jdiv, div)) return NULL;
    iclass_do_mac(ccnr, div, mac);
    jbyteArray r = (*env)->NewByteArray(env, 4); (*env)->SetByteArrayRegion(env, r, 0, 4, (const jbyte*)mac); return r;
}
JNIEXPORT jbyteArray JNICALL
Java_com_valkyrie_companion_CarCipher_iclassWithParity(JNIEnv* env, jobject thiz, jbyteArray jkey) {
    (void)thiz;
    uint8_t in[8], out[8];
    if (!get8(env, jkey, in)) return NULL;
    iclass_with_des_parity(in, out);
    jbyteArray r = (*env)->NewByteArray(env, 8); (*env)->SetByteArrayRegion(env, r, 0, 8, (const jbyte*)out); return r;
}

// ---- Jaguar/Land Rover (Ford V1 JLR) AES-Feistel ----
JNIEXPORT jbyteArray JNICALL
Java_com_valkyrie_companion_CarCipher_jlrDecipher(JNIEnv* env, jobject thiz, jbyteArray jkey, jbyteArray jpl) {
    (void)thiz;
    if ((*env)->GetArrayLength(env, jkey) != 16 || (*env)->GetArrayLength(env, jpl) != 8) return NULL;
    uint8_t key[16], payload[8], plain[8];
    (*env)->GetByteArrayRegion(env, jkey, 0, 16, (jbyte*)key);
    (*env)->GetByteArrayRegion(env, jpl, 0, 8, (jbyte*)payload);
    jlr_decipher(key, payload, plain);
    jbyteArray r = (*env)->NewByteArray(env, 8); (*env)->SetByteArrayRegion(env, r, 0, 8, (const jbyte*)plain); return r;
}
JNIEXPORT jbyteArray JNICALL
Java_com_valkyrie_companion_CarCipher_jlrEncipher(JNIEnv* env, jobject thiz, jbyteArray jkey, jbyteArray jpt) {
    (void)thiz;
    if ((*env)->GetArrayLength(env, jkey) != 16 || (*env)->GetArrayLength(env, jpt) != 8) return NULL;
    uint8_t key[16], plain[8], payload[8];
    (*env)->GetByteArrayRegion(env, jkey, 0, 16, (jbyte*)key);
    (*env)->GetByteArrayRegion(env, jpt, 0, 8, (jbyte*)plain);
    jlr_encipher(key, plain, payload);
    jbyteArray r = (*env)->NewByteArray(env, 8); (*env)->SetByteArrayRegion(env, r, 0, 8, (const jbyte*)payload); return r;
}
JNIEXPORT jlong JNICALL
Java_com_valkyrie_companion_CarCipher_jlrSweep(JNIEnv* env, jobject thiz,
    jbyteArray jp1, jint folded, jbyteArray jp2, jboolean has2,
    jlong xStart, jlong xCount, jint threads) {
    (void)thiz;
    static int inited = 0; if (!inited) { jlr_init(); inited = 1; }
    if ((*env)->GetArrayLength(env, jp1) != 8) return -1;
    uint8_t p1[8], p2[8] = {0};
    (*env)->GetByteArrayRegion(env, jp1, 0, 8, (jbyte*)p1);
    if (has2 && (*env)->GetArrayLength(env, jp2) == 8) (*env)->GetByteArrayRegion(env, jp2, 0, 8, (jbyte*)p2);
    g_car_cancel = 0; g_car_scanned = 0;
    return (jlong)jlr_sweep(p1, (uint16_t)folded, p2, has2 ? 1 : 0,
                            (uint64_t)xStart, (uint64_t)xCount, threads, &g_car_cancel, &g_car_scanned);
}

JNIEXPORT jlong JNICALL
Java_com_valkyrie_companion_CarCipher_carScanned(JNIEnv* env, jobject thiz) {
    (void)env; (void)thiz; return (jlong)g_car_scanned;
}

JNIEXPORT void JNICALL
Java_com_valkyrie_companion_CarCipher_carCancel(JNIEnv* env, jobject thiz) {
    (void)env; (void)thiz; g_car_cancel = 1;
}

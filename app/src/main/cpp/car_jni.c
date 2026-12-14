// JNI bridge for the automotive/access cipher engines (CarCipher.kt). Each cipher is a faithful C
// port of the user's proven keeloq-crack/onyx reference, host-KAT'd before shipping. Progress/cancel
// for the long brute searches go through the shared atomics below.
#include <jni.h>
#include <stdint.h>
#include <string.h>
#include "dst40.h"
#include "dst80.h"
#include "aut64.h"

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

JNIEXPORT jlong JNICALL
Java_com_valkyrie_companion_CarCipher_carScanned(JNIEnv* env, jobject thiz) {
    (void)env; (void)thiz; return (jlong)g_car_scanned;
}

JNIEXPORT void JNICALL
Java_com_valkyrie_companion_CarCipher_carCancel(JNIEnv* env, jobject thiz) {
    (void)env; (void)thiz; g_car_cancel = 1;
}

// JNI bridge to the vendored onyx MIFARE-Classic crypto: mfkey32 (2-nonce) + darkside recovery.
// The solvers are the proven, board-independent onyx sources (crapto1 + darkside + mfkey32_lowmem).
#include <jni.h>
#include <cstdint>
#include <cstring>
#include "signal/mfkey32_lowmem.h"
#include "signal/darkside.h"
#include "signal/nested.h"

extern "C" {

// mfkey32: two reader auths on the same sector key -> 48-bit key, or -1 if none.
JNIEXPORT jlong JNICALL
Java_com_valkyrie_companion_ChamCrypto_mfkey32(JNIEnv*, jobject,
        jint uid, jint nt0, jint nr0, jint ar0, jint nt1, jint nr1, jint ar1) {
    uint64_t key = 0;
    bool ok = onyx::mfkey32_recover_lowmem(
        (uint32_t)uid, (uint32_t)nt0, (uint32_t)nr0, (uint32_t)ar0,
        (uint32_t)nt1, (uint32_t)nr1, (uint32_t)ar1, &key, nullptr);
    return ok ? (jlong)key : (jlong)-1;
}

// darkside: nrounds of acquire data -> up to 32 candidate 48-bit keys (caller validates each).
// par/ks are each nrounds*8 bytes (row-major: round r, nt_diff d at index r*8+d).
JNIEXPORT jlongArray JNICALL
Java_com_valkyrie_companion_ChamCrypto_darkside(JNIEnv* env, jobject,
        jintArray juid, jintArray jnt, jintArray jnr, jintArray jar,
        jbyteArray jpar, jbyteArray jks, jint nrounds) {
    if (nrounds <= 0 || nrounds > 16) return nullptr;
    jint *uid = env->GetIntArrayElements(juid, nullptr);
    jint *nt  = env->GetIntArrayElements(jnt, nullptr);
    jint *nr  = env->GetIntArrayElements(jnr, nullptr);
    jint *ar  = env->GetIntArrayElements(jar, nullptr);
    jbyte *par = env->GetByteArrayElements(jpar, nullptr);
    jbyte *ks  = env->GetByteArrayElements(jks, nullptr);

    onyx::ChDarksideRound rounds[16];
    for (int r = 0; r < nrounds; ++r) {
        rounds[r].uid = (uint32_t)uid[r];
        rounds[r].nt  = (uint32_t)nt[r];
        rounds[r].nr  = (uint32_t)nr[r];
        rounds[r].ar  = (uint32_t)ar[r];
        for (int d = 0; d < 8; ++d) {
            rounds[r].par[d] = (uint8_t)par[r * 8 + d];
            rounds[r].ks[d]  = (uint8_t)ks[r * 8 + d];
        }
    }
    uint64_t keys[32];
    int n = onyx::darkside_recover(rounds, nrounds, keys, 32);

    env->ReleaseIntArrayElements(juid, uid, JNI_ABORT);
    env->ReleaseIntArrayElements(jnt, nt, JNI_ABORT);
    env->ReleaseIntArrayElements(jnr, nr, JNI_ABORT);
    env->ReleaseIntArrayElements(jar, ar, JNI_ABORT);
    env->ReleaseByteArrayElements(jpar, par, JNI_ABORT);
    env->ReleaseByteArrayElements(jks, ks, JNI_ABORT);

    if (n <= 0) return env->NewLongArray(0);
    jlongArray out = env->NewLongArray(n);
    jlong tmp[32];
    for (int i = 0; i < n && i < 32; ++i) tmp[i] = (jlong)keys[i];
    env->SetLongArrayRegion(out, 0, n, tmp);
    return out;
}

// nested: plain-nested (PRNG_WEAK) recovery from >=2 acquire samples -> candidate 48-bit keys.
// nt1/nt2 are nsets ints each; par is nsets bytes (3 parity bits in bits 0..2). Validate each key.
JNIEXPORT jlongArray JNICALL
Java_com_valkyrie_companion_ChamCrypto_nested(JNIEnv* env, jobject,
        jint uid, jint dist, jintArray jnt1, jintArray jnt2, jbyteArray jpar, jint nsets) {
    if (nsets <= 0 || nsets > 32) return env->NewLongArray(0);
    jint *nt1 = env->GetIntArrayElements(jnt1, nullptr);
    jint *nt2 = env->GetIntArrayElements(jnt2, nullptr);
    jbyte *par = env->GetByteArrayElements(jpar, nullptr);

    onyx::ChNestedSet sets[32];
    for (int i = 0; i < nsets; ++i) {
        sets[i].nt1 = (uint32_t)nt1[i];
        sets[i].nt2 = (uint32_t)nt2[i];
        sets[i].par = (uint8_t)par[i];
    }
    uint64_t keys[32];
    int n = onyx::nested_recover((uint32_t)uid, (uint32_t)dist, sets, nsets, keys, 32);

    env->ReleaseIntArrayElements(jnt1, nt1, JNI_ABORT);
    env->ReleaseIntArrayElements(jnt2, nt2, JNI_ABORT);
    env->ReleaseByteArrayElements(jpar, par, JNI_ABORT);

    if (n <= 0) return env->NewLongArray(0);
    jlongArray out = env->NewLongArray(n);
    jlong tmp[32];
    for (int i = 0; i < n && i < 32; ++i) tmp[i] = (jlong)keys[i];
    env->SetLongArrayRegion(out, 0, n, tmp);
    return out;
}

// staticNested: static-PRNG recovery from acquire samples -> candidate 48-bit keys.
// nt1/nt2 are nsets ints each; keyType is 0x60 (KEY_A) or 0x61 (KEY_B). Validate each key.
JNIEXPORT jlongArray JNICALL
Java_com_valkyrie_companion_ChamCrypto_staticNested(JNIEnv* env, jobject,
        jint uid, jint keyType, jintArray jnt1, jintArray jnt2, jint nsets) {
    if (nsets <= 0 || nsets > 32) return env->NewLongArray(0);
    jint *nt1 = env->GetIntArrayElements(jnt1, nullptr);
    jint *nt2 = env->GetIntArrayElements(jnt2, nullptr);

    onyx::ChStaticNestedSet sets[32];
    for (int i = 0; i < nsets; ++i) {
        sets[i].nt1 = (uint32_t)nt1[i];
        sets[i].nt2 = (uint32_t)nt2[i];
    }
    uint64_t keys[32];
    int n = onyx::static_nested_recover((uint32_t)uid, (uint8_t)keyType, sets, nsets, keys, 32);

    env->ReleaseIntArrayElements(jnt1, nt1, JNI_ABORT);
    env->ReleaseIntArrayElements(jnt2, nt2, JNI_ABORT);

    if (n <= 0) return env->NewLongArray(0);
    jlongArray out = env->NewLongArray(n);
    jlong tmp[32];
    for (int i = 0; i < n && i < 32; ++i) tmp[i] = (jlong)keys[i];
    env->SetLongArrayRegion(out, 0, n, tmp);
    return out;
}

} // extern "C"

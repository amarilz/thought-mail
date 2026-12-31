#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "recognize.h"

JNIEXPORT jbyteArray JNICALL
Java_com_amarildo_thoughtmail_AndroidTranscriber_recognize(
    JNIEnv *env, jobject self, jstring model, jstring vad, jstring lid, jfloatArray samples) {
    const char *modelPath = (*env)->GetStringUTFChars(env, model, NULL);
    const char *vadPath = modelPath ? (*env)->GetStringUTFChars(env, vad, NULL) : NULL;
    const char *lidPath = vadPath ? (*env)->GetStringUTFChars(env, lid, NULL) : NULL;
    jfloat *pcm = lidPath ? (*env)->GetFloatArrayElements(env, samples, NULL) : NULL;
    char *result = NULL;
    if (pcm) {
        result = thought_recognize(modelPath, vadPath, lidPath, pcm, (*env)->GetArrayLength(env, samples));
        (*env)->ReleaseFloatArrayElements(env, samples, pcm, JNI_ABORT);
    }
    if (lidPath) (*env)->ReleaseStringUTFChars(env, lid, lidPath);
    if (vadPath) (*env)->ReleaseStringUTFChars(env, vad, vadPath);
    if (modelPath) (*env)->ReleaseStringUTFChars(env, model, modelPath);
    if (!result) return NULL;
    jsize size = strlen(result);
    jbyteArray bytes = (*env)->NewByteArray(env, size);
    if (bytes) (*env)->SetByteArrayRegion(env, bytes, 0, size, (const jbyte *)result);
    free(result);
    return bytes;
}

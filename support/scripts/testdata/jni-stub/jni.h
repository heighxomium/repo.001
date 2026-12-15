/*
 * Minimal JNI stub so the ANDROID code path of app/src/main/cpp/sentinel.cpp can be
 * compile-checked on any host with a C++ compiler (including CI's unittest run).
 * It declares only what sentinel.cpp uses; it is never shipped or linked into the app.
 */
#pragma once
#include <stdarg.h>
#include <stdint.h>
typedef int jint;
typedef void *JavaVM;
typedef void *JNIEnv;
#define JNIEXPORT __attribute__((visibility("default")))
#define JNI_VERSION_1_6 0x00010006

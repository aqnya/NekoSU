// SPDX-License-Identifier: GPL-3.0-or-later
#include "log.hpp"

#include <android/log.h>

#include <cstdarg>
#include <cstdio>
#include <cstring>

void nc_log(int prio, const char *fmt, ...) {
    char buf[4096];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_write(prio, "NekoSU", buf);
}

void nc_log_trace(const char *fmt, ...) {
    char buf[4096];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
#ifndef NDEBUG
    __android_log_write(ANDROID_LOG_VERBOSE, "NekoSU", buf);
#else
    (void)buf;
#endif
}

void nc_log_debug(const char *fmt, ...) {
    char buf[4096];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
#ifdef NDEBUG
    (void)buf;
#else
    __android_log_write(ANDROID_LOG_DEBUG, "NekoSU", buf);
#endif
}

void nc_log_info(const char *fmt, ...) {
    char buf[4096];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_write(ANDROID_LOG_INFO, "NekoSU", buf);
}

void nc_log_warn(const char *fmt, ...) {
    char buf[4096];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_write(ANDROID_LOG_WARN, "NekoSU", buf);
}

void nc_log_error(const char *fmt, ...) {
    char buf[4096];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_write(ANDROID_LOG_ERROR, "NekoSU", buf);
}

// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <cstdarg>

__attribute__((format(printf, 2, 3))) void nc_log(int prio, const char *fmt, ...);
void nc_log_trace(const char *fmt, ...);
void nc_log_debug(const char *fmt, ...);
void nc_log_info(const char *fmt, ...);
void nc_log_warn(const char *fmt, ...);
void nc_log_error(const char *fmt, ...);

#define LOGT(...) nc_log_trace(__VA_ARGS__)
#define LOGD(...) nc_log_debug(__VA_ARGS__)
#define LOGI(...) nc_log_info(__VA_ARGS__)
#define LOGW(...) nc_log_warn(__VA_ARGS__)
#define LOGE(...) nc_log_error(__VA_ARGS__)

#define NC_BAIL(msg)                                                                               \
    do {                                                                                           \
        throw std::runtime_error(std::string(msg));                                                \
    } while (0)

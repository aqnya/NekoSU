// SPDX-License-Identifier: GPL-3.0-or-later
#include "kzcall.hpp"

#include "log.hpp"
#include "uapi/ioctl.h"

#include <sys/ioctl.h>
#include <unistd.h>

#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dirent.h>
#include <fstream>
#include <stdexcept>
#include <sys/stat.h>

namespace nc {

namespace {

constexpr const char *kFmacCtlName = "[fmac_ctl]";

bool ends_with_local(const char *s, const char *suffix) {
    size_t ls = strlen(s), lf = strlen(suffix);
    return ls >= lf && memcmp(s + ls - lf, suffix, lf) == 0;
}

int driver_fd() {
    static int cached = -1;
    if (cached >= 0)
        return cached;
    DIR *dir = opendir("/proc/self/fd");
    if (!dir)
        throw std::runtime_error("cannot scan /proc/self/fd");
    int found = -1;
    while (dirent *ent = readdir(dir)) {
        char *end = nullptr;
        long fd = strtol(ent->d_name, &end, 10);
        if (!end || *end != '\0' || fd < 0)
            continue;
        std::string link = "/proc/self/fd/" + std::string(ent->d_name);
        char target[256];
        ssize_t n = readlink(link.c_str(), target, sizeof(target) - 1);
        if (n <= 0)
            continue;
        target[n] = '\0';
        if (ends_with_local(target, kFmacCtlName)) {
            found = static_cast<int>(fd);
            break;
        }
    }
    closedir(dir);
    if (found < 0)
        throw std::runtime_error("could not retrieve the NekoSU control fd");
    cached = found;
    return cached;
}

std::vector<uint8_t> make_buffer(uint32_t flag, const uint8_t *data, size_t len) {
    std::vector<uint8_t> out(8 + len);
    memcpy(out.data(), &flag, 4);
    uint32_t size = static_cast<uint32_t>(len);
    memcpy(out.data() + 4, &size, 4);
    if (len)
        memcpy(out.data() + 8, data, len);
    return out;
}

int invoke(int fd, uint32_t flag, std::vector<uint8_t> &buffer) {
    int ret = static_cast<int>(ioctl(fd, IOC_CMD, buffer.data()));
    if (ret < 0) {
        char msg[128];
        snprintf(msg, sizeof(msg), "NekoSU ioctl %u failed: %s", flag, strerror(errno));
        throw std::runtime_error(msg);
    }
    return ret;
}

int call(uint32_t flag, void *data, size_t len) {
    int fd = driver_fd();
    auto buffer = make_buffer(flag, static_cast<const uint8_t *>(data), len);
    int ret = invoke(fd, flag, buffer);
    if (len)
        memcpy(data, buffer.data() + 8, len);
    return ret;
}

int call_in(uint32_t flag, const void *data, size_t len) {
    int fd = driver_fd();
    auto buffer = make_buffer(flag, static_cast<const uint8_t *>(data), len);
    return invoke(fd, flag, buffer);
}

} // namespace

void kz_set_manager_uid(uint32_t uid) { call(IOC_SET_MANAGER_UID, &uid, sizeof(uid)); }

int kz_set_sepolicy(const std::vector<uint8_t> &payload) {
    if (payload.empty())
        return 0;
    return call_in(IOC_SET_SEPOLICY, payload.data(), payload.size());
}

void kz_report_boot_complete() { call(IOC_MILESTONE, nullptr, 0); }

void kz_set_init_pgrp() { call(IOC_SET_INIT_PGRP, nullptr, 0); }

bool kz_check_kernel_safemode() { return call(IOC_GET_SAFEMODE, nullptr, 0) == 1; }

void kz_remove_profile(uint32_t uid) { call(IOC_REMOVE_PROFILE, &uid, sizeof(uid)); }

void kz_add_selinux_rule(const std::string &src, const std::string &tgt, const std::string &cls,
                         const std::string &perm, int effect, bool invert) {
    nksu_selrule rule{};
    strncpy(rule.src, src.c_str(), sizeof(rule.src) - 1);
    strncpy(rule.tgt, tgt.c_str(), sizeof(rule.tgt) - 1);
    strncpy(rule.cls, cls.c_str(), sizeof(rule.cls) - 1);
    strncpy(rule.perm, perm.c_str(), sizeof(rule.perm) - 1);
    rule.effect = effect;
    rule.invert = invert ? 1 : 0;
    call(IOC_SEL_ADD_RULE, &rule, sizeof(rule));
}

std::optional<std::string> kz_list_profiles() {
    try {
        std::vector<uint8_t> data(NKSU_PROFILE_TEXT_MAX, 0);
        call(IOC_GET_PROFILES, data.data(), data.size());
        return std::string(reinterpret_cast<char *>(data.data()));
    } catch (...) {
        return std::nullopt;
    }
}

std::optional<std::string> kz_module_version() {
    try {
        char data[64] = {};
        call(IOC_GET_VERSION, data, sizeof(data));
        return std::string(data);
    } catch (...) {
        return std::nullopt;
    }
}

std::optional<std::string> kz_feature_list() {
    try {
        std::vector<uint8_t> data(NKSU_FEATURE_TEXT_MAX, 0);
        call(IOC_FEATURE_LIST, data.data(), data.size());
        return std::string(reinterpret_cast<char *>(data.data()));
    } catch (...) {
        return std::nullopt;
    }
}

std::optional<uint64_t> kz_feature_get(int id) {
    try {
        nksu_uapi_feature feature{static_cast<uint32_t>(id), 0};
        call(IOC_FEATURE_GET, &feature, sizeof(feature));
        return static_cast<uint64_t>(feature.value);
    } catch (...) {
        return std::nullopt;
    }
}

} // namespace nc

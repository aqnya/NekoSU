// SPDX-License-Identifier: GPL-3.0-or-later
#include "kzcall.hpp"

#include "uapi/ioctl.h"

#include <dirent.h>
#include <sys/ioctl.h>
#include <sys/prctl.h>
#include <unistd.h>

#include <cerrno>
#include <cstdlib>
#include <cstring>
#include <vector>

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

    /* Ask the kernel to attach the control fd (manager process); ignore
     * failure because ncore already inherits one from the kernel. */
    prctl(NKSU_PRCTL_GET_CTL_FD, 0, 0, 0, 0);

    DIR *dir = opendir("/proc/self/fd");
    if (!dir)
        return -errno;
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
        return -ENODEV;
    cached = found;
    return cached;
}

} // namespace

#include <cerrno>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

namespace nc {

namespace {

int kz_ioc_impl(uint32_t flag, const void *in, void *out, size_t size) {
    int fd = driver_fd();
    if (fd < 0)
        return fd;

    std::vector<uint8_t> buffer(8 + size);
    memcpy(buffer.data(), &flag, sizeof(flag));
    uint32_t len = static_cast<uint32_t>(size);
    memcpy(buffer.data() + 4, &len, sizeof(len));
    if (size && in)
        memcpy(buffer.data() + 8, in, size);

    int ret = static_cast<int>(ioctl(fd, IOC_CMD, buffer.data()));
    if (ret < 0)
        return -errno;
    if (size && out)
        memcpy(out, buffer.data() + 8, size);
    return ret;
}

} // namespace

int kz_ioc(uint32_t flag, void *data, size_t size) {
    return kz_ioc_impl(flag, data, data, size);
}

int kz_set_manager_uid(uint32_t uid) {
    return kz_ioc_impl(IOC_SET_MANAGER_UID, &uid, nullptr, sizeof(uid));
}

int kz_set_sepolicy(const std::vector<uint8_t> &payload) {
    if (payload.empty())
        return 0;
    return kz_ioc_impl(IOC_SET_SEPOLICY, payload.data(), nullptr, payload.size());
}

int kz_report_boot_complete(void) { return kz_ioc(IOC_MILESTONE, nullptr, 0); }

int kz_set_init_pgrp(void) { return kz_ioc(IOC_SET_INIT_PGRP, nullptr, 0); }

int kz_check_kernel_safemode(bool *enabled) {
    int ret = kz_ioc(IOC_GET_SAFEMODE, nullptr, 0);
    if (ret < 0)
        return ret;
    if (enabled)
        *enabled = (ret == 1);
    return 0;
}

} // namespace nc

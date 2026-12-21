// SPDX-License-Identifier: GPL-3.0-or-later
#include "control.hpp"

#include <dirent.h>
#include <fcntl.h>
#include <sys/ioctl.h>
#include <sys/prctl.h>
#include <unistd.h>

#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include "logging.hpp"
#include "uapi/ioctl.h"

namespace nekosu::jni
{

namespace
{

constexpr const char *kCtlName = "[fmac_ctl]";

int g_ctl_fd = -1;

int scan_ctl_fd()
{
	DIR *dir = opendir("/proc/self/fd");
	if (dir == nullptr)
		return -1;

	int found = -1;
	while (dirent *entry = readdir(dir)) {
		if (entry->d_name[0] == '.')
			continue;

		char path[64];
		std::snprintf(path, sizeof(path), "/proc/self/fd/%s", entry->d_name);

		char buf[256];
		const ssize_t len = readlink(path, buf, sizeof(buf) - 1);
		if (len <= 0)
			continue;
		buf[len] = '\0';

		const std::string target(buf, static_cast<size_t>(len));
		if (target.ends_with(kCtlName)) {
			found = std::atoi(entry->d_name);
			break;
		}
	}

	closedir(dir);
	return found;
}

int ctl_fd()
{
	if (g_ctl_fd >= 0)
		return g_ctl_fd;

	errno = 0;
	const int ret = prctl(NKSU_PRCTL_GET_CTL_FD, 0, 0, 0, 0);
	if (ret < 0 && errno != 0) {
		LOGW("get ctl fd failed op=%d err=%s (kernel module not loaded, or app is not manager)",
		     NKSU_PRCTL_GET_CTL_FD, std::strerror(errno));
	}

	const int fd = scan_ctl_fd();
	if (fd < 0) {
		LOGW("ctl channel unavailable path=%s", kCtlName);
		return -1;
	}
	g_ctl_fd = fd;
	LOGI("ctl fd acquired fd=%d", fd);
	return fd;
}

} // namespace

int ioc(uint32_t flag, void *data, size_t size)
{
	const int fd = ctl_fd();
	if (fd < 0)
		return -ENODEV;

	std::vector<uint8_t> buffer(8 + size);
	std::memcpy(buffer.data(), &flag, sizeof(flag));
	const auto len = static_cast<uint32_t>(size);
	std::memcpy(buffer.data() + 4, &len, sizeof(len));
	if (size != 0)
		std::memcpy(buffer.data() + 8, data, size);

	const int ret = ioctl(fd, IOC_CMD, buffer.data());
	if (ret < 0) {
		const int err = errno;
		LOGE("ioctl failed flag=%u size=%zu err=%s", flag, size, std::strerror(err));
		return -err;
	}
	if (size != 0)
		std::memcpy(data, buffer.data() + 8, size);
	return ret;
}

} // namespace nekosu::jni

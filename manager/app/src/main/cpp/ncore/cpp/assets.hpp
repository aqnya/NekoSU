// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <string>

namespace nc {

extern "C" {
extern const unsigned char kAssetBusybox[];
extern const unsigned int kAssetBusyboxLen;
extern const char kAssetInstaller[];
extern const char kAssetBanner[];
}

void ensure_binaries(bool ignore_if_exist);

} // namespace nc

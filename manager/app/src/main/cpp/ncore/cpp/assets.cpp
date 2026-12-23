// SPDX-License-Identifier: GPL-3.0-or-later
#include "assets.hpp"

#include "defs.hpp"
#include "system_utils.hpp"

namespace nc {

void ensure_binaries(bool ignore_if_exist) {
    ensure_binary(kBusyboxPath, kAssetBusybox, kAssetBusyboxLen, ignore_if_exist);
}

} // namespace nc

// SPDX-License-Identifier: GPL-3.0-or-later
#include "assets.hpp"

#include "defs.hpp"
#include "system_utils.hpp"

#include "zstd.h"

#include <cstdint>
#include <limits>
#include <stdexcept>
#include <vector>

namespace nc {

void ensure_binaries(bool ignore_if_exist) {
    unsigned long long raw_size =
        ZSTD_getFrameContentSize(kAssetBusyboxZstd, kAssetBusyboxZstdLen);
    if (raw_size == ZSTD_CONTENTSIZE_ERROR || raw_size == ZSTD_CONTENTSIZE_UNKNOWN ||
        raw_size > std::numeric_limits<size_t>::max())
        throw std::runtime_error("cannot determine decompressed busybox size");
    std::vector<uint8_t> raw(static_cast<size_t>(raw_size));
    size_t result = ZSTD_decompress(raw.data(), raw.size(), kAssetBusyboxZstd,
                                    kAssetBusyboxZstdLen);
    if (ZSTD_isError(result))
        throw std::runtime_error(std::string("cannot decompress busybox: ") +
                                 ZSTD_getErrorName(result));
    if (result != raw.size())
        throw std::runtime_error("decompressed busybox size mismatch");
    ensure_binary(kBusyboxPath, raw.data(), raw.size(), ignore_if_exist);
}

} // namespace nc

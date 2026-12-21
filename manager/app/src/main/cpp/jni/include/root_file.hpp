// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <cstdint>
#include <vector>

namespace nekosu::jni
{

bool read_root_file(const char *path, std::vector<uint8_t> &out);

} // namespace nekosu::jni

// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <cstddef>
#include <cstdint>

namespace nekosu::jni
{

int ioc(uint32_t flag, void *data, size_t size);

} // namespace nekosu::jni

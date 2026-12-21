// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <cstdint>

namespace nekosu::jni
{

bool persist_profile(uint32_t uid, uint32_t root_uid, uint64_t caps, int32_t ns,
		     const char *domain);
bool remove_persisted_profile(uint32_t uid);
bool persist_feature(int32_t id, uint64_t value);

} // namespace nekosu::jni

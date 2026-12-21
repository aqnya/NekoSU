// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <jni.h>

#include <cstddef>
#include <cstdint>
#include <string>

namespace nekosu::jni
{

std::string cstr_to_string(const uint8_t *data, size_t size);
jstring new_string(JNIEnv *env, const std::string &value);

} // namespace nekosu::jni

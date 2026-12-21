// SPDX-License-Identifier: GPL-3.0-or-later
#include "jni_util.hpp"

namespace nekosu::jni
{

std::string cstr_to_string(const uint8_t *data, size_t size)
{
	const size_t end = [&] {
		for (size_t i = 0; i < size; ++i) {
			if (data[i] == '\0')
				return i;
		}
		return size;
	}();
	return std::string(reinterpret_cast<const char *>(data), end);
}

jstring new_string(JNIEnv *env, const std::string &value)
{
	return env->NewStringUTF(value.c_str());
}

} // namespace nekosu::jni

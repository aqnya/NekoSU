// SPDX-License-Identifier: GPL-3.0-or-later
#include "boot.hpp"

#include "boot.h"
#include "logging.hpp"

namespace nekosu::jni
{

std::optional<std::string> patch_init_boot(const char *image_path, const char *module_path,
					   const char *init_path, const char *output_path)
{
	LOGI("patch init_boot: image=%s module=%s init=%s out=%s", image_path, module_path,
	     init_path, output_path);

	char *err = nullptr;
	const int ret =
		nksu_boot_patch_init_boot(image_path, module_path, init_path, output_path, &err);
	if (ret == 0) {
		LOGI("patch init_boot: success");
		if (err != nullptr)
			nksu_boot_free_string(err);
		return std::nullopt;
	}

	if (err == nullptr) {
		LOGE("patch init_boot: failed (ret=%d) without error message", ret);
		return std::string("patch init_boot failed");
	}

	LOGE("patch init_boot: failed (ret=%d): %s", ret, err);
	std::string message(err);
	nksu_boot_free_string(err);
	return message;
}

} // namespace nekosu::jni

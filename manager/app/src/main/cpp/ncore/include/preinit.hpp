// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <cstdint>
#include <map>
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace nc {

void preinit_secure(const std::string &path, uint32_t mode, const std::string &con);
void preinit_sync(const std::string &ksu_dir,
                  const std::vector<std::string> &stale_ksu_dirs,
                  const std::map<std::string, std::string> &modules,
                  const std::string &con);
void preinit_on_boot_completed();
std::map<std::string, std::string> preinit_module_states();
std::optional<std::pair<std::string, std::string>> preinit_status_of(const std::string &id);

} // namespace nc

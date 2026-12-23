// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <cstdint>
#include <optional>
#include <string>
#include <vector>

namespace nc {

void kz_set_manager_uid(uint32_t uid);
int kz_set_sepolicy(const std::vector<uint8_t> &payload);
void kz_report_boot_complete();
void kz_set_init_pgrp();
bool kz_check_kernel_safemode();
void kz_remove_profile(uint32_t uid);
void kz_add_selinux_rule(const std::string &src, const std::string &tgt, const std::string &cls,
                         const std::string &perm, int effect, bool invert);
std::optional<std::string> kz_list_profiles();
std::optional<std::string> kz_module_version();
std::optional<std::string> kz_feature_list();
std::optional<uint64_t> kz_feature_get(int id);

} // namespace nc

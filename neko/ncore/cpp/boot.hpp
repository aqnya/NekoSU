// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <string>

#include "module.hpp"

namespace nc {

uint64_t antibrick_write_count(uint64_t value, bool increment);
bool antibrick_check_count(uint64_t threshold);
void antibrick_on_boot_completed();

void on_post_fs_data();
void run_stage(const std::string &stage, ScriptWait wait);
void on_services();
void on_boot_completed();
void soft_reboot();

} // namespace nc

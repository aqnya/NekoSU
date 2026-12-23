// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <string>
#include <vector>

namespace nc {

[[noreturn]] void resetprop_main(const std::vector<std::string> &args);
void load_system_prop_file(const std::string &path);

} // namespace nc

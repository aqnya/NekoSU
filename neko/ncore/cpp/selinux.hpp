// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <string>

namespace nc {

void lsetfilecon(const std::string &path, const std::string &con);
std::string lgetfilecon(const std::string &path);
void setsyscon(const std::string &path);
void restore_syscon(const std::string &dir);
void restorecon();

void sepolicy_live_patch(const std::string &policy);
void sepolicy_apply_file(const std::string &path);
void sepolicy_check_rule(const std::string &policy);

} // namespace nc

// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <chrono>
#include <functional>
#include <map>
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace nc {

enum class ModuleType { Active, Updated, All };

struct ScriptWait {
    enum class Kind { NoWait, Forever, Until };
    Kind kind = Kind::NoWait;
    std::chrono::steady_clock::time_point deadline{};

    static ScriptWait no_wait() { return {Kind::NoWait, {}}; }
    static ScriptWait forever() { return {Kind::Forever, {}}; }
    static ScriptWait until(std::chrono::steady_clock::time_point tp) {
        return {Kind::Until, tp};
    }
};

void validate_module_id(const std::string &module_id);
std::vector<std::pair<std::string, std::string>> get_common_script_envs(
    const std::optional<std::string> &module_id = std::nullopt);
void foreach_module(ModuleType type,
                    const std::function<void(const std::string &path)> &cb);
void load_sepolicy_rule();
void exec_script(const std::string &path, ScriptWait wait);
void exec_stage_script(const std::string &stage, ScriptWait wait);
void exec_common_scripts(const std::string &dir, ScriptWait wait);
void load_system_prop();
void prune_modules();
std::string preinit_ksu_dir();
std::string preinit_con(const std::string &dir);
void regenerate_preinit();
void handle_updated_modules();
void install_module(const std::string &zip);
void undo_uninstall_module(const std::string &id);
void uninstall_module(const std::string &id);
void run_action(const std::string &id);
void enable_module(const std::string &id);
void disable_module(const std::string &id);
void disable_all_modules();
std::map<std::string, std::string> read_module_prop(const std::string &module_path);
void list_modules();

} // namespace nc

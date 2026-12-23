// SPDX-License-Identifier: GPL-3.0-or-later
#include "boot.hpp"
#include "defs.hpp"
#include "log.hpp"
#include "manager.hpp"
#include "module.hpp"
#include "resetprop.hpp"
#include "selinux.hpp"
#include "system_utils.hpp"
#include "util.hpp"

#include <cstdio>
#include <cstring>
#include <iostream>
#include <stdexcept>
#include <string>
#include <vector>

namespace {

void print_usage() {
    std::cout << "NekoSU ncore " << nc::full_version() << "\n"
              << "Usage: ncore <command>\n"
              << "Commands:\n"
              << "  module install <zip>|undo-uninstall <id>|uninstall <id>|enable <id>|disable <id>|action <id>|list [--json]\n"
              << "  sepolicy patch <rule>|apply <file>|check <rule>\n"
              << "  post-fs-data | services | boot-completed | soft-reboot | install\n"
              << "  manager scan [cert_hash] [--packages-xml <path>]\n"
              << "  resetprop [args...]\n";
}

} // namespace

int main(int argc, char **argv) {
    try {
        std::string arg0 = argc > 0 && argv[0] ? argv[0] : "";
        if (nc::ends_with(arg0, "resetprop")) {
            std::vector<std::string> args;
            for (int i = 0; i < argc; i++)
                args.emplace_back(argv[i] ? argv[i] : "");
            nc::resetprop_main(args);
        }
        if (argc < 2) {
            print_usage();
            return 1;
        }
        std::string cmd = argv[1];
        if (cmd == "--version" || cmd == "-V") {
            std::cout << "ncore " << nc::full_version() << "\n";
            return 0;
        }
        if (cmd == "--help" || cmd == "-h") {
            print_usage();
            return 0;
        }
        if (cmd == "post-fs-data") {
            nc::on_post_fs_data();
        } else if (cmd == "services") {
            nc::on_services();
        } else if (cmd == "boot-completed") {
            nc::on_boot_completed();
        } else if (cmd == "soft-reboot") {
            nc::soft_reboot();
        } else if (cmd == "install") {
            nc::install();
        } else if (cmd == "resetprop") {
            std::vector<std::string> args = {"resetprop"};
            for (int i = 2; i < argc; i++)
                args.emplace_back(argv[i] ? argv[i] : "");
            nc::resetprop_main(args);
        } else if (cmd == "module") {
            if (argc < 3)
                throw std::runtime_error("module: missing subcommand");
            nc::switch_mnt_ns(1);
            std::string sub = argv[2];
            if (sub == "install") {
                if (argc < 4)
                    throw std::runtime_error("module install: missing zip");
                nc::install_module(argv[3]);
            } else if (sub == "undo-uninstall") {
                if (argc < 4)
                    throw std::runtime_error("module undo-uninstall: missing id");
                nc::undo_uninstall_module(argv[3]);
            } else if (sub == "uninstall") {
                if (argc < 4)
                    throw std::runtime_error("module uninstall: missing id");
                nc::uninstall_module(argv[3]);
            } else if (sub == "enable") {
                if (argc < 4)
                    throw std::runtime_error("module enable: missing id");
                nc::enable_module(argv[3]);
            } else if (sub == "disable") {
                if (argc < 4)
                    throw std::runtime_error("module disable: missing id");
                nc::disable_module(argv[3]);
            } else if (sub == "action") {
                if (argc < 4)
                    throw std::runtime_error("module action: missing id");
                nc::run_action(argv[3]);
            } else if (sub == "list") {
                nc::list_modules();
            } else {
                throw std::runtime_error("module: unknown subcommand " + sub);
            }
        } else if (cmd == "sepolicy") {
            if (argc < 3)
                throw std::runtime_error("sepolicy: missing subcommand");
            std::string sub = argv[2];
            if (sub == "patch") {
                if (argc < 4)
                    throw std::runtime_error("sepolicy patch: missing rule");
                nc::sepolicy_live_patch(argv[3]);
            } else if (sub == "apply") {
                if (argc < 4)
                    throw std::runtime_error("sepolicy apply: missing file");
                nc::sepolicy_apply_file(argv[3]);
            } else if (sub == "check") {
                if (argc < 4)
                    throw std::runtime_error("sepolicy check: missing rule");
                nc::sepolicy_check_rule(argv[3]);
            } else {
                throw std::runtime_error("sepolicy: unknown subcommand " + sub);
            }
        } else if (cmd == "manager") {
            if (argc < 3)
                throw std::runtime_error("manager: missing subcommand");
            if (std::string(argv[2]) == "--help" || std::string(argv[2]) == "-h") {
                std::cout << "Usage: ncore manager scan [CERT_HASH] [--packages-xml PATH]\n";
                return 0;
            }
            if (std::string(argv[2]) != "scan")
                throw std::runtime_error("manager: unknown subcommand " + std::string(argv[2]));
            std::string cert_hash;
            bool seen_cert = false;
            std::optional<std::string> packages_xml;
            for (int i = 3; i < argc; i++) {
                std::string arg = argv[i];
                if (arg == "-h" || arg == "--help") {
                    std::cout << "Usage: ncore manager scan [CERT_HASH] [--packages-xml PATH]\n";
                    return 0;
                } else if (arg == "--packages-xml") {
                    if (i + 1 >= argc)
                        throw std::runtime_error("manager scan: missing --packages-xml value");
                    packages_xml = argv[++i];
                } else if (nc::starts_with(arg, "--packages-xml=")) {
                    packages_xml = arg.substr(std::strlen("--packages-xml="));
                } else if (nc::starts_with(arg, "-") && arg != "-") {
                    throw std::runtime_error("manager scan: unexpected argument " + arg);
                } else if (seen_cert) {
                    throw std::runtime_error("manager scan: unexpected argument " + arg);
                } else {
                    cert_hash = arg;
                    seen_cert = true;
                }
            }
            std::string resolved = nc::resolve_cert_hash(cert_hash);
            nc::run_manager_scan(resolved, packages_xml);
        } else {
            throw std::runtime_error("unknown command: " + cmd);
        }
        return 0;
    } catch (const std::exception &e) {
        LOGE("Error: %s", e.what());
        fprintf(stderr, "Error: %s\n", e.what());
        return 1;
    } catch (...) {
        LOGE("Error: unknown exception");
        fprintf(stderr, "Error: unknown exception\n");
        return 1;
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <array>
#include <cstdint>
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace nc {

inline constexpr size_t kManagerCertHashLen = 32;
using CertHash = std::array<uint8_t, kManagerCertHashLen>;

inline constexpr const char *kPackagesXmlPath = "/data/system/packages.xml";
inline constexpr const char *kPackagesListPath = "/data/system/packages.list";
inline constexpr uint64_t kMaxPackagesXmlSize = 8 * 1024 * 1024;

struct Package {
    std::vector<uint8_t> cert;
    std::string name;
    uint32_t uid = 0;
    bool has_uid = false;
    std::string code_path;
    std::string native_lib_path;
};

CertHash parse_cert_hash(const std::string &hex);
Package verify_package_signature(const std::string &packages_xml, const CertHash &cert_hash);
std::optional<uint32_t> get_uid_from_packages_list(const std::string &packages_list,
                                                   const std::string &package_name);

std::pair<std::string, std::string> resolve_packages_paths(
    const std::optional<std::string> &packages_xml);
void run_manager_scan(const std::string &cert_hash,
                      const std::optional<std::string> &packages_xml);
std::string resolve_cert_hash(const std::string &cli_hash);
void run_boot_scan();

} // namespace nc

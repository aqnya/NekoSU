// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <array>
#include <cstdint>
#include <map>
#include <optional>
#include <string>
#include <vector>

namespace nc {

std::string read_text_file(const std::string &path);
std::vector<uint8_t> read_binary_file(const std::string &path);
void write_binary_file(const std::string &path, const void *data, size_t size);
void write_text_file(const std::string &path, const std::string &data);

bool path_exists(const std::string &path);
bool is_dir(const std::string &path);
bool is_file(const std::string &path);
bool is_executable_file(const std::string &path);

void ensure_dir_exists(const std::string &path);
void ensure_clean_dir(const std::string &path);
void ensure_file_exists(const std::string &path);
void remove_file_quiet(const std::string &path);

std::string trim(const std::string &s);
std::vector<std::string> split(const std::string &s, char delim);
std::vector<std::string> split_whitespace(const std::string &s);
std::string join(const std::vector<std::string> &parts, const std::string &sep);
bool starts_with(const std::string &s, const std::string &prefix);
bool ends_with(const std::string &s, const std::string &suffix);
std::string to_lower(std::string s);
std::string basename_of(const std::string &path);
std::string dirname_of(const std::string &path);
std::string path_join(const std::string &a, const std::string &b);

std::optional<std::string> getprop(const std::string &name);
std::array<uint8_t, 32> sha256_bytes(const void *data, size_t len);
std::string hex_string(const uint8_t *data, size_t len);
std::string json_escape(const std::string &s);
std::map<std::string, std::string> parse_properties(const std::string &content);

uint64_t zip_uncompressed_size(const std::string &zip_path);
std::vector<uint8_t> zip_extract_file_to_memory(const std::string &zip_path,
                                                const std::string &entry_name);
void zip_extract_all(const std::string &zip_path, const std::string &dest_dir);

} // namespace nc

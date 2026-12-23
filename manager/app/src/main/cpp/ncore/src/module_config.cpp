// SPDX-License-Identifier: GPL-3.0-or-later
#include "module_internal.hpp"

#include "defs.hpp"
#include "log.hpp"
#include "util.hpp"

#include <cstdint>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <map>
#include <stdexcept>
#include <string>
#include <vector>

namespace nc {
namespace module_config {

namespace {

constexpr uint32_t kModuleConfigMagic = 0x4b53554d; // "KSUM"
constexpr uint32_t kModuleConfigVersion = 1;

bool ascii_iequals(const std::string &a, const char *b) {
    size_t i = 0;
    for (; i < a.size() && b[i]; i++) {
        unsigned char ca = static_cast<unsigned char>(a[i]);
        unsigned char cb = static_cast<unsigned char>(b[i]);
        if (ca >= 'A' && ca <= 'Z')
            ca = static_cast<unsigned char>(ca - 'A' + 'a');
        if (cb >= 'A' && cb <= 'Z')
            cb = static_cast<unsigned char>(cb - 'A' + 'a');
        if (ca != cb)
            return false;
    }
    return i == a.size() && b[i] == '\0';
}

bool is_valid_utf8(const std::vector<uint8_t> &buf) {
    size_t i = 0;
    while (i < buf.size()) {
        uint8_t c = buf[i];
        if (c < 0x80) {
            i++;
            continue;
        }
        size_t need;
        uint32_t cp;
        if ((c & 0xe0) == 0xc0) {
            need = 1;
            cp = c & 0x1f;
            if (cp < 2)
                return false; // overlong
        } else if ((c & 0xf0) == 0xe0) {
            need = 2;
            cp = c & 0x0f;
        } else if ((c & 0xf8) == 0xf0) {
            need = 3;
            cp = c & 0x07;
            if (cp > 4)
                return false;
        } else {
            return false;
        }
        if (i + need >= buf.size())
            return false;
        for (size_t j = 1; j <= need; j++) {
            uint8_t cc = buf[i + j];
            if ((cc & 0xc0) != 0x80)
                return false;
            cp = (cp << 6) | (cc & 0x3f);
        }
        if (need == 2 && cp < 0x800)
            return false;
        if (need == 3 && cp < 0x10000)
            return false;
        if (cp > 0x10ffff || (cp >= 0xd800 && cp <= 0xdfff))
            return false;
        i += need + 1;
    }
    return true;
}

const char *config_filename(ConfigType type) {
    return type == ConfigType::Persist ? kPersistConfigName : kTempConfigName;
}

std::string config_dir(const std::string &module_id) {
    return path_join(kModuleConfigDir, module_id);
}

std::string config_path(const std::string &module_id, ConfigType type) {
    return path_join(config_dir(module_id), config_filename(type));
}

class BufferReader {
public:
    explicit BufferReader(const std::vector<uint8_t> &data) : data_(data) {}

    uint32_t read_u32(const std::string &context) {
        uint8_t b[4];
        read_exact(b, sizeof(b), context);
        return static_cast<uint32_t>(b[0]) | (static_cast<uint32_t>(b[1]) << 8) |
               (static_cast<uint32_t>(b[2]) << 16) | (static_cast<uint32_t>(b[3]) << 24);
    }

    std::vector<uint8_t> read_bytes(size_t len, const std::string &context) {
        if (len > data_.size() - pos_)
            throw std::runtime_error(context);
        std::vector<uint8_t> out(data_.begin() + static_cast<std::ptrdiff_t>(pos_),
                                 data_.begin() + static_cast<std::ptrdiff_t>(pos_ + len));
        pos_ += len;
        return out;
    }

private:
    void read_exact(uint8_t *out, size_t len, const std::string &context) {
        if (len > data_.size() - pos_)
            throw std::runtime_error(context);
        std::memcpy(out, data_.data() + pos_, len);
        pos_ += len;
    }

    const std::vector<uint8_t> &data_;
    size_t pos_ = 0;
};

} // namespace

bool parse_bool_config(const std::string &value) {
    std::string trimmed = trim(value);
    return ascii_iequals(trimmed, "true") || trimmed == "1";
}

std::map<std::string, std::string> load_config(const std::string &module_id, ConfigType type) {
    validate_module_id(module_id);

    const std::string path = config_path(module_id, type);
    if (!detail::fs_exists(path)) {
        LOGD("Config file not found: %s", path.c_str());
        return {};
    }

    std::vector<uint8_t> data;
    try {
        data = read_binary_file(path);
    } catch (const std::exception &e) {
        throw std::runtime_error("Failed to open config file: " + path + ": " + e.what());
    }

    BufferReader reader(data);

    uint32_t magic = reader.read_u32("Failed to read magic");
    if (magic != kModuleConfigMagic) {
        char buf[160];
        std::snprintf(buf, sizeof(buf),
                      "Invalid config magic: expected 0x%08x, got 0x%08x", kModuleConfigMagic,
                      magic);
        throw std::runtime_error(buf);
    }

    uint32_t version = reader.read_u32("Failed to read version");
    if (version != kModuleConfigVersion) {
        throw std::runtime_error("Unsupported config version: expected " +
                                 std::to_string(kModuleConfigVersion) + ", got " +
                                 std::to_string(version));
    }

    uint32_t count = reader.read_u32("Failed to read count");
    if (count > kMaxConfigCount) {
        throw std::runtime_error("Too many config entries: " + std::to_string(count) +
                                 " (max: " + std::to_string(kMaxConfigCount) + ")");
    }

    std::map<std::string, std::string> config;
    for (uint32_t i = 0; i < count; i++) {
        uint32_t key_len =
            reader.read_u32("Failed to read key length for entry " + std::to_string(i));
        if (key_len > kMaxConfigKeyLen) {
            throw std::runtime_error("Config key too long for entry " + std::to_string(i) + ": " +
                                     std::to_string(key_len) +
                                     " bytes (max: " + std::to_string(kMaxConfigKeyLen) + ")");
        }
        auto key_buf =
            reader.read_bytes(key_len, "Failed to read key data for entry " + std::to_string(i));
        if (!is_valid_utf8(key_buf))
            throw std::runtime_error("Invalid UTF-8 in key for entry " + std::to_string(i));
        std::string key(key_buf.begin(), key_buf.end());

        uint32_t value_len =
            reader.read_u32("Failed to read value length for entry " + std::to_string(i));
        if (value_len > kMaxConfigValueLen) {
            throw std::runtime_error("Config value too long for entry " + std::to_string(i) +
                                     ": " + std::to_string(value_len) +
                                     " bytes (max: " + std::to_string(kMaxConfigValueLen) + ")");
        }
        auto value_buf = reader.read_bytes(
            value_len, "Failed to read value data for entry " + std::to_string(i));
        if (!is_valid_utf8(value_buf))
            throw std::runtime_error("Invalid UTF-8 in value for entry " + std::to_string(i));
        std::string value(value_buf.begin(), value_buf.end());

        config[key] = std::move(value);
    }

    LOGD("Loaded %zu entries from %s", config.size(), path.c_str());
    return config;
}

std::map<std::string, std::string> merge_configs(const std::string &module_id) {
    validate_module_id(module_id);

    std::map<std::string, std::string> merged;
    try {
        merged = load_config(module_id, ConfigType::Persist);
    } catch (const std::exception &e) {
        LOGW("Failed to load persist config for module '%s': %s", module_id.c_str(), e.what());
    }

    std::map<std::string, std::string> temp;
    try {
        temp = load_config(module_id, ConfigType::Temp);
    } catch (const std::exception &e) {
        LOGW("Failed to load temp config for module '%s': %s", module_id.c_str(), e.what());
    }

    for (auto &kv : temp)
        merged[kv.first] = kv.second;
    return merged;
}

std::map<std::string, std::map<std::string, std::string>> get_all_module_configs() {
    const std::string root = kModuleConfigDir;
    if (!detail::fs_exists(root))
        return {};

    std::vector<std::string> names;
    try {
        names = detail::list_dir_names(root);
    } catch (const std::exception &e) {
        throw std::runtime_error("Failed to read config directory: " + root + ": " + e.what());
    }

    std::map<std::string, std::map<std::string, std::string>> all_configs;
    for (const auto &module_id : names) {
        std::string path = path_join(root, module_id);
        if (!is_dir(path))
            continue;
        try {
            auto config = merge_configs(module_id);
            if (!config.empty())
                all_configs[module_id] = std::move(config);
        } catch (const std::exception &e) {
            LOGW("Failed to load config for module '%s': %s", module_id.c_str(), e.what());
        }
    }
    return all_configs;
}

void clear_all_temp_configs() {
    const std::string root = kModuleConfigDir;
    if (!detail::fs_exists(root)) {
        LOGD("Config directory does not exist, nothing to clear");
        return;
    }

    std::vector<std::string> names;
    try {
        names = detail::list_dir_names(root);
    } catch (const std::exception &e) {
        throw std::runtime_error("Failed to read config directory: " + root + ": " + e.what());
    }

    size_t cleared_count = 0;
    for (const auto &name : names) {
        std::string dir = path_join(root, name);
        if (!is_dir(dir))
            continue;
        std::string temp_config = path_join(dir, kTempConfigName);
        if (!detail::fs_exists(temp_config))
            continue;
        if (::unlink(temp_config.c_str()) == 0) {
            LOGD("Cleared temp config: %s", temp_config.c_str());
            cleared_count++;
        } else {
            LOGW("Failed to clear temp config %s: %s", temp_config.c_str(), ::strerror(errno));
        }
    }

    if (cleared_count > 0)
        LOGD("Cleared %zu temp config file(s)", cleared_count);
}

void clear_module_configs(const std::string &module_id) {
    validate_module_id(module_id);

    const std::string dir = config_dir(module_id);
    if (!detail::fs_exists(dir))
        return;

    std::error_code ec;
    std::filesystem::remove_all(dir, ec);
    if (ec) {
        throw std::runtime_error("Failed to remove config directory: " + dir + ": " +
                                 ec.message());
    }
    LOGD("Cleared all configs for module: %s", module_id.c_str());
}

} // namespace module_config
} // namespace nc

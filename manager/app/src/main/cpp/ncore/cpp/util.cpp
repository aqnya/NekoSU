// SPDX-License-Identifier: GPL-3.0-or-later
#include "util.hpp"

#include "log.hpp"
#include "miniz/miniz.h"
#include "lzmasdk/7zCrc.h"
#include "lzmasdk/Alloc.h"
#include "lzmasdk/LzmaDec.h"
#include "lzmasdk/Sha256.h"
#include "lzmasdk/Xz.h"
#include "lzmasdk/XzCrc64.h"

#include <zlib.h>

#include "infback9/infback9.h"

#include <algorithm>
#include <cctype>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <mutex>
#include <sstream>
#include <stdexcept>
#include <sys/stat.h>
#include <sys/system_properties.h>
#include <unistd.h>

namespace fs = std::filesystem;

namespace nc {

std::string read_text_file(const std::string &path) {
    auto data = read_binary_file(path);
    return std::string(data.begin(), data.end());
}

std::vector<uint8_t> read_binary_file(const std::string &path) {
    int fd = open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0)
        throw std::runtime_error("cannot read " + path + ": " + strerror(errno));
    std::vector<uint8_t> out;
    uint8_t buf[65536];
    for (;;) {
        ssize_t n = read(fd, buf, sizeof(buf));
        if (n > 0) {
            out.insert(out.end(), buf, buf + n);
        } else if (n == 0) {
            break;
        } else if (errno != EINTR) {
            int err = errno;
            close(fd);
            throw std::runtime_error("cannot read " + path + ": " + strerror(err));
        }
    }
    close(fd);
    return out;
}

void write_binary_file(const std::string &path, const void *data, size_t size) {
    int fd = open(path.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0666);
    if (fd < 0)
        throw std::runtime_error("cannot write " + path + ": " + strerror(errno));
    const uint8_t *p = static_cast<const uint8_t *>(data);
    size_t remaining = size;
    while (remaining > 0) {
        ssize_t n = write(fd, p, remaining);
        if (n < 0) {
            if (errno == EINTR)
                continue;
            int err = errno;
            close(fd);
            throw std::runtime_error("cannot write " + path + ": " + strerror(err));
        }
        p += n;
        remaining -= static_cast<size_t>(n);
    }
    if (close(fd) != 0)
        throw std::runtime_error("cannot close " + path + ": " + strerror(errno));
}

void write_text_file(const std::string &path, const std::string &data) {
    write_binary_file(path, data.data(), data.size());
}

bool path_exists(const std::string &path) {
    struct stat st{};
    return stat(path.c_str(), &st) == 0;
}

bool is_dir(const std::string &path) {
    struct stat st{};
    return stat(path.c_str(), &st) == 0 && S_ISDIR(st.st_mode);
}

bool is_file(const std::string &path) {
    struct stat st{};
    return stat(path.c_str(), &st) == 0 && S_ISREG(st.st_mode);
}

bool is_executable_file(const std::string &path) {
    struct stat st{};
    if (stat(path.c_str(), &st) != 0 || !S_ISREG(st.st_mode))
        return false;
    return access(path.c_str(), X_OK) == 0;
}

void ensure_dir_exists(const std::string &path) {
    std::error_code ec;
    fs::create_directories(path, ec);
    if (!is_dir(path))
        throw std::runtime_error("cannot create directory " + path + ": " + ec.message());
}

void ensure_clean_dir(const std::string &path) {
    std::error_code ec;
    fs::remove_all(path, ec);
    if (ec)
        throw std::runtime_error("cannot clean directory " + path + ": " + ec.message());
    ensure_dir_exists(path);
}

void ensure_file_exists(const std::string &path) {
    int fd = open(path.c_str(), O_WRONLY | O_CREAT | O_EXCL | O_CLOEXEC, 0644);
    if (fd >= 0) {
        close(fd);
        return;
    }
    if (errno == EEXIST && is_file(path))
        return;
    throw std::runtime_error(path + " is not a regular file: " + strerror(errno));
}

void remove_file_quiet(const std::string &path) {
    std::error_code ec;
    fs::remove(path, ec);
}

std::string trim(const std::string &s) {
    size_t b = 0, e = s.size();
    while (b < e && std::isspace(static_cast<unsigned char>(s[b])))
        b++;
    while (e > b && std::isspace(static_cast<unsigned char>(s[e - 1])))
        e--;
    return s.substr(b, e - b);
}

std::vector<std::string> split(const std::string &s, char delim) {
    std::vector<std::string> out;
    std::string cur;
    for (char c : s) {
        if (c == delim) {
            out.push_back(cur);
            cur.clear();
        } else {
            cur.push_back(c);
        }
    }
    out.push_back(cur);
    return out;
}

std::vector<std::string> split_whitespace(const std::string &s) {
    std::istringstream in(s);
    std::vector<std::string> out;
    std::string part;
    while (in >> part)
        out.push_back(part);
    return out;
}

std::string join(const std::vector<std::string> &parts, const std::string &sep) {
    std::string out;
    for (size_t i = 0; i < parts.size(); i++) {
        if (i)
            out += sep;
        out += parts[i];
    }
    return out;
}

bool starts_with(const std::string &s, const std::string &prefix) {
    return s.size() >= prefix.size() && s.compare(0, prefix.size(), prefix) == 0;
}

bool ends_with(const std::string &s, const std::string &suffix) {
    return s.size() >= suffix.size() &&
           s.compare(s.size() - suffix.size(), suffix.size(), suffix) == 0;
}

std::string to_lower(std::string s) {
    for (char &c : s)
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}

std::string basename_of(const std::string &path) {
    return fs::path(path).filename().string();
}

std::string dirname_of(const std::string &path) {
    return fs::path(path).parent_path().string();
}

std::string path_join(const std::string &a, const std::string &b) {
    return (fs::path(a) / b).string();
}

std::optional<std::string> getprop(const std::string &name) {
    char value[92] = {};
    int len = __system_property_get(name.c_str(), value);
    if (len <= 0)
        return std::nullopt;
    return std::string(value, static_cast<size_t>(len));
}

// ---- SHA-256 ----
namespace {
inline uint32_t rotr(uint32_t x, uint32_t n) { return (x >> n) | (x << (32 - n)); }
const uint32_t K256[64] = {
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4,
    0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe,
    0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f,
    0x4a7484aa, 0x5cb0a9dc, 0x76f988da, 0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7,
    0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85, 0x2e1b2138, 0x4d2c6dfc,
    0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b,
    0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070, 0x19a4c116,
    0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7,
    0xc67178f2};
} // namespace

std::array<uint8_t, 32> sha256_bytes(const void *data, size_t len) {
    uint32_t h[8] = {0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
                     0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19};
    std::vector<uint8_t> msg(static_cast<const uint8_t *>(data),
                             static_cast<const uint8_t *>(data) + len);
    uint64_t bitlen = static_cast<uint64_t>(len) * 8;
    msg.push_back(0x80);
    while ((msg.size() % 64) != 56)
        msg.push_back(0);
    for (int i = 7; i >= 0; i--)
        msg.push_back(static_cast<uint8_t>(bitlen >> (i * 8)));
    for (size_t off = 0; off < msg.size(); off += 64) {
        uint32_t w[64];
        for (int i = 0; i < 16; i++)
            w[i] = (uint32_t(msg[off + i * 4]) << 24) | (uint32_t(msg[off + i * 4 + 1]) << 16) |
                   (uint32_t(msg[off + i * 4 + 2]) << 8) | msg[off + i * 4 + 3];
        for (int i = 16; i < 64; i++) {
            uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
            uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16] + s0 + w[i - 7] + s1;
        }
        uint32_t a = h[0], b = h[1], c = h[2], d = h[3], e = h[4], f = h[5], g = h[6],
                 hh = h[7];
        for (int i = 0; i < 64; i++) {
            uint32_t s1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
            uint32_t ch = (e & f) ^ (~e & g);
            uint32_t temp1 = hh + s1 + ch + K256[i] + w[i];
            uint32_t s0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
            uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
            uint32_t temp2 = s0 + maj;
            hh = g; g = f; f = e; e = d + temp1; d = c; c = b; b = a; a = temp1 + temp2;
        }
        h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh;
    }
    std::array<uint8_t, 32> out{};
    for (int i = 0; i < 8; i++)
        for (int j = 0; j < 4; j++)
            out[i * 4 + j] = static_cast<uint8_t>(h[i] >> (24 - j * 8));
    return out;
}

std::string hex_string(const uint8_t *data, size_t len) {
    static const char *digits = "0123456789abcdef";
    std::string out;
    out.reserve(len * 2);
    for (size_t i = 0; i < len; i++) {
        out.push_back(digits[data[i] >> 4]);
        out.push_back(digits[data[i] & 0xf]);
    }
    return out;
}

std::string json_escape(const std::string &s) {
    std::string out;
    out.reserve(s.size() + 2);
    out.push_back('"');
    for (unsigned char c : s) {
        switch (c) {
        case '"': out += "\\\""; break;
        case '\\': out += "\\\\"; break;
        case '\b': out += "\\b"; break;
        case '\f': out += "\\f"; break;
        case '\n': out += "\\n"; break;
        case '\r': out += "\\r"; break;
        case '\t': out += "\\t"; break;
        default:
            if (c < 0x20) {
                char buf[8];
                snprintf(buf, sizeof(buf), "\\u%04x", c);
                out += buf;
            } else {
                out.push_back(static_cast<char>(c));
            }
        }
    }
    out.push_back('"');
    return out;
}

namespace {

bool is_prop_space(char c) { return c == ' ' || c == '\t' || c == '\f'; }

void append_utf8(std::string &out, uint32_t cp) {
    if (cp <= 0x7f) {
        out.push_back(static_cast<char>(cp));
    } else if (cp <= 0x7ff) {
        out.push_back(static_cast<char>(0xc0 | (cp >> 6)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3f)));
    } else if (cp <= 0xffff) {
        out.push_back(static_cast<char>(0xe0 | (cp >> 12)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3f)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3f)));
    } else {
        out.push_back(static_cast<char>(0xf0 | (cp >> 18)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3f)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3f)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3f)));
    }
}

uint32_t read_unicode_escape(const std::string &s, size_t &i) {
    if (i + 4 > s.size())
        throw std::runtime_error("malformed \\uxxxx encoding");
    uint32_t value = 0;
    for (int k = 0; k < 4; k++) {
        char c = s[i++];
        uint32_t digit;
        if (c >= '0' && c <= '9')
            digit = static_cast<uint32_t>(c - '0');
        else if (c >= 'a' && c <= 'f')
            digit = static_cast<uint32_t>(c - 'a' + 10);
        else if (c >= 'A' && c <= 'F')
            digit = static_cast<uint32_t>(c - 'A' + 10);
        else
            throw std::runtime_error("malformed \\uxxxx encoding");
        value = (value << 4) | digit;
    }
    return value;
}

void decode_prop_escape(const std::string &line, size_t &i, std::string &out) {
    if (i >= line.size())
        return;
    char c = line[i++];
    switch (c) {
    case 't': out.push_back('\t'); break;
    case 'n': out.push_back('\n'); break;
    case 'r': out.push_back('\r'); break;
    case 'f': out.push_back('\f'); break;
    case 'b': out.push_back('\b'); break;
    case 'u': {
        uint32_t cp = read_unicode_escape(line, i);
        if (cp >= 0xd800 && cp <= 0xdbff) {
            if (i + 1 >= line.size() || line[i] != '\\' || line[i + 1] != 'u')
                throw std::runtime_error("unpaired UTF-16 surrogate in properties");
            i += 2;
            uint32_t low = read_unicode_escape(line, i);
            if (low < 0xdc00 || low > 0xdfff)
                throw std::runtime_error("unpaired UTF-16 surrogate in properties");
            cp = 0x10000 + ((cp - 0xd800) << 10) + (low - 0xdc00);
        } else if (cp >= 0xdc00 && cp <= 0xdfff) {
            throw std::runtime_error("unpaired UTF-16 surrogate in properties");
        }
        append_utf8(out, cp);
        break;
    }
    default:
        out.push_back(c);
        break;
    }
}

std::pair<std::string, std::string> parse_property_line(const std::string &raw) {
    size_t start = 0;
    while (start < raw.size() && is_prop_space(raw[start]))
        start++;
    std::string key;
    size_t i = start;
    while (i < raw.size()) {
        char c = raw[i];
        if (c == '\\') {
            i++;
            decode_prop_escape(raw, i, key);
            continue;
        }
        if (c == '=' || c == ':' || is_prop_space(c))
            break;
        key.push_back(c);
        i++;
    }
    if (i < raw.size()) {
        if (is_prop_space(raw[i])) {
            while (i < raw.size() && is_prop_space(raw[i]))
                i++;
            if (i < raw.size() && (raw[i] == '=' || raw[i] == ':'))
                i++;
        } else {
            i++;
        }
        while (i < raw.size() && is_prop_space(raw[i]))
            i++;
    }
    std::string value;
    while (i < raw.size()) {
        char c = raw[i++];
        if (c == '\\')
            decode_prop_escape(raw, i, value);
        else
            value.push_back(c);
    }
    return {key, value};
}

} // namespace

std::map<std::string, std::string> parse_properties(const std::string &content) {
    std::map<std::string, std::string> out;
    size_t i = 0;
    const size_t n = content.size();
    while (i < n) {
        // Read one logical line, honoring backslash continuation and CR/LF/CRLF endings.
        std::string raw;
        bool first_physical = true;
        bool comment_or_blank = false;
        for (;;) {
            size_t line_start = i;
            while (i < n && content[i] != '\n' && content[i] != '\r')
                i++;
            std::string physical = content.substr(line_start, i - line_start);
            if (i < n) {
                if (content[i] == '\r' && i + 1 < n && content[i + 1] == '\n')
                    i += 2;
                else
                    i += 1;
            }
            if (first_physical) {
                size_t lead = 0;
                while (lead < physical.size() && is_prop_space(physical[lead]))
                    lead++;
                if (lead == physical.size() || physical[lead] == '#' ||
                    physical[lead] == '!') {
                    comment_or_blank = true;
                    break;
                }
            } else {
                size_t ws = 0;
                while (ws < physical.size() && is_prop_space(physical[ws]))
                    ws++;
                physical.erase(0, ws);
            }
            size_t trailing_backslashes = 0;
            while (trailing_backslashes < physical.size() &&
                   physical[physical.size() - 1 - trailing_backslashes] == '\\')
                trailing_backslashes++;
            bool continues = (trailing_backslashes % 2) == 1;
            if (continues)
                physical.pop_back();
            raw += physical;
            first_physical = false;
            if (!continues)
                break;
        }
        if (comment_or_blank || raw.empty())
            continue;
        auto [key, value] = parse_property_line(raw);
        out[key] = value;
    }
    return out;
}

// ---- zip: miniz container; infback9 Deflate64; LZMA SDK LZMA/XZ ----
namespace {

struct D64Input {
    const uint8_t *data;
    size_t size;
    size_t pos;
};

struct D64Output {
    uint8_t *data;
    size_t cap;
    size_t pos;
};

unsigned d64_in_cb(void *desc, z_const unsigned char **buf) {
    auto *in = static_cast<D64Input *>(desc);
    if (in->pos >= in->size)
        return 0;
    size_t remaining = in->size - in->pos;
    unsigned take = remaining > 65536 ? 65536 : static_cast<unsigned>(remaining);
    *buf = const_cast<unsigned char *>(in->data + in->pos);
    in->pos += take;
    return take;
}

int d64_out_cb(void *desc, unsigned char *buf, unsigned len) {
    auto *out = static_cast<D64Output *>(desc);
    if (len > out->cap - out->pos)
        return 1;
    if (len)
        memcpy(out->data + out->pos, buf, len);
    out->pos += len;
    return 0;
}

std::vector<uint8_t> decode_deflate64(const std::vector<uint8_t> &src, size_t expected,
                                      const std::string &name) {
    std::vector<uint8_t> out(expected);
    std::vector<uint8_t> window(65536);
    z_stream strm{};
    int ret = inflateBack9Init(&strm, window.data());
    if (ret != Z_OK)
        throw std::runtime_error("cannot init Deflate64 decoder for " + name);
    D64Input in{src.data(), src.size(), 0};
    D64Output out_desc{out.data(), out.size(), 0};
    ret = inflateBack9(&strm, d64_in_cb, &in, d64_out_cb, &out_desc);
    inflateBack9End(&strm);
    if (ret != Z_STREAM_END || out_desc.pos != expected)
        throw std::runtime_error("cannot decode Deflate64 entry " + name + ": code " +
                                 std::to_string(ret));
    return out;
}

void init_codec_tables() {
    static std::once_flag once;
    std::call_once(once, [] {
        CrcGenerateTable();
        Crc64GenerateTable();
        Sha256Prepare();
    });
}

std::vector<uint8_t> decode_zip_lzma(const std::vector<uint8_t> &src, size_t expected,
                                     const std::string &name) {
    if (src.size() < 9)
        throw std::runtime_error("truncated ZIP LZMA entry " + name);
    size_t props_size = static_cast<size_t>(src[2]) | (static_cast<size_t>(src[3]) << 8);
    if (props_size != 5 || src.size() < 4 + props_size)
        throw std::runtime_error("invalid ZIP LZMA properties for " + name);
    std::vector<uint8_t> out(expected ? expected : 1);
    SizeT dst_len = expected;
    SizeT src_len = src.size() - 4 - props_size;
    ELzmaStatus status = LZMA_STATUS_NOT_SPECIFIED;
    SRes res = LzmaDecode(out.data(), &dst_len, src.data() + 4 + props_size, &src_len,
                          src.data() + 4, static_cast<unsigned>(props_size), LZMA_FINISH_ANY,
                          &status, &g_Alloc);
    if (res != SZ_OK || dst_len != expected)
        throw std::runtime_error("cannot decode LZMA entry " + name + ": code " +
                                 std::to_string(res));
    out.resize(static_cast<size_t>(dst_len));
    return out;
}

std::vector<uint8_t> decode_xz(const std::vector<uint8_t> &src, size_t expected,
                               const std::string &name) {
    init_codec_tables();
    std::vector<uint8_t> out(expected ? expected : 1);
    CXzUnpacker unpacker{};
    XzUnpacker_Construct(&unpacker, &g_Alloc);
    XzUnpacker_Init(&unpacker);
    SizeT dst_len = expected;
    SizeT src_len = src.size();
    ECoderStatus status = CODER_STATUS_NOT_SPECIFIED;
    SRes res = XzUnpacker_CodeFull(&unpacker, out.data(), &dst_len, src.data(), &src_len,
                                   CODER_FINISH_END, &status);
    bool finished = XzUnpacker_IsStreamWasFinished(&unpacker) != 0;
    XzUnpacker_Free(&unpacker);
    if (res != SZ_OK || dst_len != expected || !finished)
        throw std::runtime_error("cannot decode XZ entry " + name + ": code " +
                                 std::to_string(res));
    out.resize(static_cast<size_t>(dst_len));
    return out;
}

class ZipReader {
public:
    explicit ZipReader(const std::string &path) {
        if (!mz_zip_reader_init_file(&archive_, path.c_str(), 0))
            throw std::runtime_error("cannot open zip " + path + ": " + error());
    }

    ~ZipReader() {
        if (opened_)
            mz_zip_reader_end(&archive_);
    }

    ZipReader(const ZipReader &) = delete;
    ZipReader &operator=(const ZipReader &) = delete;

    mz_zip_archive &archive() { return archive_; }
    mz_uint count() { return mz_zip_reader_get_num_files(&archive_); }

    std::string error() {
        return mz_zip_get_error_string(mz_zip_get_last_error(&archive_));
    }

    mz_zip_archive_file_stat stat(mz_uint index, const std::string &name) {
        mz_zip_archive_file_stat st{};
        if (!mz_zip_reader_file_stat(&archive_, index, &st))
            throw std::runtime_error("cannot stat zip entry " + name + ": " + error());
        return st;
    }

    std::string filename(mz_uint index) {
        mz_uint need = mz_zip_reader_get_filename(&archive_, index, nullptr, 0);
        if (need == 0)
            throw std::runtime_error("cannot read zip entry name: " + error());
        std::vector<char> buf(need, '\0');
        if (mz_zip_reader_get_filename(&archive_, index, buf.data(), need) == 0)
            throw std::runtime_error("cannot read zip entry name: " + error());
        return std::string(buf.data());
    }

    std::vector<uint8_t> extract(mz_uint index, const mz_zip_archive_file_stat &st,
                                 const std::string &name) {
        if (st.m_is_directory)
            return {};
        if (st.m_is_encrypted)
            throw std::runtime_error("encrypted zip entry is not supported: " + name);
        size_t expected = static_cast<size_t>(st.m_uncomp_size);
        std::vector<uint8_t> out;
        if (st.m_method == 0 || st.m_method == 8) {
            size_t size = 0;
            void *raw = mz_zip_reader_extract_to_heap(&archive_, index, &size, 0);
            if (!raw)
                throw std::runtime_error("cannot extract zip entry " + name + ": " + error());
            out.assign(static_cast<const uint8_t *>(raw),
                       static_cast<const uint8_t *>(raw) + size);
            mz_free(raw);
        } else {
            size_t size = 0;
            void *raw = mz_zip_reader_extract_to_heap(
                &archive_, index, &size, MZ_ZIP_FLAG_COMPRESSED_DATA);
            if (!raw)
                throw std::runtime_error("cannot read compressed zip entry " + name + ": " +
                                         error());
            std::vector<uint8_t> compressed(static_cast<const uint8_t *>(raw),
                                            static_cast<const uint8_t *>(raw) + size);
            mz_free(raw);
            switch (st.m_method) {
            case 9:
                out = decode_deflate64(compressed, expected, name);
                break;
            case 14:
                out = decode_zip_lzma(compressed, expected, name);
                break;
            case 95:
                out = decode_xz(compressed, expected, name);
                break;
            default:
                throw std::runtime_error("unsupported zip compression method " +
                                         std::to_string(st.m_method) + " for " + name);
            }
        }
        uint32_t crc = 0;
        if (!out.empty())
            crc = static_cast<uint32_t>(mz_crc32(MZ_CRC32_INIT, out.data(), out.size()));
        if (crc != st.m_crc32)
            throw std::runtime_error("zip CRC mismatch for " + name);
        return out;
    }

private:
    mz_zip_archive archive_{};
    bool opened_ = true;
};

std::string normalize_symlink_target(const std::string &link_rel,
                                     const std::string &target) {
    if (target.empty() || target[0] == '/' || target.find('\0') != std::string::npos)
        throw std::runtime_error("unsafe zip symlink target: " + target);
    auto link_parts = split(link_rel, '/');
    std::vector<std::string> link_dir(link_parts.begin(), link_parts.end() - 1);
    std::vector<std::string> resolved = link_dir;
    for (const auto &part : split(target, '/')) {
        if (part.empty() || part == ".")
            continue;
        if (part == "..") {
            if (resolved.empty())
                throw std::runtime_error("zip symlink escapes module: " + target);
            resolved.pop_back();
        } else {
            resolved.push_back(part);
        }
    }
    if (resolved.empty())
        throw std::runtime_error("unsafe zip symlink target: " + target);
    size_t common = 0;
    while (common < link_dir.size() && common < resolved.size() &&
           link_dir[common] == resolved[common])
        common++;
    std::vector<std::string> relative;
    for (size_t i = common; i < link_dir.size(); i++)
        relative.push_back("..");
    for (size_t i = common; i < resolved.size(); i++)
        relative.push_back(resolved[i]);
    return relative.empty() ? "." : join(relative, "/");
}

} // namespace

uint64_t zip_uncompressed_size(const std::string &zip_path) {
    ZipReader zip(zip_path);
    uint64_t total = 0;
    mz_uint count = zip.count();
    for (mz_uint i = 0; i < count; i++) {
        std::string name = zip.filename(i);
        auto st = zip.stat(i, name);
        total += st.m_uncomp_size;
    }
    return total;
}

std::vector<uint8_t> zip_extract_file_to_memory(const std::string &zip_path,
                                                const std::string &entry_name) {
    ZipReader zip(zip_path);
    mz_uint count = zip.count();
    for (mz_uint i = 0; i < count; i++) {
        std::string name = zip.filename(i);
        if (name != entry_name)
            continue;
        auto st = zip.stat(i, name);
        return zip.extract(i, st, name);
    }
    throw std::runtime_error("zip entry not found: " + entry_name);
}

void zip_extract_all(const std::string &zip_path, const std::string &dest_dir) {
    ZipReader zip(zip_path);
    mz_uint count = zip.count();
    for (mz_uint i = 0; i < count; i++) {
        std::string name = zip.filename(i);
        if (name.empty())
            continue;
        if (name[0] == '/' || name.find('\0') != std::string::npos)
            throw std::runtime_error("unsafe zip entry: " + name);
        std::string out_path = dest_dir;
        std::string rel_path;
        for (const auto &part : split(name, '/')) {
            if (part.empty() || part == ".")
                continue;
            if (part == "..")
                throw std::runtime_error("unsafe zip entry: " + name);
            out_path = path_join(out_path, part);
            rel_path = rel_path.empty() ? part : rel_path + "/" + part;
        }
        if (rel_path.empty())
            continue;
        auto st = zip.stat(i, name);
        uint32_t unix_mode = (st.m_external_attr >> 16) & 0xffff;
        if (st.m_is_directory || name.back() == '/') {
            ensure_dir_exists(out_path);
            if ((unix_mode & 0777) && chmod(out_path.c_str(), unix_mode & 0777) != 0)
                throw std::runtime_error("cannot chmod " + out_path + ": " + strerror(errno));
            continue;
        }
        ensure_dir_exists(dirname_of(out_path));
        auto content = zip.extract(i, st, name);
        if ((unix_mode & S_IFMT) == S_IFLNK) {
            std::string target(content.begin(), content.end());
            std::string safe_target = normalize_symlink_target(rel_path, target);
            std::error_code ec;
            fs::remove(out_path, ec);
            fs::create_symlink(safe_target, out_path, ec);
            if (ec)
                throw std::runtime_error("cannot create zip symlink " + out_path + ": " +
                                         ec.message());
            continue;
        }
        write_binary_file(out_path, content.data(), content.size());
        uint32_t mode = unix_mode & 0777;
        if (chmod(out_path.c_str(), mode ? mode : 0644) != 0)
            throw std::runtime_error("cannot chmod " + out_path + ": " + strerror(errno));
    }
}

} // namespace nc

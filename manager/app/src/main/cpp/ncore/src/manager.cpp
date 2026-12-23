// SPDX-License-Identifier: GPL-3.0-or-later
#include "manager.hpp"

#include "defs.hpp"
#include "kzcall.hpp"
#include "log.hpp"
#include "util.hpp"

#include <sys/stat.h>

#include <cerrno>
#include <cstdint>
#include <cstring>
#include <fstream>
#include <optional>
#include <stdexcept>
#include <string>
#include <vector>

namespace nc {

namespace {

// ---- ABX (Android Binary XML) reader ---- //

constexpr uint8_t kAbxTokenStartDocument = 0;
constexpr uint8_t kAbxTokenEndDocument = 1;
constexpr uint8_t kAbxTokenStartTag = 2;
constexpr uint8_t kAbxTokenEndTag = 3;
constexpr uint8_t kAbxTokenText = 4;
constexpr uint8_t kAbxTokenAttribute = 15;

constexpr uint8_t kAbxTypeNull = 0x10;
constexpr uint8_t kAbxTypeString = 0x20;
constexpr uint8_t kAbxTypeStringInterned = 0x30;
constexpr uint8_t kAbxTypeBytesHex = 0x40;
constexpr uint8_t kAbxTypeBytesBase64 = 0x50;
constexpr uint8_t kAbxTypeInt = 0x60;
constexpr uint8_t kAbxTypeIntHex = 0x70;
constexpr uint8_t kAbxTypeLong = 0x80;
constexpr uint8_t kAbxTypeLongHex = 0x90;
constexpr uint8_t kAbxTypeFloat = 0xa0;
constexpr uint8_t kAbxTypeDouble = 0xb0;
constexpr uint8_t kAbxTypeBooleanTrue = 0xc0;
constexpr uint8_t kAbxTypeBooleanFalse = 0xd0;

constexpr uint16_t kAbxInternedSentinel = 0xffff;
constexpr size_t kAbxMaxInternedStrings = 512;

constexpr char kAbxMagic[4] = {'A', 'B', 'X', '\0'};

std::string utf8_lossy(const uint8_t *data, size_t len) {
    std::string out;
    out.reserve(len);
    auto replacement = [&out]() {
        out.push_back('\xEF');
        out.push_back('\xBF');
        out.push_back('\xBD');
    };
    size_t i = 0;
    while (i < len) {
        uint8_t b = data[i];
        if (b < 0x80) {
            out.push_back(static_cast<char>(b));
            i++;
            continue;
        }
        size_t need = 0;
        if (b >= 0xC2 && b <= 0xDF)
            need = 1;
        else if (b >= 0xE0 && b <= 0xEF)
            need = 2;
        else if (b >= 0xF0 && b <= 0xF4)
            need = 3;
        else {
            replacement();
            i++;
            continue;
        }
        size_t avail = len - i - 1;
        size_t take = 0;
        bool valid = true;
        for (size_t k = 0; k < need; k++) {
            if (k >= avail) {
                valid = false;
                break;
            }
            uint8_t c = data[i + 1 + k];
            bool ok;
            if (k == 0) {
                if (b == 0xE0)
                    ok = c >= 0xA0 && c <= 0xBF;
                else if (b == 0xED)
                    ok = c >= 0x80 && c <= 0x9F;
                else if (b == 0xF0)
                    ok = c >= 0x90 && c <= 0xBF;
                else if (b == 0xF4)
                    ok = c >= 0x80 && c <= 0x8F;
                else
                    ok = c >= 0x80 && c <= 0xBF;
            } else {
                ok = c >= 0x80 && c <= 0xBF;
            }
            if (!ok) {
                valid = false;
                break;
            }
            take = k + 1;
        }
        if (valid && take == need) {
            out.append(reinterpret_cast<const char *>(data + i), need + 1);
            i += need + 1;
        } else {
            replacement();
            i += 1 + take;
        }
    }
    return out;
}

std::string truncate_to_string(const std::vector<uint8_t> &data, size_t max) {
    size_t n = data.size() < max ? data.size() : max;
    return utf8_lossy(data.data(), n);
}

bool bytes_equal(const std::vector<uint8_t> &data, const char *lit) {
    size_t n = std::strlen(lit);
    return data.size() == n &&
           (n == 0 || std::memcmp(data.data(), lit, n) == 0);
}

struct AbxReader {
    const std::vector<uint8_t> &buf;
    size_t pos;
    std::vector<std::vector<uint8_t>> interned;

    std::optional<uint8_t> read_byte() {
        if (pos >= buf.size())
            return std::nullopt;
        return buf[pos++];
    }

    std::optional<uint16_t> read_u16() {
        if (buf.size() - pos < 2)
            return std::nullopt;
        uint16_t v = static_cast<uint16_t>(
            (static_cast<uint16_t>(buf[pos]) << 8) | buf[pos + 1]);
        pos += 2;
        return v;
    }

    std::optional<uint64_t> read_u64() {
        if (buf.size() - pos < 8)
            return std::nullopt;
        uint64_t v = 0;
        for (size_t i = 0; i < 8; i++)
            v = (v << 8) | buf[pos + i];
        pos += 8;
        return v;
    }

    std::optional<std::vector<uint8_t>> read_utf() {
        auto n = read_u16();
        if (!n)
            return std::nullopt;
        size_t len = *n;
        if (buf.size() - pos < len)
            return std::nullopt;
        std::vector<uint8_t> s(buf.begin() + static_cast<std::ptrdiff_t>(pos),
                               buf.begin() + static_cast<std::ptrdiff_t>(pos + len));
        pos += len;
        return s;
    }

    std::optional<std::vector<uint8_t>> read_interned() {
        auto r = read_u16();
        if (!r)
            return std::nullopt;
        if (*r == kAbxInternedSentinel) {
            auto s = read_utf();
            if (!s)
                return std::nullopt;
            if (interned.size() >= kAbxMaxInternedStrings)
                return std::nullopt;
            interned.push_back(*s);
            return interned.back();
        }
        if (*r < interned.size())
            return interned[*r];
        return std::nullopt;
    }
};

void assign_string(const std::vector<uint8_t> &aname,
                   std::vector<uint8_t> s,
                   std::optional<std::vector<uint8_t>> &name_attr,
                   std::optional<std::vector<uint8_t>> &code_attr,
                   std::optional<std::vector<uint8_t>> &nlib_attr) {
    if (bytes_equal(aname, "name"))
        name_attr = std::move(s);
    else if (bytes_equal(aname, "codePath"))
        code_attr = std::move(s);
    else if (bytes_equal(aname, "nativeLibraryPath"))
        nlib_attr = std::move(s);
}

bool read_attr(AbxReader &r, uint8_t typ, const std::vector<uint8_t> &aname,
               bool is_cert, std::optional<std::vector<uint8_t>> &cert,
               std::optional<std::vector<uint8_t>> &name_attr,
               std::optional<std::vector<uint8_t>> &code_attr,
               std::optional<std::vector<uint8_t>> &nlib_attr, uint32_t &shared_uid,
               uint32_t &own_uid, bool &shared_seen, bool &own_seen) {
    switch (typ) {
    case kAbxTypeBytesHex:
    case kAbxTypeBytesBase64: {
        auto blen = r.read_u16();
        if (!blen)
            return false;
        size_t len = *blen;
        if (r.buf.size() - r.pos < len)
            return false;
        if (is_cert && bytes_equal(aname, "key")) {
            cert.emplace(r.buf.begin() + static_cast<std::ptrdiff_t>(r.pos),
                         r.buf.begin() + static_cast<std::ptrdiff_t>(r.pos + len));
        }
        r.pos += len;
        return true;
    }
    case kAbxTypeString: {
        auto s = r.read_utf();
        if (!s)
            return false;
        assign_string(aname, std::move(*s), name_attr, code_attr, nlib_attr);
        return true;
    }
    case kAbxTypeStringInterned: {
        auto s = r.read_interned();
        if (!s)
            return false;
        assign_string(aname, std::move(*s), name_attr, code_attr, nlib_attr);
        return true;
    }
    case kAbxTypeInt:
    case kAbxTypeIntHex: {
        if (r.buf.size() - r.pos < 4)
            return false;
        uint32_t v = (static_cast<uint32_t>(r.buf[r.pos]) << 24) |
                     (static_cast<uint32_t>(r.buf[r.pos + 1]) << 16) |
                     (static_cast<uint32_t>(r.buf[r.pos + 2]) << 8) |
                     static_cast<uint32_t>(r.buf[r.pos + 3]);
        r.pos += 4;
        if (bytes_equal(aname, "sharedUserId")) {
            shared_uid = v;
            shared_seen = true;
        } else if (bytes_equal(aname, "userId")) {
            own_uid = v;
            own_seen = true;
        }
        return true;
    }
    case kAbxTypeFloat:
        if (r.buf.size() - r.pos < 4)
            return false;
        r.pos += 4;
        return true;
    case kAbxTypeLong:
    case kAbxTypeLongHex:
    case kAbxTypeDouble:
        return r.read_u64().has_value();
    case kAbxTypeBooleanTrue:
    case kAbxTypeBooleanFalse:
    case kAbxTypeNull:
        return true;
    default:
        return false;
    }
}

enum class AbxOutcomeKind { Found, NotFound, ParseError };

struct AbxOutcome {
    AbxOutcomeKind kind = AbxOutcomeKind::ParseError;
    Package package;
};

template <typename MatchFn>
AbxOutcome find_package_by_cert(const std::vector<uint8_t> &buf,
                                MatchFn match_fn) {
    if (buf.size() < sizeof(kAbxMagic) ||
        std::memcmp(buf.data(), kAbxMagic, sizeof(kAbxMagic)) != 0)
        return {AbxOutcomeKind::ParseError, {}};

    AbxReader r{buf, sizeof(kAbxMagic), {}};
    int depth = 0;
    int pkg_depth = -1;
    int sigs_depth = -1;
    Package pkg;
    std::optional<std::vector<uint8_t>> cert;
    bool cert_checked = false;
    bool document_complete = false;

    while (r.pos < r.buf.size()) {
        auto ev = r.read_byte();
        if (!ev)
            break;
        uint8_t tok = *ev & 0x0f;
        uint8_t typ = *ev & 0xf0;
        if (tok == kAbxTokenStartDocument) {
            continue;
        } else if (tok == kAbxTokenEndDocument) {
            document_complete = depth == 0;
            break;
        } else if (tok == kAbxTokenStartTag) {
            auto tag_name = r.read_interned();
            if (!tag_name)
                return {AbxOutcomeKind::ParseError, {}};
            depth += 1;
            bool is_sigs = pkg_depth > 0 && sigs_depth < 0 &&
                           depth == pkg_depth + 1 &&
                           bytes_equal(*tag_name, "sigs");
            bool is_cert = sigs_depth > 0 && depth == sigs_depth + 1 &&
                           bytes_equal(*tag_name, "cert");
            std::optional<std::vector<uint8_t>> name_attr;
            std::optional<std::vector<uint8_t>> code_attr;
            std::optional<std::vector<uint8_t>> nlib_attr;
            uint32_t shared_uid = 0;
            uint32_t own_uid = 0;
            bool shared_seen = false;
            bool own_seen = false;
            while (true) {
                size_t save = r.pos;
                auto ev2 = r.read_byte();
                if (!ev2) {
                    r.pos = save;
                    break;
                }
                if ((*ev2 & 0x0f) != kAbxTokenAttribute) {
                    r.pos = save;
                    break;
                }
                uint8_t typ2 = *ev2 & 0xf0;
                auto aname = r.read_interned();
                if (!aname)
                    return {AbxOutcomeKind::ParseError, {}};
                if (!read_attr(r, typ2, *aname, is_cert, cert, name_attr,
                               code_attr, nlib_attr, shared_uid, own_uid,
                               shared_seen, own_seen))
                    return {AbxOutcomeKind::ParseError, {}};
            }
            bool is_pkg = pkg_depth < 0 && bytes_equal(*tag_name, "package");
            if (is_pkg) {
                pkg_depth = depth;
                cert.reset();
                cert_checked = false;
                pkg = Package{};
                pkg.name = truncate_to_string(name_attr.value_or(
                                                  std::vector<uint8_t>{}),
                                              255);
                pkg.code_path = truncate_to_string(
                    code_attr.value_or(std::vector<uint8_t>{}), 255);
                pkg.native_lib_path = truncate_to_string(
                    nlib_attr.value_or(std::vector<uint8_t>{}), 255);
                pkg.uid = shared_seen ? shared_uid : own_uid;
                pkg.has_uid = shared_seen || own_seen;
            }
            if (is_sigs)
                sigs_depth = depth;
            if (cert) {
                auto c = std::move(*cert);
                cert.reset();
                if (!cert_checked) {
                    cert_checked = true;
                    if (match_fn(c)) {
                        pkg.cert = std::move(c);
                        return {AbxOutcomeKind::Found, std::move(pkg)};
                    }
                }
            }
        } else if (tok == kAbxTokenEndTag) {
            if (!r.read_interned())
                return {AbxOutcomeKind::ParseError, {}};
            if (depth == pkg_depth) {
                pkg_depth = -1;
                cert.reset();
            }
            if (depth == sigs_depth)
                sigs_depth = -1;
            depth -= 1;
            if (depth < 0)
                return {AbxOutcomeKind::ParseError, {}};
        } else if (tok == kAbxTokenText || (tok >= 5 && tok <= 10)) {
            switch (typ) {
            case kAbxTypeString: {
                auto n = r.read_u16();
                if (!n)
                    return {AbxOutcomeKind::ParseError, {}};
                size_t len = *n;
                if (r.buf.size() - r.pos < len)
                    return {AbxOutcomeKind::ParseError, {}};
                r.pos += len;
                break;
            }
            case kAbxTypeStringInterned:
                if (!r.read_interned())
                    return {AbxOutcomeKind::ParseError, {}};
                break;
            case kAbxTypeNull:
                break;
            default:
                return {AbxOutcomeKind::ParseError, {}};
            }
        } else {
            return {AbxOutcomeKind::ParseError, {}};
        }
    }

    if (document_complete)
        return {AbxOutcomeKind::NotFound, {}};
    return {AbxOutcomeKind::ParseError, {}};
}

std::optional<uint8_t> hex_nibble(char b) {
    if (b >= '0' && b <= '9')
        return static_cast<uint8_t>(b - '0');
    if (b >= 'a' && b <= 'f')
        return static_cast<uint8_t>(b - 'a' + 10);
    if (b >= 'A' && b <= 'F')
        return static_cast<uint8_t>(b - 'A' + 10);
    return std::nullopt;
}

std::optional<uint32_t> parse_u32_rust(const std::string &s) {
    if (s.empty())
        return std::nullopt;
    size_t i = 0;
    if (s[0] == '+') {
        i = 1;
        if (i == s.size())
            return std::nullopt;
    }
    uint64_t value = 0;
    for (; i < s.size(); i++) {
        char c = s[i];
        if (c < '0' || c > '9')
            return std::nullopt;
        uint64_t digit = static_cast<uint64_t>(c - '0');
        if (value > (UINT32_MAX - digit) / 10)
            return std::nullopt;
        value = value * 10 + digit;
    }
    return static_cast<uint32_t>(value);
}

} // namespace

CertHash parse_cert_hash(const std::string &hex) {
    if (hex.size() != kManagerCertHashLen * 2) {
        throw std::runtime_error("cert hash must be " +
                                 std::to_string(kManagerCertHashLen * 2) +
                                 " hex characters, got " +
                                 std::to_string(hex.size()));
    }
    CertHash out{};
    for (size_t i = 0; i < kManagerCertHashLen; i++) {
        auto hi = hex_nibble(hex[2 * i]);
        if (!hi)
            throw std::runtime_error("invalid hex at position " +
                                     std::to_string(2 * i));
        auto lo = hex_nibble(hex[2 * i + 1]);
        if (!lo)
            throw std::runtime_error("invalid hex at position " +
                                     std::to_string(2 * i + 1));
        out[i] = static_cast<uint8_t>((*hi << 4) | *lo);
    }
    return out;
}

Package verify_package_signature(const std::string &packages_xml,
                                 const CertHash &cert_hash) {
    struct stat st {};
    if (stat(packages_xml.c_str(), &st) != 0)
        throw std::runtime_error("stat " + packages_xml + ": " + strerror(errno));
    uint64_t fsize = st.st_size < 0 ? 0 : static_cast<uint64_t>(st.st_size);
    if (fsize < 4 || fsize > kMaxPackagesXmlSize)
        throw std::runtime_error("invalid " + packages_xml + " size: " +
                                 std::to_string(fsize));
    std::vector<uint8_t> buf;
    try {
        buf = read_binary_file(packages_xml);
    } catch (const std::exception &e) {
        throw std::runtime_error("read " + packages_xml + ": " + e.what());
    }
    static const uint8_t empty_byte = 0;
    auto outcome = find_package_by_cert(buf, [&](const std::vector<uint8_t> &cert) {
        const uint8_t *ptr = cert.empty() ? &empty_byte : cert.data();
        auto hash = sha256_bytes(ptr, cert.size());
        return hash == cert_hash;
    });
    switch (outcome.kind) {
    case AbxOutcomeKind::Found:
        return std::move(outcome.package);
    case AbxOutcomeKind::NotFound:
        throw std::runtime_error("no package signed with the manager certificate");
    case AbxOutcomeKind::ParseError:
        throw std::runtime_error("cannot parse " + packages_xml);
    }
    throw std::runtime_error("cannot parse " + packages_xml);
}

std::optional<uint32_t> get_uid_from_packages_list(const std::string &packages_list,
                                                   const std::string &package_name) {
    std::ifstream in(packages_list, std::ios::binary);
    if (!in)
        return std::nullopt;
    std::string content((std::istreambuf_iterator<char>(in)),
                        std::istreambuf_iterator<char>());
    size_t start = 0;
    while (start <= content.size()) {
        if (start == content.size() && start > 0 &&
            content.back() == '\n')
            break;
        size_t end = content.find('\n', start);
        std::string line;
        bool had_newline = end != std::string::npos;
        if (!had_newline) {
            line = content.substr(start);
            start = content.size() + 1;
        } else {
            line = content.substr(start, end - start);
            start = end + 1;
        }
        if (had_newline && !line.empty() && line.back() == '\r')
            line.pop_back();
        // Rust `line.split(' ')`: only ASCII spaces delimit fields.
        size_t sp = line.find(' ');
        std::string first = sp == std::string::npos ? line : line.substr(0, sp);
        if (first != package_name)
            continue;
        if (sp == std::string::npos)
            continue;
        size_t sp2 = line.find(' ', sp + 1);
        std::string second =
            sp2 == std::string::npos ? line.substr(sp + 1)
                                     : line.substr(sp + 1, sp2 - sp - 1);
        auto uid = parse_u32_rust(second);
        if (uid)
            return uid;
    }
    return std::nullopt;
}

std::pair<std::string, std::string>
resolve_packages_paths(const std::optional<std::string> &packages_xml) {
    std::string xml = packages_xml.has_value() ? *packages_xml : kPackagesXmlPath;
    std::string list;
    if (xml.empty() || xml == "/") {
        list = kPackagesListPath;
    } else {
        size_t end = xml.size();
        while (end > 1 && xml[end - 1] == '/')
            end--;
        std::string trimmed = xml.substr(0, end);
        size_t slash = trimmed.rfind('/');
        if (slash == std::string::npos)
            list = "packages.list";
        else if (slash == 0)
            list = "/packages.list";
        else
            list = trimmed.substr(0, slash) + "/packages.list";
    }
    return {xml, list};
}

void run_manager_scan(const std::string &cert_hash,
                      const std::optional<std::string> &packages_xml) {
    CertHash hash = parse_cert_hash(cert_hash);
    auto paths = resolve_packages_paths(packages_xml);
    const std::string &xml = paths.first;
    const std::string &list = paths.second;
    Package pkg = verify_package_signature(xml, hash);
    uint32_t uid;
    if (pkg.has_uid) {
        uid = pkg.uid;
    } else {
        auto found = get_uid_from_packages_list(list, pkg.name);
        if (!found)
            throw std::runtime_error("could not find UID for " + pkg.name);
        uid = *found;
    }
    LOGI("Manager package: %s", pkg.name.c_str());
    LOGI("  uid:         %u", uid);
    LOGI("  codePath:    %s", pkg.code_path.c_str());
    LOGI("  nativeLib:   %s", pkg.native_lib_path.c_str());
    LOGI("  cert length: %zu bytes", pkg.cert.size());
    const int ret = kz_set_manager_uid(uid);
    if (ret < 0)
        throw std::runtime_error("set manager UID failed: " + std::to_string(ret));
}

std::string resolve_cert_hash(const std::string &cli_hash) {
    std::string cli = trim(cli_hash);
    if (!cli.empty())
        return cli;
    const char *raw_pinned = manager_cert_hash();
    std::string pinned = trim(raw_pinned ? raw_pinned : "");
    if (!pinned.empty())
        return pinned;
    throw std::runtime_error(
        "manager cert hash is required: pass it as an argument, or set "
        "NKSU_MANAGER_CERTHASH at build time");
}

void run_boot_scan() {
    std::string hash;
    try {
        hash = resolve_cert_hash("");
    } catch (const std::exception &e) {
        LOGW("manager scan skipped: %s", e.what());
        return;
    }
    try {
        run_manager_scan(hash, std::nullopt);
        LOGI("manager authorized through the kernel");
    } catch (const std::exception &e) {
        LOGW("manager scan failed: %s", e.what());
    }
}

} // namespace nc

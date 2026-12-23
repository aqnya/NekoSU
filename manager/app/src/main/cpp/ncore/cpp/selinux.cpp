// SPDX-License-Identifier: GPL-3.0-or-later
#include "selinux.hpp"

#include "defs.hpp"
#include "kzcall.hpp"
#include "log.hpp"
#include "util.hpp"
#include "uapi/selinux.h"

#include <sys/stat.h>
#include <sys/xattr.h>

#include <array>
#include <cerrno>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <functional>
#include <iostream>
#include <limits>
#include <optional>
#include <stdexcept>
#include <string>
#include <string_view>
#include <system_error>
#include <type_traits>
#include <variant>
#include <vector>

namespace fs = std::filesystem;

namespace nc {

namespace {

constexpr const char *kSystemCon = "u:object_r:system_file:s0";
constexpr const char *kKsuCon = "u:object_r:nksu_file:s0";
constexpr const char *kUnlabelCon = "u:object_r:unlabeled:s0";
constexpr const char *kSelinuxXattr = "security.selinux";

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

void walk_serial(const std::string &dir,
                 const std::function<void(const std::string &)> &cb) {
    std::error_code ec;
    struct stat st {};
    if (lstat(dir.c_str(), &st) != 0)
        return;
    cb(dir);
    if (!S_ISDIR(st.st_mode))
        return;
    fs::recursive_directory_iterator it(
        dir, fs::directory_options::skip_permission_denied, ec);
    if (ec)
        return;
    const fs::recursive_directory_iterator end;
    while (it != end) {
        std::string path = it->path().string();
        cb(path);
        it.increment(ec);
        if (ec) {
            ec.clear();
        }
    }
}

// ---- sepolicy parser ----

using SeObject = std::vector<std::string>;

struct NormalPerm {
    std::string op;
    SeObject source;
    SeObject target;
    SeObject cls;
    SeObject perm;
};

struct XPerm {
    std::string op;
    SeObject source;
    SeObject target;
    SeObject cls;
    std::string operation;
    SeObject perm_set;
};

struct TypeState {
    std::string op;
    SeObject stype;
};

struct TypeDecl {
    std::string name;
    SeObject attrs;
};

struct TypeAttr {
    SeObject stype;
    SeObject sattr;
};

struct AttrDecl {
    std::string name;
};

struct TypeTransition {
    std::string source;
    std::string target;
    std::string cls;
    std::string default_type;
    std::optional<std::string> object_name;
};

struct TypeChange {
    std::string op;
    std::string source;
    std::string target;
    std::string cls;
    std::string default_type;
};

struct GenFsCon {
    std::string fs_name;
    std::string partial_path;
    std::string fs_context;
};

using PolicyStatement =
    std::variant<NormalPerm, XPerm, TypeState, TypeDecl, TypeAttr, AttrDecl,
                 TypeTransition, TypeChange, GenFsCon>;

bool is_sepolicy_char(char c) {
    unsigned char u = static_cast<unsigned char>(c);
    return (u >= '0' && u <= '9') || (u >= 'A' && u <= 'Z') ||
           (u >= 'a' && u <= 'z') || c == '_' || c == '-';
}

bool is_whitespace(char c) {
    return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\v' ||
           c == '\f';
}

void consume_space0(std::string_view &in) {
    size_t n = 0;
    while (n < in.size() && is_whitespace(in[n]))
        n++;
    in.remove_prefix(n);
}

bool consume_space1(std::string_view &in) {
    size_t n = 0;
    while (n < in.size() && is_whitespace(in[n]))
        n++;
    if (n == 0)
        return false;
    in.remove_prefix(n);
    return true;
}

bool take_tag(std::string_view &in, std::string_view tag) {
    if (in.size() < tag.size() || in.compare(0, tag.size(), tag) != 0)
        return false;
    in.remove_prefix(tag.size());
    return true;
}

bool parse_single_word(std::string_view &in, std::string &out) {
    size_t n = 0;
    while (n < in.size() && is_sepolicy_char(in[n]))
        n++;
    if (n == 0)
        return false;
    out = std::string(in.substr(0, n));
    in.remove_prefix(n);
    return true;
}

bool parse_bracket_objs(std::string_view &in, SeObject &out) {
    std::string_view t = in;
    if (!take_tag(t, "{"))
        return false;
    size_t n = 0;
    while (n < t.size() && n < 100 && (is_sepolicy_char(t[n]) || is_whitespace(t[n])))
        n++;
    if (n < 1)
        return false;
    std::string_view words = t.substr(0, n);
    t.remove_prefix(n);
    if (!take_tag(t, "}"))
        return false;
    SeObject objs;
    size_t i = 0;
    while (i < words.size()) {
        while (i < words.size() && is_whitespace(words[i]))
            i++;
        if (i >= words.size())
            break;
        size_t start = i;
        while (i < words.size() && !is_whitespace(words[i]))
            i++;
        objs.emplace_back(words.substr(start, i - start));
    }
    if (objs.empty())
        return false;
    in = t;
    out = std::move(objs);
    return true;
}

bool parse_single_obj(std::string_view &in, SeObject &out) {
    std::string word;
    if (!parse_single_word(in, word))
        return false;
    out.push_back(std::move(word));
    return true;
}

bool parse_star(std::string_view &in, SeObject &out) {
    if (!take_tag(in, "*"))
        return false;
    out.push_back("*");
    return true;
}

bool parse_seobj(std::string_view &in, SeObject &out) {
    SeObject tmp;
    {
        std::string_view t = in;
        if (parse_single_obj(t, tmp)) {
            in = t;
            out = std::move(tmp);
            return true;
        }
    }
    tmp.clear();
    {
        std::string_view t = in;
        if (parse_bracket_objs(t, tmp)) {
            in = t;
            out = std::move(tmp);
            return true;
        }
    }
    tmp.clear();
    {
        std::string_view t = in;
        if (parse_star(t, tmp)) {
            in = t;
            out = std::move(tmp);
            return true;
        }
    }
    return false;
}

bool parse_seobj_no_star(std::string_view &in, SeObject &out) {
    SeObject tmp;
    {
        std::string_view t = in;
        if (parse_single_obj(t, tmp)) {
            in = t;
            out = std::move(tmp);
            return true;
        }
    }
    tmp.clear();
    {
        std::string_view t = in;
        if (parse_bracket_objs(t, tmp)) {
            in = t;
            out = std::move(tmp);
            return true;
        }
    }
    return false;
}

bool parse_normal_perm(std::string_view in, NormalPerm &out) {
    std::string_view t = in;
    std::string op;
    for (const char *tag : {"allow", "deny", "auditallow", "dontaudit"}) {
        if (take_tag(t, tag)) {
            op = tag;
            break;
        }
    }
    if (op.empty())
        return false;
    if (!consume_space1(t))
        return false;
    SeObject source;
    if (!parse_seobj(t, source))
        return false;
    if (!consume_space1(t))
        return false;
    SeObject target;
    if (!parse_seobj(t, target))
        return false;
    if (!consume_space1(t))
        return false;
    SeObject cls;
    if (!parse_seobj(t, cls))
        return false;
    if (!consume_space1(t))
        return false;
    SeObject perm;
    if (!parse_seobj(t, perm))
        return false;
    out = NormalPerm{op, std::move(source), std::move(target), std::move(cls),
                     std::move(perm)};
    return true;
}

bool parse_xperm(std::string_view in, XPerm &out) {
    std::string_view t = in;
    std::string op;
    for (const char *tag :
         {"allowxperm", "auditallowxperm", "dontauditxperm"}) {
        if (take_tag(t, tag)) {
            op = tag;
            break;
        }
    }
    if (op.empty())
        return false;
    if (!consume_space1(t))
        return false;
    SeObject source;
    if (!parse_seobj(t, source))
        return false;
    if (!consume_space1(t))
        return false;
    SeObject target;
    if (!parse_seobj(t, target))
        return false;
    if (!consume_space1(t))
        return false;
    SeObject cls;
    if (!parse_seobj(t, cls))
        return false;
    if (!consume_space1(t))
        return false;
    std::string operation;
    if (!parse_single_word(t, operation))
        return false;
    if (!consume_space1(t))
        return false;
    SeObject perm_set;
    if (!parse_seobj(t, perm_set))
        return false;
    out = XPerm{op, std::move(source), std::move(target), std::move(cls),
                std::move(operation), std::move(perm_set)};
    return true;
}

bool parse_type_state(std::string_view in, TypeState &out) {
    std::string_view t = in;
    std::string op;
    for (const char *tag : {"permissive", "enforce"}) {
        if (take_tag(t, tag)) {
            op = tag;
            break;
        }
    }
    if (op.empty())
        return false;
    if (!consume_space1(t))
        return false;
    SeObject stype;
    if (!parse_seobj_no_star(t, stype))
        return false;
    out = TypeState{op, std::move(stype)};
    return true;
}

bool parse_type(std::string_view in, TypeDecl &out) {
    std::string_view t = in;
    if (!take_tag(t, "type"))
        return false;
    if (!consume_space1(t))
        return false;
    std::string name;
    if (!parse_single_word(t, name))
        return false;
    if (t.empty()) {
        out = TypeDecl{std::move(name), SeObject{"domain"}};
        return true;
    }
    if (!consume_space1(t))
        return false;
    SeObject attrs;
    if (!parse_seobj_no_star(t, attrs))
        return false;
    out = TypeDecl{std::move(name), std::move(attrs)};
    return true;
}

bool parse_type_attr(std::string_view in, TypeAttr &out) {
    std::string_view t = in;
    bool matched = false;
    for (const char *tag : {"typeattribute", "attradd"}) {
        if (take_tag(t, tag)) {
            matched = true;
            break;
        }
    }
    if (!matched)
        return false;
    if (!consume_space1(t))
        return false;
    SeObject stype;
    if (!parse_seobj_no_star(t, stype))
        return false;
    if (!consume_space1(t))
        return false;
    SeObject attr;
    if (!parse_seobj_no_star(t, attr))
        return false;
    out = TypeAttr{std::move(stype), std::move(attr)};
    return true;
}

bool parse_attr(std::string_view in, AttrDecl &out) {
    std::string_view t = in;
    if (!take_tag(t, "attribute"))
        return false;
    if (!consume_space1(t))
        return false;
    std::string attr;
    if (!parse_single_word(t, attr))
        return false;
    out = AttrDecl{std::move(attr)};
    return true;
}

bool parse_type_transition(std::string_view in, TypeTransition &out) {
    std::string_view t = in;
    bool matched = false;
    for (const char *tag : {"type_transition", "name_transition"}) {
        if (take_tag(t, tag)) {
            matched = true;
            break;
        }
    }
    if (!matched)
        return false;
    if (!consume_space1(t))
        return false;
    std::string source, target, cls, default_type;
    if (!parse_single_word(t, source))
        return false;
    if (!consume_space1(t))
        return false;
    if (!parse_single_word(t, target))
        return false;
    if (!consume_space1(t))
        return false;
    if (!parse_single_word(t, cls))
        return false;
    if (!consume_space1(t))
        return false;
    if (!parse_single_word(t, default_type))
        return false;
    if (t.empty()) {
        out = TypeTransition{std::move(source), std::move(target),
                             std::move(cls), std::move(default_type),
                             std::nullopt};
        return true;
    }
    if (!consume_space1(t))
        return false;
    std::string object;
    if (!parse_single_word(t, object))
        return false;
    out = TypeTransition{std::move(source), std::move(target), std::move(cls),
                         std::move(default_type), std::move(object)};
    return true;
}

bool parse_type_change(std::string_view in, TypeChange &out) {
    std::string_view t = in;
    std::string op;
    for (const char *tag : {"type_change", "type_member"}) {
        if (take_tag(t, tag)) {
            op = tag;
            break;
        }
    }
    if (op.empty())
        return false;
    if (!consume_space1(t))
        return false;
    std::string source, target, cls, default_type;
    if (!parse_single_word(t, source))
        return false;
    if (!consume_space1(t))
        return false;
    if (!parse_single_word(t, target))
        return false;
    if (!consume_space1(t))
        return false;
    if (!parse_single_word(t, cls))
        return false;
    if (!consume_space1(t))
        return false;
    if (!parse_single_word(t, default_type))
        return false;
    out = TypeChange{op, std::move(source), std::move(target), std::move(cls),
                     std::move(default_type)};
    return true;
}

bool parse_genfscon(std::string_view in, GenFsCon &out) {
    std::string_view t = in;
    if (!take_tag(t, "genfscon"))
        return false;
    if (!consume_space1(t))
        return false;
    std::string fs_name, partial_path, fs_context;
    if (!parse_single_word(t, fs_name))
        return false;
    if (!consume_space1(t))
        return false;
    if (!parse_single_word(t, partial_path))
        return false;
    if (!consume_space1(t))
        return false;
    if (!parse_single_word(t, fs_context))
        return false;
    out = GenFsCon{std::move(fs_name), std::move(partial_path),
                   std::move(fs_context)};
    return true;
}

bool parse_policy_statement(std::string_view in, PolicyStatement &out) {
    std::string_view t = in;
    consume_space0(t);

    auto finish = [&](std::string_view rest, PolicyStatement stmt) {
        consume_space0(rest);
        while (!rest.empty() && rest.front() == ';')
            rest.remove_prefix(1);
        consume_space0(rest);
        out = std::move(stmt);
        return true;
    };

    {
        std::string_view rest = t;
        NormalPerm p;
        if (parse_normal_perm(rest, p))
            return finish(rest, PolicyStatement{std::move(p)});
    }
    {
        std::string_view rest = t;
        XPerm p;
        if (parse_xperm(rest, p))
            return finish(rest, PolicyStatement{std::move(p)});
    }
    {
        std::string_view rest = t;
        TypeState p;
        if (parse_type_state(rest, p))
            return finish(rest, PolicyStatement{std::move(p)});
    }
    {
        std::string_view rest = t;
        TypeDecl p;
        if (parse_type(rest, p))
            return finish(rest, PolicyStatement{std::move(p)});
    }
    {
        std::string_view rest = t;
        TypeAttr p;
        if (parse_type_attr(rest, p))
            return finish(rest, PolicyStatement{std::move(p)});
    }
    {
        std::string_view rest = t;
        AttrDecl p;
        if (parse_attr(rest, p))
            return finish(rest, PolicyStatement{std::move(p)});
    }
    {
        std::string_view rest = t;
        TypeTransition p;
        if (parse_type_transition(rest, p))
            return finish(rest, PolicyStatement{std::move(p)});
    }
    {
        std::string_view rest = t;
        TypeChange p;
        if (parse_type_change(rest, p))
            return finish(rest, PolicyStatement{std::move(p)});
    }
    {
        std::string_view rest = t;
        GenFsCon p;
        if (parse_genfscon(rest, p))
            return finish(rest, PolicyStatement{std::move(p)});
    }
    return false;
}

std::vector<PolicyStatement> parse_sepolicy(const std::string &input, bool strict) {
    std::vector<PolicyStatement> statements;
    auto process = [&](std::string_view segment) {
        std::string line(segment);
        std::string trimmed = trim(line);
        if (trimmed.empty() || trimmed.front() == '#')
            return;
        PolicyStatement statement;
        if (parse_policy_statement(trimmed, statement)) {
            statements.push_back(std::move(statement));
        } else if (strict) {
            throw std::runtime_error("Failed to parse policy statement: " + line);
        }
    };
    size_t start = 0;
    for (size_t i = 0; i <= input.size(); i++) {
        if (i == input.size() || input[i] == '\n' || input[i] == ';') {
            process(std::string_view(input).substr(start, i - start));
            start = i + 1;
        }
    }
    return statements;
}

// ---- sepolicy encoding ----

struct PolicyObject {
    enum class Kind { All, One, None };
    Kind kind = Kind::None;
    std::vector<uint8_t> value;
};

PolicyObject policy_object_from_str(const std::string &s) {
    if (s.find('\0') != std::string::npos)
        throw std::runtime_error("policy object contains NUL");
    if (s == "*")
        return PolicyObject{PolicyObject::Kind::All, {}};
    return PolicyObject{PolicyObject::Kind::One,
                        std::vector<uint8_t>(s.begin(), s.end())};
}

struct AtomicStatement {
    uint32_t cmd = 0;
    uint32_t subcmd = 0;
    std::array<PolicyObject, 7> args{};
};

std::optional<size_t> cmd_expected_argc(uint32_t cmd) {
    switch (cmd) {
    case NKSU_SEPOLICY_CMD_NORMAL_PERM:
    case NKSU_SEPOLICY_CMD_TYPE_CHANGE:
        return 4;
    case NKSU_SEPOLICY_CMD_XPERM:
    case NKSU_SEPOLICY_CMD_TYPE_TRANSITION:
        return 5;
    case NKSU_SEPOLICY_CMD_TYPE_STATE:
    case NKSU_SEPOLICY_CMD_ATTR:
        return 1;
    case NKSU_SEPOLICY_CMD_TYPE:
    case NKSU_SEPOLICY_CMD_TYPE_ATTR:
        return 2;
    case NKSU_SEPOLICY_CMD_GENFSCON:
        return 3;
    default:
        return std::nullopt;
    }
}

void push_u32(std::vector<uint8_t> &payload, uint32_t value) {
    uint8_t bytes[4];
    std::memcpy(bytes, &value, sizeof(bytes));
    payload.insert(payload.end(), bytes, bytes + sizeof(bytes));
}

void encode_policy_object(std::vector<uint8_t> &payload,
                          const PolicyObject &object) {
    const std::vector<uint8_t> empty;
    const auto &bytes =
        object.kind == PolicyObject::Kind::One ? object.value : empty;
    if (bytes.size() > std::numeric_limits<uint32_t>::max())
        throw std::runtime_error("policy object too long to encode");
    push_u32(payload, static_cast<uint32_t>(bytes.size()));
    payload.insert(payload.end(), bytes.begin(), bytes.end());
    payload.push_back(0);
}

void append_atomic_statement(std::vector<uint8_t> &payload,
                             const AtomicStatement &statement) {
    auto expected_argc = cmd_expected_argc(statement.cmd);
    if (!expected_argc)
        throw std::runtime_error("unknown sepolicy cmd " +
                                 std::to_string(statement.cmd));
    push_u32(payload, statement.cmd);
    push_u32(payload, statement.subcmd);
    for (size_t i = 0; i < *expected_argc; i++)
        encode_policy_object(payload, statement.args[i]);
}

std::vector<uint8_t>
serialize_atomic_statements(const std::vector<AtomicStatement> &statements) {
    std::vector<uint8_t> payload;
    for (const auto &statement : statements)
        append_atomic_statement(payload, statement);
    return payload;
}

void flatten_statement(const PolicyStatement &statement,
                       std::vector<AtomicStatement> &out) {
    std::visit(
        [&](const auto &s) {
            using T = std::decay_t<decltype(s)>;
            if constexpr (std::is_same_v<T, NormalPerm>) {
                uint32_t subcmd = 0;
                if (s.op == "allow")
                    subcmd = NKSU_SEPOLICY_SUBCMD_NORMAL_PERM_ALLOW;
                else if (s.op == "deny")
                    subcmd = NKSU_SEPOLICY_SUBCMD_NORMAL_PERM_DENY;
                else if (s.op == "auditallow")
                    subcmd = NKSU_SEPOLICY_SUBCMD_NORMAL_PERM_AUDITALLOW;
                else if (s.op == "dontaudit")
                    subcmd = NKSU_SEPOLICY_SUBCMD_NORMAL_PERM_DONTAUDIT;
                for (const auto &src : s.source)
                    for (const auto &tgt : s.target)
                        for (const auto &cls : s.cls)
                            for (const auto &perm : s.perm) {
                                AtomicStatement a;
                                a.cmd = NKSU_SEPOLICY_CMD_NORMAL_PERM;
                                a.subcmd = subcmd;
                                a.args[0] = policy_object_from_str(src);
                                a.args[1] = policy_object_from_str(tgt);
                                a.args[2] = policy_object_from_str(cls);
                                a.args[3] = policy_object_from_str(perm);
                                out.push_back(std::move(a));
                            }
            } else if constexpr (std::is_same_v<T, XPerm>) {
                uint32_t subcmd = 0;
                if (s.op == "allowxperm")
                    subcmd = NKSU_SEPOLICY_SUBCMD_XPERM_ALLOW;
                else if (s.op == "auditallowxperm")
                    subcmd = NKSU_SEPOLICY_SUBCMD_XPERM_AUDITALLOW;
                else if (s.op == "dontauditxperm")
                    subcmd = NKSU_SEPOLICY_SUBCMD_XPERM_DONTAUDIT;
                for (const auto &src : s.source)
                    for (const auto &tgt : s.target)
                        for (const auto &cls : s.cls)
                            for (const auto &r : s.perm_set) {
                                AtomicStatement a;
                                a.cmd = NKSU_SEPOLICY_CMD_XPERM;
                                a.subcmd = subcmd;
                                a.args[0] = policy_object_from_str(src);
                                a.args[1] = policy_object_from_str(tgt);
                                a.args[2] = policy_object_from_str(cls);
                                a.args[3] = policy_object_from_str(s.operation);
                                a.args[4] = policy_object_from_str(r);
                                out.push_back(std::move(a));
                            }
            } else if constexpr (std::is_same_v<T, TypeState>) {
                uint32_t subcmd = 0;
                if (s.op == "permissive")
                    subcmd = NKSU_SEPOLICY_SUBCMD_TYPE_STATE_PERMISSIVE;
                else if (s.op == "enforce")
                    subcmd = NKSU_SEPOLICY_SUBCMD_TYPE_STATE_ENFORCE;
                for (const auto &t : s.stype) {
                    AtomicStatement a;
                    a.cmd = NKSU_SEPOLICY_CMD_TYPE_STATE;
                    a.subcmd = subcmd;
                    a.args[0] = policy_object_from_str(t);
                    out.push_back(std::move(a));
                }
            } else if constexpr (std::is_same_v<T, TypeDecl>) {
                for (const auto &attr : s.attrs) {
                    AtomicStatement a;
                    a.cmd = NKSU_SEPOLICY_CMD_TYPE;
                    a.args[0] = policy_object_from_str(s.name);
                    a.args[1] = policy_object_from_str(attr);
                    out.push_back(std::move(a));
                }
            } else if constexpr (std::is_same_v<T, TypeAttr>) {
                for (const auto &t : s.stype)
                    for (const auto &attr : s.sattr) {
                        AtomicStatement a;
                        a.cmd = NKSU_SEPOLICY_CMD_TYPE_ATTR;
                        a.args[0] = policy_object_from_str(t);
                        a.args[1] = policy_object_from_str(attr);
                        out.push_back(std::move(a));
                    }
            } else if constexpr (std::is_same_v<T, AttrDecl>) {
                AtomicStatement a;
                a.cmd = NKSU_SEPOLICY_CMD_ATTR;
                a.args[0] = policy_object_from_str(s.name);
                out.push_back(std::move(a));
            } else if constexpr (std::is_same_v<T, TypeTransition>) {
                AtomicStatement a;
                a.cmd = NKSU_SEPOLICY_CMD_TYPE_TRANSITION;
                a.args[0] = policy_object_from_str(s.source);
                a.args[1] = policy_object_from_str(s.target);
                a.args[2] = policy_object_from_str(s.cls);
                a.args[3] = policy_object_from_str(s.default_type);
                if (s.object_name)
                    a.args[4] = policy_object_from_str(*s.object_name);
                out.push_back(std::move(a));
            } else if constexpr (std::is_same_v<T, TypeChange>) {
                uint32_t subcmd = 0;
                if (s.op == "type_change")
                    subcmd = NKSU_SEPOLICY_SUBCMD_TYPE_CHANGE_CHANGE;
                else if (s.op == "type_member")
                    subcmd = NKSU_SEPOLICY_SUBCMD_TYPE_CHANGE_MEMBER;
                AtomicStatement a;
                a.cmd = NKSU_SEPOLICY_CMD_TYPE_CHANGE;
                a.subcmd = subcmd;
                a.args[0] = policy_object_from_str(s.source);
                a.args[1] = policy_object_from_str(s.target);
                a.args[2] = policy_object_from_str(s.cls);
                a.args[3] = policy_object_from_str(s.default_type);
                out.push_back(std::move(a));
            } else if constexpr (std::is_same_v<T, GenFsCon>) {
                AtomicStatement a;
                a.cmd = NKSU_SEPOLICY_CMD_GENFSCON;
                a.args[0] = policy_object_from_str(s.fs_name);
                a.args[1] = policy_object_from_str(s.partial_path);
                a.args[2] = policy_object_from_str(s.fs_context);
                out.push_back(std::move(a));
            }
        },
        statement);
}

std::vector<AtomicStatement>
flatten_atomic_statements(const std::vector<PolicyStatement> &statements) {
    std::vector<AtomicStatement> policies;
    for (const auto &statement : statements)
        flatten_statement(statement, policies);
    return policies;
}

void apply_rules_batch(const std::vector<PolicyStatement> &statements,
                       bool strict) {
    auto policies = flatten_atomic_statements(statements);
    if (policies.empty())
        return;
    auto payload = serialize_atomic_statements(policies);
    int applied_count = 0;
    try {
        applied_count = kz_set_sepolicy(payload);
    } catch (const std::exception &e) {
        std::string msg = "apply sepolicy batch failed: " + std::string(e.what());
        LOGW("%s", msg.c_str());
        if (strict)
            throw std::runtime_error(msg);
        return;
    }
    if (applied_count < 0)
        throw std::runtime_error("kernel returned negative sepolicy applied count");
    if (static_cast<size_t>(applied_count) < policies.size()) {
        std::string err = "apply sepolicy batch partially succeeded: " +
                          std::to_string(applied_count) + "/" +
                          std::to_string(policies.size());
        if (strict)
            throw std::runtime_error(err);
        LOGW("%s", err.c_str());
    }
}

// ---- debug printing for live_patch (mirrors Rust's println!("{statement:?}")) ----

std::string debug_quote(const std::string &s) {
    std::string out = "\"";
    for (unsigned char c : s) {
        switch (c) {
        case '"':
            out += "\\\"";
            break;
        case '\\':
            out += "\\\\";
            break;
        case '\n':
            out += "\\n";
            break;
        case '\r':
            out += "\\r";
            break;
        case '\t':
            out += "\\t";
            break;
        default:
            if (c < 0x20 || c == 0x7f) {
                char buf[8];
                snprintf(buf, sizeof(buf), "\\u{%x}", c);
                out += buf;
            } else {
                out.push_back(static_cast<char>(c));
            }
        }
    }
    out += "\"";
    return out;
}

std::string debug_seobj(const SeObject &objs) {
    std::string out = "[";
    for (size_t i = 0; i < objs.size(); i++) {
        if (i)
            out += ", ";
        out += debug_quote(objs[i]);
    }
    out += "]";
    return out;
}

std::string debug_statement(const PolicyStatement &statement) {
    return std::visit(
        [](const auto &s) -> std::string {
            using T = std::decay_t<decltype(s)>;
            if constexpr (std::is_same_v<T, NormalPerm>) {
                return "NormalPerm(NormalPerm { op: " + debug_quote(s.op) +
                       ", source: " + debug_seobj(s.source) +
                       ", target: " + debug_seobj(s.target) +
                       ", class: " + debug_seobj(s.cls) +
                       ", perm: " + debug_seobj(s.perm) + " })";
            } else if constexpr (std::is_same_v<T, XPerm>) {
                return "XPerm(XPerm { op: " + debug_quote(s.op) +
                       ", source: " + debug_seobj(s.source) +
                       ", target: " + debug_seobj(s.target) +
                       ", class: " + debug_seobj(s.cls) +
                       ", operation: " + debug_quote(s.operation) +
                       ", perm_set: " + debug_seobj(s.perm_set) + " })";
            } else if constexpr (std::is_same_v<T, TypeState>) {
                return "TypeState(TypeState { op: " + debug_quote(s.op) +
                       ", stype: " + debug_seobj(s.stype) + " })";
            } else if constexpr (std::is_same_v<T, TypeDecl>) {
                return "Type(Type { name: " + debug_quote(s.name) +
                       ", attrs: " + debug_seobj(s.attrs) + " })";
            } else if constexpr (std::is_same_v<T, TypeAttr>) {
                return "TypeAttr(TypeAttr { stype: " + debug_seobj(s.stype) +
                       ", sattr: " + debug_seobj(s.sattr) + " })";
            } else if constexpr (std::is_same_v<T, AttrDecl>) {
                return "Attr(Attr { name: " + debug_quote(s.name) + " })";
            } else if constexpr (std::is_same_v<T, TypeTransition>) {
                std::string obj =
                    s.object_name ? "Some(" + debug_quote(*s.object_name) + ")" : "None";
                return "TypeTransition(TypeTransition { source: " +
                       debug_quote(s.source) + ", target: " + debug_quote(s.target) +
                       ", class: " + debug_quote(s.cls) +
                       ", default_type: " + debug_quote(s.default_type) +
                       ", object_name: " + obj + " })";
            } else if constexpr (std::is_same_v<T, TypeChange>) {
                return "TypeChange(TypeChange { op: " + debug_quote(s.op) +
                       ", source: " + debug_quote(s.source) +
                       ", target: " + debug_quote(s.target) +
                       ", class: " + debug_quote(s.cls) +
                       ", default_type: " + debug_quote(s.default_type) + " })";
            } else {
                return "GenFsCon(GenFsCon { fs_name: " +
                       debug_quote(s.fs_name) +
                       ", partial_path: " + debug_quote(s.partial_path) +
                       ", fs_context: " + debug_quote(s.fs_context) + " })";
            }
        },
        statement);
}

} // namespace

// ---- SELinux file contexts ----

void lsetfilecon(const std::string &path, const std::string &con) {
    if (lsetxattr(path.c_str(), kSelinuxXattr, con.data(), con.size(), 0) != 0) {
        throw std::runtime_error("Failed to change SELinux context for " + path +
                                 ": " + strerror(errno));
    }
}

std::string lgetfilecon(const std::string &path) {
    ssize_t size = lgetxattr(path.c_str(), kSelinuxXattr, nullptr, 0);
    if (size < 0) {
        throw std::runtime_error("Failed to get SELinux context for " + path +
                                 ": " + strerror(errno));
    }
    std::vector<uint8_t> buf(static_cast<size_t>(size));
    if (size > 0) {
        ssize_t n = lgetxattr(path.c_str(), kSelinuxXattr, buf.data(),
                              buf.size());
        if (n < 0) {
            throw std::runtime_error("Failed to get SELinux context for " +
                                     path + ": " + strerror(errno));
        }
        buf.resize(static_cast<size_t>(n));
    }
    return utf8_lossy(buf.data(), buf.size());
}

void setsyscon(const std::string &path) { lsetfilecon(path, kSystemCon); }

void restore_syscon(const std::string &dir) {
    walk_serial(dir, [](const std::string &path) { setsyscon(path); });
}

void restorecon() {
    lsetfilecon(kDaemonPath, kKsuCon);
    walk_serial(kModuleDir, [](const std::string &path) {
        std::string con;
        try {
            con = lgetfilecon(path);
        } catch (const std::exception &) {
            return;
        }
        if (con == kUnlabelCon || con.empty())
            lsetfilecon(path, kSystemCon);
    });
}

// ---- sepolicy ----

void sepolicy_live_patch(const std::string &policy) {
    auto result = parse_sepolicy(trim(policy), false);
    for (const auto &statement : result)
        std::cout << debug_statement(statement) << "\n";
    apply_rules_batch(result, false);
}

void sepolicy_apply_file(const std::string &path) {
    sepolicy_live_patch(read_text_file(path));
}

void sepolicy_check_rule(const std::string &policy) {
    struct stat st {};
    std::string content;
    if (stat(policy.c_str(), &st) == 0)
        content = read_text_file(policy);
    else
        content = policy;
    parse_sepolicy(trim(content), true);
}

} // namespace nc

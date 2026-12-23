// SPDX-License-Identifier: GPL-3.0-or-later
#include "preinit.hpp"

#include "defs.hpp"
#include "log.hpp"
#include "module.hpp"
#include "module_internal.hpp"
#include "selinux.hpp"
#include "util.hpp"

#include <algorithm>
#include <cerrno>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <exception>
#include <filesystem>
#include <map>
#include <optional>
#include <set>
#include <stdexcept>
#include <string>
#include <utility>
#include <vector>

#include <dirent.h>
#include <fcntl.h>
#include <sys/stat.h>
#include <sys/statvfs.h>
#include <unistd.h>

namespace nc {

namespace {

constexpr uint64_t kBlock = 4096;
constexpr uint64_t kLimitTotal = 4ULL << 20;
constexpr uint64_t kReserve = 8ULL << 20;
constexpr uint64_t kBootcountLimit = 3;

constexpr const char *kStateOk = "ok";
constexpr const char *kStateNoSpace = "no_space";
constexpr const char *kStateError = "error";
constexpr const char *kStateBootloop = "bootloop";

struct Entry {
    std::string rel;
    bool is_dir = false;
    uint64_t size = 0;
    int64_t ctime_sec = 0;
    int64_t ctime_nsec = 0;
    uint32_t mode = 0;

    std::string manifest_line(const std::string &id) const {
        char mode_buf[32];
        std::snprintf(mode_buf, sizeof(mode_buf), "%o", mode);
        return id + "\t" + (is_dir ? "d" : "f") + "\t" + std::to_string(size) + "\t" +
               std::to_string(ctime_sec) + "." + std::to_string(ctime_nsec) + "\t" + mode_buf +
               "\t" + rel;
    }
};

struct Status {
    std::string id;
    std::string state;
    std::string message;
};

struct Candidate {
    std::string id;
    std::string src;
    std::vector<Entry> entries;
};

uint64_t round_up(uint64_t size) {
    if (size == 0)
        return 0;
    return ((size - 1) / kBlock + 1) * kBlock;
}

std::vector<std::string> rust_lines(const std::string &s) {
    std::vector<std::string> lines;
    size_t start = 0;
    while (start < s.size()) {
        size_t nl = s.find('\n', start);
        size_t end = nl == std::string::npos ? s.size() : nl;
        std::string line = s.substr(start, end - start);
        if (!line.empty() && line.back() == '\r')
            line.pop_back();
        lines.push_back(std::move(line));
        if (nl == std::string::npos)
            break;
        start = nl + 1;
    }
    return lines;
}

std::vector<std::string> splitn3_space(const std::string &line) {
    std::vector<std::string> parts;
    size_t start = 0;
    for (int i = 0; i < 2; i++) {
        size_t pos = line.find(' ', start);
        if (pos == std::string::npos) {
            parts.push_back(line.substr(start));
            return parts;
        }
        parts.push_back(line.substr(start, pos - start));
        start = pos + 1;
    }
    parts.push_back(line.substr(start));
    return parts;
}

void scan(const std::string &root, const std::string &rel, std::vector<Entry> &out) {
    std::string dir = rel.empty() ? root : path_join(root, rel);
    std::vector<std::string> names;
    try {
        names = detail::list_dir_names(dir);
    } catch (const std::exception &e) {
        throw std::runtime_error("Failed to read " + dir + ": " + e.what());
    }
    std::sort(names.begin(), names.end());
    for (const auto &name : names) {
        std::string next_rel = rel.empty() ? name : rel + "/" + name;
        std::string full = path_join(root, next_rel);
        struct stat st{};
        if (::lstat(full.c_str(), &st) != 0) {
            throw std::runtime_error("Failed to stat " + full + ": " + ::strerror(errno));
        }
        bool is_directory = S_ISDIR(st.st_mode);
        bool is_regular = S_ISREG(st.st_mode);
        if (!is_directory && !is_regular)
            throw std::runtime_error("unsupported file type: " + next_rel);

        Entry entry;
        entry.rel = next_rel;
        entry.is_dir = is_directory;
        entry.size = is_regular ? static_cast<uint64_t>(st.st_size) : 0;
        entry.ctime_sec = static_cast<int64_t>(st.st_ctim.tv_sec);
        entry.ctime_nsec = static_cast<int64_t>(st.st_ctim.tv_nsec);
        entry.mode = static_cast<uint32_t>(st.st_mode & 07777);
        out.push_back(std::move(entry));
        if (is_directory)
            scan(root, next_rel, out);
    }
}

uint64_t usage_of(const std::vector<Entry> &entries) {
    uint64_t total = kBlock;
    for (const auto &e : entries)
        total += e.is_dir ? kBlock : round_up(e.size);
    return total;
}

uint64_t disk_usage(const std::string &path) {
    struct stat st{};
    if (::lstat(path.c_str(), &st) != 0)
        return 0;
    uint64_t total = static_cast<uint64_t>(st.st_blocks) * 512ULL;
    if (S_ISDIR(st.st_mode)) {
        DIR *dir = ::opendir(path.c_str());
        if (dir) {
            while (struct dirent *ent = ::readdir(dir)) {
                if (::strcmp(ent->d_name, ".") == 0 || ::strcmp(ent->d_name, "..") == 0)
                    continue;
                total += disk_usage(path_join(path, ent->d_name));
            }
            ::closedir(dir);
        }
    }
    return total;
}

uint64_t available(const std::string &path) {
    struct statvfs st{};
    if (::statvfs(path.c_str(), &st) != 0) {
        throw std::runtime_error("Failed to statvfs " + path + ": " + ::strerror(errno));
    }
    return static_cast<uint64_t>(st.f_bavail) * static_cast<uint64_t>(st.f_frsize);
}

void secure_impl(const std::string &path, uint32_t mode, const std::string &con) {
    if (::lchown(path.c_str(), 0, 0) != 0) {
        throw std::runtime_error("Failed to chown " + path + ": " + ::strerror(errno));
    }
    if (::chmod(path.c_str(), static_cast<mode_t>(mode & 0755)) != 0) {
        throw std::runtime_error("Failed to chmod " + path + ": " + ::strerror(errno));
    }
    try {
        lsetfilecon(path, con);
    } catch (const std::exception &e) {
        LOGW("%s", e.what());
    }
}

void sync_dir(const std::string &path) {
    int fd = ::open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        LOGW("Failed to sync %s: %s", path.c_str(), ::strerror(errno));
        return;
    }
    if (::fsync(fd) != 0)
        LOGW("Failed to sync %s: %s", path.c_str(), ::strerror(errno));
    ::close(fd);
}

void remove_dir_all_checked(const std::string &path) {
    struct stat st{};
    if (::lstat(path.c_str(), &st) != 0) {
        throw std::runtime_error("Failed to remove " + path + ": " + ::strerror(errno));
    }
    if (!S_ISDIR(st.st_mode) && !S_ISLNK(st.st_mode)) {
        throw std::runtime_error("Failed to remove " + path + ": Not a directory");
    }
    std::error_code ec;
    std::filesystem::remove_all(path, ec);
    if (ec)
        throw std::runtime_error("Failed to remove " + path + ": " + ec.message());
}

void copy_file_checked(const std::string &from, const std::string &to) {
    int in = ::open(from.c_str(), O_RDONLY | O_CLOEXEC);
    if (in < 0) {
        throw std::runtime_error("Failed to copy " + from + ": " + ::strerror(errno));
    }
    struct stat st{};
    if (::fstat(in, &st) != 0) {
        int err = errno;
        ::close(in);
        throw std::runtime_error("Failed to copy " + from + ": " + ::strerror(err));
    }
    int out = ::open(to.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600);
    if (out < 0) {
        int err = errno;
        ::close(in);
        throw std::runtime_error("Failed to copy " + from + ": " + ::strerror(err));
    }

    char buf[65536];
    for (;;) {
        ssize_t n;
        do {
            n = ::read(in, buf, sizeof(buf));
        } while (n < 0 && errno == EINTR);
        if (n < 0) {
            int err = errno;
            ::close(in);
            ::close(out);
            throw std::runtime_error("Failed to copy " + from + ": " + ::strerror(err));
        }
        if (n == 0)
            break;
        ssize_t off = 0;
        while (off < n) {
            ssize_t w;
            do {
                w = ::write(out, buf + off, static_cast<size_t>(n - off));
            } while (w < 0 && errno == EINTR);
            if (w < 0) {
                int err = errno;
                ::close(in);
                ::close(out);
                throw std::runtime_error("Failed to copy " + from + ": " + ::strerror(err));
            }
            off += w;
        }
    }
    ::fchmod(out, static_cast<mode_t>(st.st_mode & 07777));
    if (::fsync(out) != 0) {
        int err = errno;
        ::close(in);
        ::close(out);
        throw std::runtime_error("Failed to sync " + to + ": " + ::strerror(err));
    }
    ::close(in);
    ::close(out);
}

void install(const std::string &preinit_dir, const std::string &id, const std::string &src,
             const std::vector<Entry> &entries, const std::string &con) {
    std::string tmp = path_join(preinit_dir, "." + id + ".tmp");
    if (detail::fs_exists(tmp))
        remove_dir_all_checked(tmp);
    if (::mkdir(tmp.c_str(), 0777) != 0)
        throw std::runtime_error("Failed to create " + tmp + ": " + ::strerror(errno));
    secure_impl(tmp, 0755, con);

    for (const auto &entry : entries) {
        std::string to = path_join(tmp, entry.rel);
        if (entry.is_dir) {
            if (::mkdir(to.c_str(), 0777) != 0)
                throw std::runtime_error("Failed to create " + to + ": " + ::strerror(errno));
        } else {
            std::string from = path_join(src, entry.rel);
            copy_file_checked(from, to);
        }
        secure_impl(to, entry.mode, con);
    }
    for (const auto &entry : entries) {
        if (entry.is_dir)
            sync_dir(path_join(tmp, entry.rel));
    }
    sync_dir(tmp);

    std::string dst = path_join(preinit_dir, id);
    std::string old = path_join(preinit_dir, "." + id + ".old");
    if (detail::fs_exists(dst)) {
        if (detail::fs_exists(old))
            remove_dir_all_checked(old);
        if (::rename(dst.c_str(), old.c_str()) != 0)
            throw std::runtime_error("Failed to rename " + dst + " -> " + old + ": " +
                                     ::strerror(errno));
    }
    if (::rename(tmp.c_str(), dst.c_str()) != 0)
        throw std::runtime_error("Failed to rename " + tmp + " -> " + dst + ": " +
                                 ::strerror(errno));
    sync_dir(preinit_dir);
    if (detail::fs_exists(old))
        remove_dir_all_checked(old);
}

bool read_file_opt(const std::string &path, std::vector<uint8_t> &out) {
    try {
        out = read_binary_file(path);
        return true;
    } catch (const std::exception &) {
        return false;
    }
}

bool same_copy(const std::string &dst, const std::string &src,
               const std::vector<Entry> &entries) {
    std::vector<Entry> existing;
    try {
        scan(dst, "", existing);
    } catch (const std::exception &) {
        return false;
    }
    if (existing.size() != entries.size())
        return false;
    for (size_t i = 0; i < entries.size(); i++) {
        const Entry &want = entries[i];
        const Entry &have = existing[i];
        if (want.rel != have.rel || want.is_dir != have.is_dir ||
            (want.mode & 0755) != have.mode)
            return false;
        if (want.is_dir)
            continue;
        if (want.size != have.size)
            return false;
        std::vector<uint8_t> a, b;
        if (!read_file_opt(path_join(src, want.rel), a) ||
            !read_file_opt(path_join(dst, have.rel), b) || a != b)
            return false;
    }
    return true;
}

std::map<std::string, std::vector<std::string>> read_manifest(const std::string &path) {
    std::map<std::string, std::vector<std::string>> manifest;
    std::string content;
    try {
        content = read_text_file(path);
    } catch (const std::exception &) {
        return manifest;
    }
    for (const auto &line : rust_lines(content)) {
        size_t tab = line.find('\t');
        if (tab != std::string::npos)
            manifest[line.substr(0, tab)].push_back(line);
    }
    return manifest;
}

std::string tmp_extension_path(const std::string &path) {
    size_t slash = path.find_last_of('/');
    std::string dir = slash == std::string::npos ? "" : path.substr(0, slash + 1);
    std::string name = slash == std::string::npos ? path : path.substr(slash + 1);
    size_t dot = name.rfind('.');
    std::string base = (dot != std::string::npos && dot != 0) ? name.substr(0, dot) : name;
    return dir + base + ".tmp";
}

void write_atomic(const std::string &path, const std::string &content) {
    std::string tmp = tmp_extension_path(path);
    try {
        write_text_file(tmp, content);
    } catch (const std::exception &e) {
        throw std::runtime_error("Failed to write " + tmp + ": " + e.what());
    }
    int fd = ::open(tmp.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0)
        throw std::runtime_error("Failed to open " + tmp + ": " + ::strerror(errno));
    if (::fsync(fd) != 0) {
        int err = errno;
        ::close(fd);
        throw std::runtime_error("Failed to sync " + tmp + ": " + ::strerror(err));
    }
    ::close(fd);
    if (::rename(tmp.c_str(), path.c_str()) != 0) {
        throw std::runtime_error("Failed to rename to " + path + ": " + ::strerror(errno));
    }
}

void write_status(const std::vector<Status> &status) {
    std::string content;
    for (const auto &s : status)
        content += s.id + " " + s.state + " " + s.message + "\n";
    try {
        ensure_dir_exists(kWorkingDir);
        write_atomic(kPreinitStatusPath, content);
    } catch (const std::exception &e) {
        LOGW("Failed to write preinit status: %s", e.what());
    }
}

bool remove_entry(const std::string &path) {
    if (is_dir(path)) {
        std::error_code ec;
        std::filesystem::remove_all(path, ec);
        if (ec) {
            LOGW("Failed to remove %s: %s", path.c_str(), ec.message().c_str());
            return false;
        }
        return true;
    }
    if (::unlink(path.c_str()) != 0) {
        LOGW("Failed to remove %s: %s", path.c_str(), ::strerror(errno));
        return false;
    }
    return true;
}

void remove_all(const std::string &ksu_dir) {
    std::string preinit_dir = path_join(ksu_dir, kPreinitSubdir);
    if (detail::fs_exists(preinit_dir)) {
        std::error_code ec;
        std::filesystem::remove_all(preinit_dir, ec);
        if (ec)
            LOGW("Failed to remove %s: %s", preinit_dir.c_str(), ec.message().c_str());
    }
    ::unlink(path_join(ksu_dir, kPreinitBootcountFile).c_str());
}

void remove_unlisted(const std::string &preinit_dir, const std::set<std::string> &keep,
                     bool &changed) {
    std::vector<std::string> names;
    try {
        names = detail::list_dir_names(preinit_dir);
    } catch (const std::exception &e) {
        throw std::runtime_error("Failed to read " + preinit_dir + ": " + e.what());
    }
    for (const auto &name : names) {
        if (name == kPreinitManifestFile || keep.count(name))
            continue;
        if (remove_entry(path_join(preinit_dir, name)) && !starts_with(name, ".")) {
            LOGI("preinit: removed %s", name.c_str());
            changed = true;
        }
    }
}

void sync_candidates(const std::string &ksu_dir, const std::string &con,
                     const std::vector<Candidate> &candidates, std::vector<Status> &status,
                     bool &changed) {
    std::string preinit_dir = path_join(ksu_dir, kPreinitSubdir);

    ensure_dir_exists(ksu_dir);
    secure_impl(ksu_dir, 0755, con);
    ensure_dir_exists(preinit_dir);
    secure_impl(preinit_dir, 0755, con);

    std::string manifest_path = path_join(preinit_dir, kPreinitManifestFile);
    auto old_manifest = read_manifest(manifest_path);

    uint64_t free_space = available(ksu_dir) + disk_usage(preinit_dir);
    uint64_t free_after_reserve = free_space >= kReserve ? free_space - kReserve : 0;
    uint64_t budget = std::min(kLimitTotal, free_after_reserve);
    uint64_t used = 2 * kBlock;

    struct Fit {
        const Candidate *candidate;
        uint64_t need;
    };
    std::vector<Fit> fit;
    for (const auto &candidate : candidates) {
        uint64_t need = usage_of(candidate.entries);
        if (used > budget || need > budget - used) {
            uint64_t left = used < budget ? budget - used : 0;
            LOGI("preinit: %s needs %llu bytes, %llu left", candidate.id.c_str(),
                 static_cast<unsigned long long>(need), static_cast<unsigned long long>(left));
            status.push_back({candidate.id, kStateNoSpace,
                              "need " + std::to_string(need) + ", available " +
                                  std::to_string(left)});
            continue;
        }
        used += need;
        fit.push_back({&candidate, need});
    }

    std::set<std::string> wanted;
    for (const auto &f : fit)
        wanted.insert(f.candidate->id);
    remove_unlisted(preinit_dir, wanted, changed);

    std::set<std::string> keep;
    std::string manifest;
    for (const auto &f : fit) {
        const Candidate &candidate = *f.candidate;
        const std::string &id = candidate.id;
        const std::string &src = candidate.src;
        const auto &entries = candidate.entries;

        std::vector<std::string> lines;
        lines.reserve(entries.size());
        for (const auto &e : entries)
            lines.push_back(e.manifest_line(id));
        std::string dst = path_join(preinit_dir, id);

        bool unchanged = false;
        if (is_dir(dst)) {
            auto it = old_manifest.find(id);
            if ((it != old_manifest.end() && it->second == lines) ||
                same_copy(dst, src, entries)) {
                unchanged = true;
            }
        }
        if (!unchanged) {
            if (available(ksu_dir) < f.need + kReserve && detail::fs_exists(dst)) {
                remove_entry(dst);
                changed = true;
            }
            uint64_t avail = available(ksu_dir);
            if (avail < f.need + kReserve) {
                uint64_t left = avail >= kReserve ? avail - kReserve : 0;
                status.push_back({id, kStateNoSpace,
                                  "need " + std::to_string(f.need) + ", available " +
                                      std::to_string(left)});
                continue;
            }
            try {
                install(preinit_dir, id, src, entries, con);
            } catch (const std::exception &e) {
                LOGW("preinit: install %s failed: %s", id.c_str(), e.what());
                status.push_back({id, kStateError, e.what()});
                continue;
            }
            LOGI("preinit: synced %s", id.c_str());
            changed = true;
        }

        keep.insert(id);
        for (const auto &line : lines) {
            manifest += line;
            manifest.push_back('\n');
        }
        status.push_back({id, kStateOk, ""});
    }

    remove_unlisted(preinit_dir, keep, changed);

    write_atomic(manifest_path, manifest);
    try {
        lsetfilecon(manifest_path, con);
    } catch (const std::exception &e) {
        LOGW("%s", e.what());
    }
    sync_dir(preinit_dir);
}

std::string bootcount_path() {
    return path_join(preinit_ksu_dir(), kPreinitBootcountFile);
}

uint64_t read_bootcount() {
    std::string content;
    try {
        content = read_text_file(bootcount_path());
    } catch (const std::exception &) {
        return 0;
    }
    std::string trimmed = trim(content);
    if (trimmed.empty())
        return 0;
    size_t i = 0;
    if (trimmed[0] == '+')
        i = 1;
    if (i == trimmed.size())
        return 0;
    uint64_t value = 0;
    for (; i < trimmed.size(); i++) {
        char c = trimmed[i];
        if (c < '0' || c > '9')
            return 0;
        uint64_t digit = static_cast<uint64_t>(c - '0');
        if (value > (UINT64_MAX - digit) / 10)
            return 0;
        value = value * 10 + digit;
    }
    return value;
}

bool disabled_by_bootloop() { return read_bootcount() > kBootcountLimit; }

} // namespace

void preinit_secure(const std::string &path, uint32_t mode, const std::string &con) {
    secure_impl(path, mode, con);
}

void preinit_sync(const std::string &ksu_dir, const std::vector<std::string> &stale_ksu_dirs,
                  const std::map<std::string, std::string> &modules, const std::string &con) {
    for (const auto &stale : stale_ksu_dirs)
        remove_all(stale);

    std::vector<Status> status;
    std::vector<Candidate> candidates;
    for (const auto &kv : modules) {
        const std::string &id = kv.first;
        const std::string &module_dir = kv.second;
        std::string src = path_join(module_dir, kModulePreinitDir);
        if (!is_dir(src))
            continue;

        std::vector<Entry> entries;
        bool ok = false;
        std::string error;
        if (is_file(path_join(src, kPreinitConf))) {
            try {
                scan(src, "", entries);
                ok = true;
            } catch (const std::exception &e) {
                error = e.what();
            }
        } else {
            error = std::string(kPreinitConf) + " not found";
        }
        if (ok) {
            candidates.push_back({id, src, std::move(entries)});
        } else {
            status.push_back({id, kStateError, error});
        }
    }

    if (candidates.empty()) {
        remove_all(ksu_dir);
        write_status(status);
        return;
    }

    bool changed = false;
    std::exception_ptr error_ptr;
    std::string error_message;
    try {
        sync_candidates(ksu_dir, con, candidates, status, changed);
    } catch (const std::exception &e) {
        error_ptr = std::current_exception();
        error_message = e.what();
    } catch (...) {
        error_ptr = std::current_exception();
        error_message = "unknown error";
    }
    if (error_ptr) {
        for (const auto &candidate : candidates) {
            bool present = false;
            for (const auto &s : status) {
                if (s.id == candidate.id) {
                    present = true;
                    break;
                }
            }
            if (!present)
                status.push_back({candidate.id, kStateError, error_message});
        }
    }

    if (changed) {
        ::unlink(path_join(ksu_dir, kPreinitBootcountFile).c_str());
        sync_dir(ksu_dir);
    }

    std::sort(status.begin(), status.end(),
              [](const Status &a, const Status &b) { return a.id < b.id; });
    write_status(status);
    if (error_ptr)
        std::rethrow_exception(error_ptr);
}

void preinit_on_boot_completed() {
    uint64_t count = read_bootcount();
    std::string path = bootcount_path();
    if (count > kBootcountLimit) {
        LOGW("preinit was disabled after %llu failed boots, delete %s to retry",
             static_cast<unsigned long long>(kBootcountLimit), path.c_str());
        return;
    }
    if (count > 0)
        ::unlink(path.c_str());
}

std::map<std::string, std::string> preinit_module_states() {
    bool bootloop = disabled_by_bootloop();
    std::string content;
    try {
        content = read_text_file(kPreinitStatusPath);
    } catch (const std::exception &) {
        return {};
    }
    std::map<std::string, std::string> states;
    for (const auto &line : rust_lines(content)) {
        auto parts = splitn3_space(line);
        if (parts.size() < 2)
            continue;
        std::string state = parts[1];
        if (bootloop && state == kStateOk)
            state = kStateBootloop;
        states[parts[0]] = std::move(state);
    }
    return states;
}

std::optional<std::pair<std::string, std::string>> preinit_status_of(const std::string &id) {
    std::string content;
    try {
        content = read_text_file(kPreinitStatusPath);
    } catch (const std::exception &) {
        return std::nullopt;
    }
    for (const auto &line : rust_lines(content)) {
        auto parts = splitn3_space(line);
        if (parts.empty() || parts[0] != id)
            continue;
        std::string state = parts.size() > 1 ? parts[1] : "";
        std::string message = parts.size() > 2 ? trim(parts[2]) : "";
        return std::make_pair(state, message);
    }
    return std::nullopt;
}

} // namespace nc

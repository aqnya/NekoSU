// SPDX-License-Identifier: GPL-3.0-or-later
#include "resetprop.hpp"

#include "defs.hpp"
#include "log.hpp"
#include "util.hpp"

#include <fcntl.h>
#include <sys/wait.h>
#include <unistd.h>

#include <cerrno>
#include <cstdio>
#include <cstring>
#include <stdexcept>
#include <vector>

namespace nc {

[[noreturn]] void resetprop_main(const std::vector<std::string> &args) {
    std::vector<char *> argv;
    std::string path = kResetpropPath;
    argv.push_back(const_cast<char *>(path.c_str()));
    for (size_t i = 1; i < args.size(); i++)
        argv.push_back(const_cast<char *>(args[i].c_str()));
    argv.push_back(nullptr);
    pid_t pid = fork();
    if (pid < 0) {
        fprintf(stderr, "resetprop: failed to exec %s: %s\n", kResetpropPath, strerror(errno));
        _exit(1);
    }
    if (pid == 0) {
        execv(kResetpropPath, argv.data());
        fprintf(stderr, "resetprop: failed to exec %s: %s\n", kResetpropPath, strerror(errno));
        _exit(1);
    }
    int status = 0;
    while (waitpid(pid, &status, 0) < 0) {
        if (errno != EINTR) {
            fprintf(stderr, "resetprop: failed to wait for %s: %s\n", kResetpropPath,
                    strerror(errno));
            _exit(1);
        }
    }
    _exit(WIFEXITED(status) ? WEXITSTATUS(status) : 1);
}

void load_system_prop_file(const std::string &path) {
    int pfd[2];
    if (pipe2(pfd, O_CLOEXEC) != 0)
        throw std::runtime_error(std::string("pipe2 failed: ") + strerror(errno));
    pid_t pid = fork();
    if (pid < 0) {
        close(pfd[0]);
        close(pfd[1]);
        throw std::runtime_error(std::string("fork failed: ") + strerror(errno));
    }
    if (pid == 0) {
        close(pfd[0]);
        dup2(pfd[1], STDERR_FILENO);
        int devnull = open("/dev/null", O_RDWR);
        if (devnull >= 0) {
            dup2(devnull, STDIN_FILENO);
            dup2(devnull, STDOUT_FILENO);
            close(devnull);
        }
        close(pfd[1]);
        execl(kResetpropPath, "resetprop", "-n", "--file", path.c_str(), (char *)nullptr);
        _exit(127);
    }
    close(pfd[1]);
    std::string err;
    char buf[1024];
    for (;;) {
        ssize_t n = read(pfd[0], buf, sizeof(buf));
        if (n > 0)
            err.append(buf, static_cast<size_t>(n));
        else if (n == 0 || errno != EINTR)
            break;
    }
    close(pfd[0]);
    int status = 0;
    while (waitpid(pid, &status, 0) < 0 && errno == EINTR) {
    }
    bool ok = WIFEXITED(status) && WEXITSTATUS(status) == 0;
    std::string trimmed = trim(err);
    if (!ok) {
        if (!trimmed.empty())
            throw std::runtime_error("Failed to load properties from " + path + ": " + trimmed);
        std::string status_text;
        if (WIFEXITED(status))
            status_text = "exit status: " + std::to_string(WEXITSTATUS(status));
        else if (WIFSIGNALED(status))
            status_text = "signal: " + std::to_string(WTERMSIG(status));
        else
            status_text = "unknown status";
        throw std::runtime_error("Failed to load properties from " + path + ": " + status_text);
    }
    if (err.find("rebuild is needed") != std::string::npos) {
        LOGW("warning: after loaded prop file from %s, rebuild is needed!", path.c_str());
    } else if (!trimmed.empty()) {
        LOGW("%s", trimmed.c_str());
    }
    LOGI("Loaded system.prop from %s", path.c_str());
}

} // namespace nc

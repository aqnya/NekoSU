// SPDX-License-Identifier: GPL-3.0-or-later
#include "root_file.hpp"

#include <fcntl.h>
#include <signal.h>
#include <sys/stat.h>
#include <unistd.h>

#include <cstddef>
#include <cstdint>
#include <cerrno>

#include "process.hpp"

namespace nekosu::jni
{

namespace
{

constexpr size_t kReadChunk = 65536;

constexpr off_t kMaxRootFileBytes = 32LL * 1024 * 1024;

[[noreturn]] void root_reader_child(const char *path, int pipe_write)
{
	if (setresuid(0, 0, 0) != 0 || getuid() != 0)
		_exit(1);

	const int file = open(path, O_RDONLY | O_CLOEXEC);
	if (file < 0)
		_exit(2);

	struct stat st{};
	if (fstat(file, &st) != 0 || !S_ISREG(st.st_mode) || st.st_size > kMaxRootFileBytes) {
		close(file);
		_exit(3);
	}

	uint8_t buffer[kReadChunk];
	while (true) {
		const ssize_t n = read(file, buffer, sizeof(buffer));
		if (n > 0) {
			ssize_t off = 0;
			while (off < n) {
				const ssize_t w = write(pipe_write, buffer + off,
							static_cast<size_t>(n - off));
				if (w > 0) {
					off += w;
				} else if (w < 0 && errno == EINTR) {
					continue;
				} else {
					close(file);
					_exit(4);
				}
			}
		} else if (n == 0) {
			break;
		} else if (errno != EINTR) {
			close(file);
			_exit(5);
		}
	}
	close(file);
	close(pipe_write);
	_exit(0);
}

} // namespace

bool read_root_file(const char *path, std::vector<uint8_t> &out)
{
	out.clear();

	static const bool sigpipe_ignored = [] {
		signal(SIGPIPE, SIG_IGN);
		return true;
	}();
	(void)sigpipe_ignored;

	int pipe_fd[2];
	if (pipe(pipe_fd) != 0)
		return false;

	const pid_t pid = fork();
	if (pid < 0) {
		close(pipe_fd[0]);
		close(pipe_fd[1]);
		return false;
	}
	if (pid == 0) {
		close(pipe_fd[0]);
		root_reader_child(path, pipe_fd[1]);
	}

	close(pipe_fd[1]);

	uint8_t buffer[kReadChunk];
	while (true) {
		const ssize_t n = read(pipe_fd[0], buffer, sizeof(buffer));
		if (n > 0) {
			out.insert(out.end(), buffer, buffer + n);
		} else if (n == 0) {
			break;
		} else if (errno != EINTR) {
			break;
		}
	}
	close(pipe_fd[0]);

	return wait_child(pid) && !out.empty();
}

} // namespace nekosu::jni

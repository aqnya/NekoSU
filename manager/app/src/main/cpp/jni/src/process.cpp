// SPDX-License-Identifier: GPL-3.0-or-later
#include "process.hpp"

#include <errno.h>
#include <sys/wait.h>

namespace nekosu::jni
{

bool wait_child(pid_t pid)
{
	int status = 0;
	while (true) {
		if (waitpid(pid, &status, 0) >= 0)
			break;
		if (errno != EINTR)
			return false;
	}
	return WIFEXITED(status) && WEXITSTATUS(status) == 0;
}

} // namespace nekosu::jni

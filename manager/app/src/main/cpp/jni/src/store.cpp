// SPDX-License-Identifier: GPL-3.0-or-later
#include "store.hpp"

#include <sys/types.h>
#include <unistd.h>

#include "logging.hpp"
#include "nksu_store.h"
#include "process.hpp"

namespace nekosu::jni
{

namespace
{

template <typename Op> [[noreturn]] void store_child(Op op)
{
	if (setresuid(0, 0, 0) != 0 || getuid() != 0)
		_exit(1);
	const int32_t rc = op();
	if (rc != NKSU_STORE_OK) {
		LOGE("libstore: %s (rc=%d)", nksu_store_last_error(), rc);
	}
	_exit(rc == NKSU_STORE_OK ? 0 : 2);
}

} // namespace

bool persist_profile(uint32_t uid, uint32_t root_uid, uint64_t caps, int32_t ns, const char *domain)
{
	nksu_profile_entry entry = {};
	entry.uid = uid;
	entry.root_uid = root_uid;
	entry.caps = caps;
	entry.ns = ns;
	entry.domain = domain == nullptr ? "" : domain;

	const pid_t pid = fork();
	if (pid < 0)
		return false;
	if (pid == 0)
		store_child([&] { return nksu_store_profile_save(&entry); });
	return wait_child(pid);
}

bool remove_persisted_profile(uint32_t uid)
{
	const pid_t pid = fork();
	if (pid < 0)
		return false;
	if (pid == 0)
		store_child([&] { return nksu_store_profile_delete(uid); });
	return wait_child(pid);
}

bool persist_feature(int32_t id, uint64_t value)
{
	nksu_feature_entry entry = {};
	entry.id = id;
	entry.value = value;

	const pid_t pid = fork();
	if (pid < 0)
		return false;
	if (pid == 0)
		store_child([&] { return nksu_store_feature_save(&entry); });
	return wait_child(pid);
}

} // namespace nekosu::jni

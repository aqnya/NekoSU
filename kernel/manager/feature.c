// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Kernel feature registry, driven by the manager over IOC_FEATURE_*.
 *
 * KernelSU keeps an equivalent table (policy/feature.c) and lets the daemon flip the
 * switches; here the manager talks to the kernel directly through the control
 * fd, so there is no userspace daemon in the loop.
 *
 * The kernel owns the enabled-feature snapshot (/data/adb/nksu/feature): each
 * successful toggle writes the table out, and the boot path restores it once
 * /data is ready.
 */
#include "klog.h"
#include "guards.h"
#include <linux/cred.h>
#include <linux/err.h>
#include <linux/errno.h>
#include <linux/fs.h>
#include <linux/kernel.h>
#include <linux/limits.h>
#include <linux/mm.h>
#include <linux/mutex.h>
#include <linux/slab.h>
#include <linux/string.h>
#include <linux/types.h>

#include "manager/feature.h"
#include "selinux/selinux.h"

/* Last: redirects filp_open/kernel_read/kernel_write to resolved pointers. */
#include "lib/symbol/symbol_compat.h"

#define NKSU_MAX_FEATURES 16
#define NKSU_FEATURE_FILE "/data/adb/nksu/feature"
#define NKSU_FEATURE_FILE_MAX 4096

static DEFINE_MUTEX(nksu_feature_mutex);
static DEFINE_MUTEX(nksu_feature_store_lock);
static const struct nksu_feature *nksu_features[NKSU_MAX_FEATURES];
static int nksu_feature_count;

/*
 * Snapshot values for features that are not registered yet when the boot read
 * runs (SELinux hide registers after the ncore bootstrap component).  They are
 * applied as soon as the corresponding feature registers.
 */
struct nksu_feature_pending {
	u32 id;
	u32 value;
	bool set;
};

static struct nksu_feature_pending nksu_feature_pending[NKSU_MAX_FEATURES];

static bool feature_store_loaded;
static bool feature_store_suppress;

static const struct nksu_feature *nksu_feature_find(u32 id)
{
	int i;

	for (i = 0; i < nksu_feature_count; i++) {
		if (nksu_features[i]->id == id)
			return nksu_features[i];
	}
	return NULL;
}

static struct nksu_feature_pending *nksu_feature_pending_find(u32 id)
{
	int i;

	for (i = 0; i < NKSU_MAX_FEATURES; i++) {
		if (nksu_feature_pending[i].set && nksu_feature_pending[i].id == id)
			return &nksu_feature_pending[i];
	}
	return NULL;
}

static void nksu_feature_pending_put(u32 id, u32 value)
{
	struct nksu_feature_pending *slot = nksu_feature_pending_find(id);
	int i;

	if (slot) {
		slot->value = value;
		return;
	}
	for (i = 0; i < NKSU_MAX_FEATURES; i++) {
		if (!nksu_feature_pending[i].set) {
			nksu_feature_pending[i].id = id;
			nksu_feature_pending[i].value = value;
			nksu_feature_pending[i].set = true;
			return;
		}
	}
	pr_warn("no room to defer feature %u=%u\n", id, value);
}

static void nksu_feature_pending_drop(u32 id)
{
	struct nksu_feature_pending *slot = nksu_feature_pending_find(id);

	if (slot)
		slot->set = false;
}

int nksu_feature_register(const struct nksu_feature *feature)
{
	const struct nksu_feature *registered = NULL;
	struct nksu_feature_pending *pending;
	u32 pending_value = 0;
	bool apply_pending = false;
	int i, ret = 0;

	if (!feature || !feature->name)
		return -EINVAL;

	scoped_guard(nksu_mutex, &nksu_feature_mutex)
	{
		for (i = 0; i < nksu_feature_count; i++) {
			if (nksu_features[i]->id == feature->id) {
				ret = -EEXIST;
				goto out;
			}
		}
		if (nksu_feature_count >= NKSU_MAX_FEATURES) {
			ret = -ENOSPC;
			goto out;
		}
		nksu_features[nksu_feature_count++] = feature;
		if (READ_ONCE(feature_store_loaded)) {
			pending = nksu_feature_pending_find(feature->id);
			if (pending) {
				pending_value = pending->value;
				pending->set = false;
				apply_pending = true;
			}
		}
		registered = feature;
	}
out:
	if (apply_pending && registered && registered->set) {
		int apply_ret = registered->set(pending_value);

		if (apply_ret)
			pr_warn("apply deferred feature %u=%u failed: %d\n", registered->id,
				pending_value, apply_ret);
	}
	return ret;
}

int nksu_feature_get(u32 id, u32 *value)
{
	const struct nksu_feature *feature;
	int ret = -ENOENT;

	if (!value)
		return -EINVAL;

	guard(nksu_mutex)(&nksu_feature_mutex);
	feature = nksu_feature_find(id);
	if (feature && feature->get)
		ret = feature->get(value);
	return ret;
}

/* ── persistence ── */

static void nksu_feature_store_save(void);

int nksu_feature_set(u32 id, u32 value)
{
	const struct nksu_feature *feature;
	int ret = -ENOENT;

	scoped_guard(nksu_mutex, &nksu_feature_mutex)
	{
		feature = nksu_feature_find(id);
		if (feature && feature->set)
			ret = feature->set(value);
	}
	if (ret == 0)
		nksu_feature_store_save();
	return ret;
}

int nksu_feature_render(char *buf, size_t size)
{
	int i, len = 0;

	if (!buf || size == 0)
		return -EINVAL;

	guard(nksu_mutex)(&nksu_feature_mutex);
	for (i = 0; i < nksu_feature_count; i++) {
		const struct nksu_feature *feature = nksu_features[i];
		u32 value = 0;

		if (feature->get)
			feature->get(&value);

		len += scnprintf(buf + len, size - len, "%u %s %u\n", feature->id, feature->name, value);
		if ((size_t)len >= size)
			break;
	}

	return len;
}

static void nksu_feature_store_save(void)
{
	const struct cred *old;
	struct file *fp __free(nksu_filp) = NULL;
	loff_t pos = 0;
	char *buf __free(nksu_kvfree) = NULL;
	int head, len, total;

	guard(nksu_mutex)(&nksu_feature_store_lock);

	if (!READ_ONCE(feature_store_loaded) || READ_ONCE(feature_store_suppress))
		return;

	buf = kvmalloc(NKSU_FEATURE_FILE_MAX, GFP_KERNEL);
	if (!buf)
		return;

	head = scnprintf(buf, NKSU_FEATURE_FILE_MAX,
			 "# nksu feature snapshot v1\n"
			 "# <id> <name> <value>\n");
	if (head <= 0)
		return;

	len = nksu_feature_render(buf + head, NKSU_FEATURE_FILE_MAX - (size_t)head);
	if (len < 0) {
		pr_warn("serialize for %s failed: %d\n", NKSU_FEATURE_FILE, len);
		return;
	}
	total = head + len;
	if (total >= NKSU_FEATURE_FILE_MAX) {
		pr_warn("feature snapshot is too large: %d bytes\n", total);
		return;
	}

	old = nksu_borrow_creds_begin();
	if (!old)
		return;

	fp = filp_open(NKSU_FEATURE_FILE, O_WRONLY | O_CREAT | O_TRUNC, 0600);
	if (!IS_ERR(fp)) {
		while (pos < total) {
			ssize_t written = nksu_kwrite(fp, buf + pos, (size_t)(total - pos), &pos);

			if (written < 0) {
				pr_err("write %s failed: %d (pos=%lld)\n", NKSU_FEATURE_FILE,
				       (int)written, pos);
				break;
			}
			if (written == 0) {
				pr_err("write %s: short write at %lld\n", NKSU_FEATURE_FILE, pos);
				break;
			}
		}
	} else if (PTR_ERR(fp) != -ENOENT) {
		pr_err("open %s failed: %ld\n", NKSU_FEATURE_FILE, PTR_ERR(fp));
	}

	nksu_borrow_creds_end(old);
}

static char *nksu_feature_next_token(char **cursor)
{
	char *p = *cursor;
	char *start;

	if (!p)
		return NULL;
	while (*p == ' ' || *p == '\t' || *p == '\r')
		p++;
	if (!*p) {
		*cursor = NULL;
		return NULL;
	}
	start = p;
	while (*p && *p != ' ' && *p != '\t' && *p != '\r')
		p++;
	if (*p)
		*p++ = '\0';
	*cursor = p;
	return start;
}

static int nksu_feature_apply_loaded(u32 id, u32 value)
{
	const struct nksu_feature *feature;
	int ret = 0;

	scoped_guard(nksu_mutex, &nksu_feature_mutex)
	{
		feature = nksu_feature_find(id);
		if (!feature) {
			nksu_feature_pending_put(id, value);
			return 0;
		}
		if (!feature->set)
			return 0;
		ret = feature->set(value);
		if (!ret)
			nksu_feature_pending_drop(id);
	}
	return ret;
}

static int nksu_feature_apply_line(char *line)
{
	char *cursor = line;
	char *id_tok, *name_tok, *value_tok;
	unsigned int id;
	unsigned long long value;
	int ret;

	if (!cursor)
		return 0;
	while (*cursor == ' ' || *cursor == '\t')
		cursor++;
	if (!*cursor || *cursor == '#' || *cursor == '\r')
		return 0;

	id_tok = nksu_feature_next_token(&cursor);
	name_tok = nksu_feature_next_token(&cursor);
	value_tok = nksu_feature_next_token(&cursor);
	if (!id_tok || !name_tok || !value_tok)
		return -EINVAL;

	ret = kstrtouint(id_tok, 10, &id);
	if (ret)
		return ret;
	ret = kstrtoull(value_tok, 10, &value);
	if (ret)
		return ret;
	if (value > U32_MAX)
		return -ERANGE;

	return nksu_feature_apply_loaded(id, (u32)value);
}

int nksu_feature_store_load(void)
{
	const struct cred *old;
	loff_t pos = 0;
	loff_t size;
	ssize_t rd;
	char *buf __free(nksu_kvfree) = NULL;
	char *cursor;
	int ret = 0;
	struct file *fp __free(nksu_filp) = NULL;

	guard(nksu_mutex)(&nksu_feature_store_lock);

	old = nksu_borrow_creds_begin();
	if (!old)
		return -ENOMEM;

	WRITE_ONCE(feature_store_loaded, true);

	fp = filp_open(NKSU_FEATURE_FILE, O_RDONLY, 0);
	if (IS_ERR(fp)) {
		nksu_borrow_creds_end(old);
		return PTR_ERR(fp) == -ENOENT ? 0 : PTR_ERR(fp);
	}

	size = i_size_read(file_inode(fp));
	if (size <= 0 || size > NKSU_FEATURE_FILE_MAX) {
		nksu_borrow_creds_end(old);
		return size > NKSU_FEATURE_FILE_MAX ? -EFBIG : 0;
	}

	buf = kvmalloc((size_t)size + 1, GFP_KERNEL);
	if (!buf) {
		nksu_borrow_creds_end(old);
		return -ENOMEM;
	}

	rd = nksu_kread(fp, buf, (size_t)size, &pos);
	nksu_borrow_creds_end(old);
	if (rd <= 0)
		return rd < 0 ? (int)rd : 0;
	buf[rd] = '\0';

	WRITE_ONCE(feature_store_suppress, true);
	cursor = buf;
	while (cursor && *cursor) {
		char *line = strsep(&cursor, "\n");

		if (line && *line) {
			int line_ret = nksu_feature_apply_line(line);

			if (line_ret && !ret)
				ret = line_ret;
		}
	}
	WRITE_ONCE(feature_store_suppress, false);

	if (ret)
		pr_warn("%s had an entry that failed to load: %d\n", NKSU_FEATURE_FILE, ret);
	return ret;
}

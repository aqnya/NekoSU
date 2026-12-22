// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Decoder for the sepolicy batch sent through IOC_SET_SEPOLICY.
 *
 * Wire format (shared with KernelSU, see uapi/selinux.h):
 *   sequence of { u32 cmd; u32 subcmd; }
 *   each followed by N arguments, each encoded as
 *   { u32 len; u8 bytes[len]; u8 '\0'; }
 * where len == 0 encodes the wildcard / ALL argument.
 *
 * Every decoded command is dispatched to the rule engine in rule.c.
 */

#include "klog.h"

#include <linux/build_bug.h>
#include <linux/errno.h>
#include <linux/file.h>
#include <linux/fs.h>
#include <linux/kernel.h>
#include <linux/limits.h>
#include <linux/mm.h>
#include <linux/slab.h>
#include <linux/string.h>
#include <linux/uaccess.h>

#include "selinux/rule.h"
#include <uapi/selinux.h>
#include "ss/avtab.h"

struct nksu_sepol_cmd {
	u32 cmd;
	u32 subcmd;
};

/* The batch header must be exactly two u32s (no padding). */
_Static_assert(sizeof(struct nksu_sepol_cmd) == 2 * sizeof(u32),
	       "sepolicy command header must be two u32s");

struct nksu_sepol_cursor {
	const u8 *cur;
	const u8 *end;
};

static size_t cursor_remaining(const struct nksu_sepol_cursor *c)
{
	return (size_t)(c->end - c->cur);
}

static int read_u32(struct nksu_sepol_cursor *c, u32 *out)
{
	if (cursor_remaining(c) < sizeof(*out))
		return -EINVAL;
	memcpy(out, c->cur, sizeof(*out));
	c->cur += sizeof(*out);
	return 0;
}

static int read_cmd(struct nksu_sepol_cursor *c, struct nksu_sepol_cmd *out)
{
	if (cursor_remaining(c) < sizeof(*out))
		return -EINVAL;
	memcpy(out, c->cur, sizeof(*out));
	c->cur += sizeof(*out);
	return 0;
}

/*
 * Read a length-prefixed NUL-terminated string.  A zero length is the wire
 * encoding for the wildcard and returns *out == NULL.
 */
static int read_string(struct nksu_sepol_cursor *c, const char **out)
{
	size_t remaining;
	u32 len;
	const char *str;

	if (read_u32(c, &len))
		return -EINVAL;

	remaining = cursor_remaining(c);
	if ((size_t)len >= remaining)
		return -EINVAL;

	str = (const char *)c->cur;
	if (memchr(str, '\0', len) || str[len] != '\0')
		return -EINVAL;

	c->cur += (size_t)len + 1;
	*out = len ? str : NULL;
	return 0;
}

static int expected_argc(u32 cmd)
{
	switch (cmd) {
	case NKSU_SEPOLICY_CMD_NORMAL_PERM:
		return 4;
	case NKSU_SEPOLICY_CMD_XPERM:
		return 5;
	case NKSU_SEPOLICY_CMD_TYPE_STATE:
	case NKSU_SEPOLICY_CMD_ATTR:
		return 1;
	case NKSU_SEPOLICY_CMD_TYPE:
	case NKSU_SEPOLICY_CMD_TYPE_ATTR:
		return 2;
	case NKSU_SEPOLICY_CMD_TYPE_TRANSITION:
		return 5;
	case NKSU_SEPOLICY_CMD_TYPE_CHANGE:
		return 4;
	case NKSU_SEPOLICY_CMD_GENFSCON:
		return 3;
	default:
		return -EINVAL;
	}
}

static int require_arg(const char *arg)
{
	return arg ? 0 : -EINVAL;
}

static int apply_one(const struct nksu_sepol_cmd *h, const char *const *a)
{
	switch (h->cmd) {
	case NKSU_SEPOLICY_CMD_NORMAL_PERM:
		switch (h->subcmd) {
		case NKSU_SEPOLICY_SUBCMD_NORMAL_PERM_ALLOW:
			return sepolicy_add_rule(a[0], a[1], a[2], a[3], AVTAB_ALLOWED, false);
		case NKSU_SEPOLICY_SUBCMD_NORMAL_PERM_DENY:
			return sepolicy_add_rule(a[0], a[1], a[2], a[3], AVTAB_ALLOWED, true);
		case NKSU_SEPOLICY_SUBCMD_NORMAL_PERM_AUDITALLOW:
			return sepolicy_add_rule(a[0], a[1], a[2], a[3], AVTAB_AUDITALLOW, false);
		case NKSU_SEPOLICY_SUBCMD_NORMAL_PERM_DONTAUDIT:
			return sepolicy_add_rule(a[0], a[1], a[2], a[3], AVTAB_AUDITDENY, true);
		default:
			return -EINVAL;
		}

	case NKSU_SEPOLICY_CMD_XPERM:
		if (require_arg(a[3]) || require_arg(a[4]))
			return -EINVAL;
		switch (h->subcmd) {
		case NKSU_SEPOLICY_SUBCMD_XPERM_ALLOW:
			return sepolicy_add_xperm(a[0], a[1], a[2], a[4], AVTAB_XPERMS_ALLOWED,
						  false);
		case NKSU_SEPOLICY_SUBCMD_XPERM_AUDITALLOW:
			return sepolicy_add_xperm(a[0], a[1], a[2], a[4], AVTAB_XPERMS_AUDITALLOW,
						  false);
		case NKSU_SEPOLICY_SUBCMD_XPERM_DONTAUDIT:
			return sepolicy_add_xperm(a[0], a[1], a[2], a[4], AVTAB_XPERMS_DONTAUDIT,
						  false);
		default:
			return -EINVAL;
		}

	case NKSU_SEPOLICY_CMD_TYPE_STATE:
		if (require_arg(a[0]))
			return -EINVAL;
		if (h->subcmd == NKSU_SEPOLICY_SUBCMD_TYPE_STATE_PERMISSIVE)
			return sepolicy_set_permissive(a[0]);
		if (h->subcmd == NKSU_SEPOLICY_SUBCMD_TYPE_STATE_ENFORCE)
			return sepolicy_set_enforce(a[0]);
		return -EINVAL;

	case NKSU_SEPOLICY_CMD_TYPE:
		if (require_arg(a[0]) || require_arg(a[1]))
			return -EINVAL;
		/* Add the type, then attach its attribute; if only the attribute
		 * attach fails the batch reports the error to userspace.
		 */
		{
			int ret = sepolicy_add_type(a[0]);

			if (ret)
				return ret;
			return sepolicy_add_typeattribute(a[0], a[1]);
		}

	case NKSU_SEPOLICY_CMD_TYPE_ATTR:
		if (require_arg(a[0]) || require_arg(a[1]))
			return -EINVAL;
		return sepolicy_add_typeattribute(a[0], a[1]);

	case NKSU_SEPOLICY_CMD_ATTR:
		if (require_arg(a[0]))
			return -EINVAL;
		return sepolicy_add_attribute(a[0]);

	case NKSU_SEPOLICY_CMD_TYPE_TRANSITION:
		if (require_arg(a[0]) || require_arg(a[1]) || require_arg(a[2]) ||
		    require_arg(a[3]))
			return -EINVAL;
		return sepolicy_add_type_transition(a[0], a[1], a[2], a[3], a[4]);

	case NKSU_SEPOLICY_CMD_TYPE_CHANGE:
		if (require_arg(a[0]) || require_arg(a[1]) || require_arg(a[2]) ||
		    require_arg(a[3]))
			return -EINVAL;
		if (h->subcmd == NKSU_SEPOLICY_SUBCMD_TYPE_CHANGE_CHANGE)
			return sepolicy_add_type_change(a[0], a[1], a[2], a[3]);
		if (h->subcmd == NKSU_SEPOLICY_SUBCMD_TYPE_CHANGE_MEMBER)
			return sepolicy_add_type_member(a[0], a[1], a[2], a[3]);
		return -EINVAL;

	case NKSU_SEPOLICY_CMD_GENFSCON:
		if (require_arg(a[0]) || require_arg(a[1]) || require_arg(a[2]))
			return -EINVAL;
		return sepolicy_add_genfscon(a[0], a[1], a[2]);

	default:
		return -EINVAL;
	}
}

int sepolicy_apply_batch(const void __user *user_data, size_t data_len)
{
	struct nksu_sepol_cursor cursor;
	struct nksu_sepol_cmd header;
	u8 *payload;
	int applied = 0, first_error = 0, ret = 0;

	if (!user_data || !data_len)
		return -EINVAL;
	if (data_len > NKSU_SEPOLICY_MAX_BATCH_SIZE)
		return -E2BIG;

	payload = kvmalloc(data_len, GFP_KERNEL);
	if (!payload)
		return -ENOMEM;
	if (copy_from_user(payload, user_data, data_len)) {
		kvfree(payload);
		return -EFAULT;
	}

	cursor.cur = payload;
	cursor.end = payload + data_len;

	sepolicy_batch_begin();
	while (cursor.cur < cursor.end) {
		const char *args[NKSU_SEPOLICY_MAX_ARGS] = {};
		int argc, i;

		ret = read_cmd(&cursor, &header);
		if (ret) {
			pr_err("sepolicy batch: truncated command header\n");
			break;
		}

		argc = expected_argc(header.cmd);
		if (argc < 0 || argc > NKSU_SEPOLICY_MAX_ARGS) {
			pr_err("sepolicy batch: unknown command %u\n", header.cmd);
			ret = -EINVAL;
			break;
		}

		for (i = 0; i < argc; i++) {
			ret = read_string(&cursor, &args[i]);
			if (ret) {
				pr_err("sepolicy batch: malformed argument %d of cmd %u/%u\n", i,
				       header.cmd, header.subcmd);
				break;
			}
		}
		if (ret)
			break;

		ret = apply_one(&header, args);
		if (!ret) {
			applied++;
		} else {
			pr_err("sepolicy batch: cmd %u/%u failed: %d\n", header.cmd, header.subcmd,
			       ret);
			if (!first_error)
				first_error = ret;
			ret = 0;
		}
	}
	sepolicy_batch_end();

	kvfree(payload);
	if (ret)
		return ret;
	if (!applied && first_error)
		return first_error;
	return applied;
}

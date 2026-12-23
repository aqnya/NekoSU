// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Kernel-side path and file helpers shared by the ncore bootstrap, /data/app
 * scanner, and shutdown verifier.
 */
#include "klog.h"
#include "guards.h"
#include "ncore/file_ops.h"
#include <linux/module.h>
#include <linux/fs.h>
#include <linux/uaccess.h>
#include <linux/slab.h>
#include <linux/string.h>
#include <linux/namei.h>
#include <linux/dcache.h>
#include <linux/mount.h>
#include <linux/path.h>
#include <linux/kernel.h>
#include <linux/mm.h>
#include <linux/sched.h>
#include <linux/wait.h>
#include <linux/delay.h>
#include <linux/jiffies.h>
#include <linux/atomic.h>
#include <linux/fsnotify_backend.h>
#include <linux/task_work.h>
#include <linux/cred.h>
#include <linux/capability.h>
#include <linux/workqueue.h>
#include <linux/uidgid.h>
#include <linux/limits.h>
#include <asm/ptrace.h>
#include <asm/unistd.h>
#include "hook/handle.h"
#include "hook/syscall.h"
#include "lib/spawn/spawn.h"
#include "lib/symbol/symbol_compat.h"

/* ---- file helpers (run with the borrowed nksu creds, see below) ---- */

/* mkdir one leaf whose parent already exists. */
static int kdir_mkdir(const char *path, umode_t mode)
{
	char parent[256];
	const char *slash;
	struct path p;
	struct inode *dir;
	struct dentry *dentry;
	size_t len;
	int err;

	slash = strrchr(path, '/');
	if (!slash || slash == path)
		return -EINVAL;

	len = (size_t)(slash - path);
	if (len >= sizeof(parent))
		return -ENAMETOOLONG;
	memcpy(parent, path, len);
	parent[len] = '\0';

	err = kern_path(parent, LOOKUP_DIRECTORY | LOOKUP_FOLLOW, &p);
	if (err)
		return err;

	ret = mnt_want_write(p.mnt);
	if (ret) {
		path_put(&p);
		return ret;
	}

	dir = d_inode(p.dentry);
	inode_lock_nested(dir, I_MUTEX_PARENT);
	dentry = lookup_one_len(slash + 1, p.dentry, (int)strlen(slash + 1));
	if (IS_ERR(dentry)) {
		err = PTR_ERR(dentry);
	} else {
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0)
		err = vfs_mkdir(mnt_idmap(p.mnt), dir, dentry, mode);
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(5, 12, 0)
		err = vfs_mkdir(mnt_user_ns(p.mnt), dir, dentry, mode);
#else
		err = vfs_mkdir(dir, dentry, mode);
#endif
		if (err == -EEXIST)
			err = 0;
		dput(dentry);
	}
	inode_unlock(dir);
	mnt_drop_write(p.mnt);
	path_put(&p);
	return err;
}

static int kdir_mkdir_p(const char *dir)
{
	char tmp[256];
	size_t n = strlen(dir);
	int err = 0;

	if (n == 0 || n >= sizeof(tmp))
		return -EINVAL;
	memcpy(tmp, dir, n + 1);

	for (char *q = tmp + 1;; q++) {
		if (*q == '/' || *q == '\0') {
			char saved = *q;

			*q = '\0';
			if (!nksu_kfile_exists(tmp)) {
				int e = kdir_mkdir(tmp, 0700);

				if (e && !err)
					err = e;
			}
			*q = saved;
			if (saved == '\0')
				break;
		}
	}
	return err;
}

int nksu_kpath_mkdir_p(const char *dir)
{
	return kdir_mkdir_p(dir);
}

bool nksu_kfile_exists(const char *path)
{
	struct file *f __free(nksu_filp) = filp_open(path, O_RDONLY, 0);

	return !IS_ERR(f);
}


static int kfile_chmod(struct file *file, umode_t mode)
{
	struct inode *inode = file_inode(file);
	struct iattr attr = {
		.ia_valid = ATTR_MODE | ATTR_CTIME,
		.ia_mode = (mode & S_IALLUGO) | (inode->i_mode & ~S_IALLUGO),
	};
	int err;

	err = mnt_want_write_file(file);
	if (err)
		return err;

	inode_lock(inode);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0)
	err = notify_change(mnt_idmap(file->f_path.mnt), file->f_path.dentry, &attr, NULL);
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(5, 12, 0)
	err = notify_change(mnt_user_ns(file->f_path.mnt), file->f_path.dentry, &attr, NULL);
#else
	err = notify_change(file->f_path.dentry, &attr, NULL);
#endif
	inode_unlock(inode);
	mnt_drop_write_file(file);
	return err;
}

/*
 * Copy the already-open, already-verified image @in to @dst.  Copying from the
 * verified file keeps the image the signature covered: reopening @src would
 * leave a window in which the path could be replaced with an unverified one.
 */
int nksu_kfile_copy(struct file *in, const char *src, const char *dst)
{
	loff_t ipos = 0, opos = 0;
	loff_t src_size, dst_size;
	ssize_t off;
	int err = 0;

	char *buf __free(nksu_kfree) = kmalloc(PAGE_SIZE, GFP_KERNEL);
	if (!buf)
		return -ENOMEM;

	struct file *out __free(nksu_filp) = filp_open(dst, O_WRONLY | O_CREAT | O_TRUNC, 0755);
	if (IS_ERR(out))
		return PTR_ERR(out);

	for (;;) {
		ssize_t r = nksu_kread(in, buf, PAGE_SIZE, &ipos);

		if (r < 0) {
			err = (int)r;
			break;
		}
		if (r == 0)
			break;

		off = 0;
		while (off < r) {
			ssize_t w = nksu_kwrite(out, buf + off, (size_t)(r - off), &opos);

			if (w <= 0) {
				err = w ? (int)w : -EIO;
				break;
			}
			off += w;
		}
		if (err)
			break;
	}

	if (!err) {
		src_size = i_size_read(file_inode(in));
		dst_size = i_size_read(file_inode(out));
		if (src_size <= 0 || opos != src_size || dst_size != src_size)
			err = -EIO;
	}

	if (!err)
		err = kfile_chmod(out, 0755);

	if (err)
		pr_err("copy %s -> %s failed: %d\n", src, dst, err);
	if (err)
		nksu_kfile_remove(out);

	return err;
}

/* A failed copy must not leave a truncated file that the next boot trusts. */
int nksu_kfile_remove(struct file *file)
{
	struct dentry *dentry, *parent;
	struct inode *dir;
	int ret;

	if (!file || !file->f_path.dentry)
		return -EINVAL;

	dentry = file->f_path.dentry;

	/*
	 * Hold our own reference across the unlink, like an unlink(2) lookup
	 * does.  Otherwise an open file is often the dentry's only user, and
	 * d_delete() clears its inode; the file's later __fput() then runs
	 * fsnotify_close() on a negative dentry and dereferences NULL.  With
	 * the extra reference the inode survives until the file is closed and
	 * dput() of the last reference tears both down in order.
	 */
	dget(dentry);

	parent = dget_parent(dentry);
	dir = d_inode(parent);
	if (!dir) {
		dput(parent);
		dput(dentry);
		return -EINVAL;
	}

	ret = mnt_want_write_file(file);
	if (ret) {
		dput(parent);
		dput(dentry);
		return ret;
	}

	inode_lock_nested(dir, I_MUTEX_PARENT);
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 3, 0)
	ret = vfs_unlink(mnt_idmap(file->f_path.mnt), dir, dentry, NULL);
#elif LINUX_VERSION_CODE >= KERNEL_VERSION(5, 12, 0)
	ret = vfs_unlink(mnt_user_ns(file->f_path.mnt), dir, dentry, NULL);
#else
	ret = vfs_unlink(dir, dentry, NULL);
#endif
	inode_unlock(dir);
	mnt_drop_write_file(file);
	dput(parent);
	dput(dentry);

	if (ret && ret != -ENOENT)
		pr_warn("cannot remove %s: %d\n", dentry->d_name.name, ret);

	return ret;
}

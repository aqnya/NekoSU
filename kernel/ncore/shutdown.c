// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Shutdown-time verification of /data/adb/ncore.  Hooks umount2 so an image
 * whose signature no longer matches is removed and flushed before /data is
 * unmounted at shutdown.
 */
#include "klog.h"
#include "guards.h"
#include "ncore/file_ops.h"
#include "ncore/paths.h"
#include "ncore/shutdown.h"
#include "ncore/signature.h"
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
#include "selinux/selinux.h"
#include "hook/handle.h"
#include "hook/syscall.h"
#include "lib/spawn/spawn.h"
#include "lib/symbol/symbol_compat.h"

/*
 * Close @file without deferring the final __fput to task_work.  The umount2
 * hook returns to the original syscall right after the check, and a pending
 * task_work fput would leave the file open and the mount busy.  Only 6.6+
 * allows __fput_sync() from a non-kthread caller; see the fallback below.
 */
static void ncore_fput_sync(struct file *file)
{
#if LINUX_VERSION_CODE >= KERNEL_VERSION(6, 6, 0)
	__fput_sync(file);
#else
	/*
	 * Up to 6.5 __fput_sync() asserts that the caller is a kernel thread,
	 * and this runs in the umount2(2) caller.  fput() defers the close to
	 * task_work, so the first umount2 attempt sees the mount busy and
	 * returns -EBUSY; the image is already unlinked and flushed and init
	 * retries the unmount.
	 */
	fput(file);
#endif
}

/*
 * Verify /data/adb/ncore and remove it when the signature no longer matches.
 * Runs with the borrowed nksu creds so the caller's domain is irrelevant.
 * The verification and the removal use the same opened file, so a path swap
 * cannot change what gets deleted.
 */
static void ncore_check_and_remove(const char *trigger)
{
	struct super_block *sb;
	const struct cred *old;
	struct file *file;
	int err, ret;

	old = nksu_borrow_creds_begin();
	if (!old) {
		pr_err("cannot borrow credentials for the ncore %s check\n", trigger);
		return;
	}

	file = filp_open(NKSU_DAEMON_BOOT_PATH, O_RDONLY, 0);
	if (IS_ERR(file)) {
		ret = PTR_ERR(file);
		if (ret == -ENOENT)
			pr_info("%s is absent at %s\n", NKSU_DAEMON_BOOT_PATH, trigger);
		else
			pr_err("cannot open %s at %s: %d\n", NKSU_DAEMON_BOOT_PATH, trigger, ret);
		goto out;
	}

	ret = nksu_ncore_verify_file(file, trigger);
	if (!ret) {
		pr_info("ncore signature verified at %s\n", trigger);
		goto out_fput;
	}

	pr_err("ncore signature verification failed at %s: %d, removing %s\n", trigger, ret,
	       NKSU_DAEMON_BOOT_PATH);

	/* Only destroy the image for a definite signature/shape rejection. */
	if (ret != -EKEYREJECTED && ret != -EINVAL) {
		pr_err("keeping %s after non-signature verification error\n",
		       NKSU_DAEMON_BOOT_PATH);
		goto out_fput;
	}

	sb = file_inode(file)->i_sb;
	err = nksu_kfile_remove(file);
	if (err && err != -ENOENT)
		pr_err("cannot remove the unverified ncore: %d\n", err);

	/*
	 * The removal must reach the disk before the caller tears the filesystem
	 * down: this hook runs just before umount2 proceeds, after init's last
	 * sync().  sync_filesystem() is the single-superblock equivalent of
	 * syncfs(2) and requires s_umount for read.
	 */
	down_read(&sb->s_umount);
	err = sync_filesystem(sb);
	up_read(&sb->s_umount);

	if (err)
		pr_err("cannot flush the ncore removal to disk: %d\n", err);
	else
		pr_info("removed unverified ncore at %s\n", trigger);

out_fput:
	ncore_fput_sync(file);
out:
	nksu_borrow_creds_end(old);
}

/*
 * Android init unmounts /data before it calls reboot(2); a reboot notifier
 * would run after the image is unreachable.  Intercept umount2 while the
 * filesystem is still mounted.  Only the /data mount itself qualifies: the
 * target must resolve to the same mount and its root dentry, so an unmount of
 * a path below it (or of an emulated volume / bind mount) is left alone.
 */
static bool ncore_umount_targets_data(const char __user *upath)
{
	struct path target, data;
	char *path;
	long len;
	int ret;
	bool same;

	if (!upath)
		return false;

	/* PATH_MAX on the heap: the caller is a syscall wrapper with a 2K frame. */
	path = kmalloc(PATH_MAX, GFP_KERNEL);
	if (!path)
		return false;

	len = strncpy_from_user(path, upath, PATH_MAX);
	if (len <= 0 || len >= PATH_MAX) {
		kfree(path);
		return false;
	}

	ret = kern_path(path, LOOKUP_FOLLOW, &target);
	kfree(path);
	if (ret)
		return false;

	ret = kern_path("/data", LOOKUP_FOLLOW, &data);
	if (ret) {
		path_put(&target);
		return false;
	}

	same = target.mnt == data.mnt && target.dentry == data.dentry;
	path_put(&data);
	path_put(&target);
	return same;
}

#ifdef CONFIG_ARCH_HAS_SYSCALL_WRAPPER
static syscall_fn_t nksu_orig_umount2_sys;

static long nksu_sys_umount2(const struct pt_regs *regs)
{
	long ret;

	if (!try_module_get(THIS_MODULE))
		return -ENOSYS;

	if (capable(CAP_SYS_ADMIN) &&
	    ncore_umount_targets_data((const char __user *)regs->regs[0]))
		ncore_check_and_remove("umount");

	ret = nksu_orig_umount2_sys(regs);
	module_put(THIS_MODULE);
	return ret;
}
#else
static long (*nksu_orig_umount2_native)(const char __user *name, int flags);

static long nksu_sys_umount2_native(const char __user *name, int flags)
{
	long ret;

	if (!try_module_get(THIS_MODULE))
		return -ENOSYS;

	if (capable(CAP_SYS_ADMIN) && ncore_umount_targets_data(name))
		ncore_check_and_remove("umount");

	ret = nksu_orig_umount2_native(name, flags);
	module_put(THIS_MODULE);
	return ret;
}
#endif

static bool ncore_shutdown_registered;

int ncore_shutdown_init(void)
{
	int ret;

#ifdef CONFIG_ARCH_HAS_SYSCALL_WRAPPER
	ret = syscall_slot_hook(__NR_umount2, nksu_sys_umount2, &nksu_orig_umount2_sys,
				"nksu_umount2_check");
#else
	ret = syscall_slot_hook_native(__NR_umount2, (void *)nksu_sys_umount2_native,
				       (void **)&nksu_orig_umount2_native, "nksu_umount2_check");
#endif
	if (ret) {
		pr_err("cannot hook __NR_umount2: %d\n", ret);
		return ret;
	}

	ncore_shutdown_registered = true;
	pr_info("ncore signature check armed for the /data umount\n");
	return 0;
}

void ncore_shutdown_exit(void)
{
	if (!ncore_shutdown_registered)
		return;

	syscall_slot_unhook(__NR_umount2);
	ncore_shutdown_registered = false;
}

/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef NKSU_NCORE_FILE_OPS_H
#define NKSU_NCORE_FILE_OPS_H

#include <linux/fs.h>
#include <linux/types.h>

/*
 * File helpers for the ncore bootstrap.  Callers that touch /data must borrow
 * the nksu creds first; the helpers open paths through filp_open and the
 * symbol-compat wrappers.
 */
bool nksu_kfile_exists(const char *path);
int nksu_kfile_read_all(struct file *in, void **buf, size_t *len);
int nksu_kfile_write_buf(const void *buf, size_t len, const char *dst);
int nksu_kfile_remove(struct file *file);

/* mkdir -p for kernel-internal paths. */
int nksu_kpath_mkdir_p(const char *dir);

#endif /* NKSU_NCORE_FILE_OPS_H */

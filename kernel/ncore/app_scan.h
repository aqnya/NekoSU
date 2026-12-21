/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef NKSU_NCORE_APP_SCAN_H
#define NKSU_NCORE_APP_SCAN_H

/*
 * Find a signed libncore.so under /data/app and install it at @dst.
 *
 * Returns 0 when an image was installed, -ENOENT when nothing verified (the
 * manager has not been installed yet, which is normal on a fresh boot) and a
 * negative errno for a real failure.
 */
int nksu_app_install_ncore(const char *dst);

#endif /* NKSU_NCORE_APP_SCAN_H */

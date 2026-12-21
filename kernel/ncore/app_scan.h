/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef NKSU_NCORE_APP_SCAN_H
#define NKSU_NCORE_APP_SCAN_H

/*
 * Find a signed libncore.so/libsu.so pair under /data/app and install them at
 * @ncore_dst and @su_dst respectively.
 *
 * Returns 0 when both images were installed, -ENOENT when nothing verified
 * (the manager has not been installed yet, which is normal on a fresh boot)
 * and a negative errno for a real failure.
 */
int nksu_app_install_ncore(const char *ncore_dst, const char *su_dst);

#endif /* NKSU_NCORE_APP_SCAN_H */

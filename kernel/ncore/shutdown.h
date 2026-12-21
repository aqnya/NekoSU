/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef NKSU_NCORE_SHUTDOWN_H
#define NKSU_NCORE_SHUTDOWN_H

/* Verify /data/adb/ncore before /data is unmounted and remove it on failure. */
int ncore_shutdown_init(void);
void ncore_shutdown_exit(void);

#endif /* NKSU_NCORE_SHUTDOWN_H */

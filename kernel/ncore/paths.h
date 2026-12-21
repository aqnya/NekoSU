/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef NKSU_NCORE_PATHS_H
#define NKSU_NCORE_PATHS_H

/*
 * The signed ncore image lives where PackageManager extracts the APK's native
 * libraries (/data/app/<...>/lib/<abi>/libncore.so), and the boot-visible copy
 * init execs is /data/adb/ncore.  Neither the package name nor the directory
 * is trusted: only the signature appended to the image is.
 */
#define NKSU_APP_DIR "/data/app"
#define NKSU_APP_PATH_MAX 512
#define NKSU_NCORE_LIB_NAME "libncore.so"
#define NKSU_DAEMON_BOOT_PATH "/data/adb/ncore"
#define NKSU_DAEMON_BIN_DIR "/data/adb/nksu/bin"

#endif /* NKSU_NCORE_PATHS_H */

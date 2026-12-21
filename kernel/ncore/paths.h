/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef NKSU_NCORE_PATHS_H
#define NKSU_NCORE_PATHS_H

/*
 * The signed daemon and su images live where PackageManager extracts the APK's
 * native libraries (/data/app/<...>/lib/<abi>/libncore.so and libsu.so), and
 * the boot-visible copies are /data/adb/ncore and /data/adb/su.  Neither the
 * package name nor the directory is trusted: only the signature appended to
 * each image is.
 */
#define NKSU_APP_DIR "/data/app"
#define NKSU_APP_PATH_MAX 512
#define NKSU_NCORE_LIB_NAME "libncore.so"
#define NKSU_SU_LIB_NAME "libsu.so"
#define NKSU_DAEMON_BOOT_PATH "/data/adb/ncore"
#define NKSU_DAEMON_SU_PATH "/data/adb/su"
#define NKSU_DAEMON_BIN_DIR "/data/adb/nksu/bin"

#endif /* NKSU_NCORE_PATHS_H */

package me.aqnya.nekosu.data

import me.aqnya.nekosu.R

enum class RebootTarget(
    val reason: String,
    val labelRes: Int,
) {
    SYSTEM("", R.string.reboot_system),
    USERSPACE("userspace", R.string.reboot_userspace),
    SOFT_REBOOT("soft_reboot", R.string.reboot_soft),
    RECOVERY("recovery", R.string.reboot_recovery),
    BOOTLOADER("bootloader", R.string.reboot_bootloader),
    EDL("edl", R.string.reboot_edl),
}

private const val NCORE_PATH = "/data/adb/ncore"

private const val RESETPROP_PATH = "/data/adb/nksu/bin/resetprop"

object Reboot {
    fun targets(userspaceSupported: Boolean): List<RebootTarget> =
        buildList {
            add(RebootTarget.SYSTEM)
            if (userspaceSupported) add(RebootTarget.USERSPACE)
            add(RebootTarget.SOFT_REBOOT)
            add(RebootTarget.RECOVERY)
            add(RebootTarget.BOOTLOADER)
            add(RebootTarget.EDL)
        }

    fun shellCommand(target: RebootTarget): String {
        val args = if (target.reason.isEmpty()) "" else " ${target.reason}"
        val reboot = "/system/bin/svc power reboot$args || /system/bin/reboot$args"
        return when (target) {
            RebootTarget.SOFT_REBOOT -> softRebootCommand()
            RebootTarget.RECOVERY -> "/system/bin/input keyevent 26; $reboot"
            else -> reboot
        }
    }

    private fun softRebootCommand(): String =
        "if [ ! -x $NCORE_PATH ]; then echo 'ncore not found' >&2; exit 1; fi; " +
            "sh -c '" +
            "rp=$RESETPROP_PATH; " +
            "[ -x \"\$rp\" ] || rp=setprop; " +
            "\"\$rp\" sys.boot_completed 0; " +
            "\"\$rp\" crashrecovery.rescue_boot_count 0; " +
            "stop; " +
            "sleep 2; " +
            "$NCORE_PATH post-fs-data; " +
            "start; " +
            "$NCORE_PATH services" +
            "' >/dev/null 2>&1 </dev/null &"

    suspend fun perform(target: RebootTarget) {
        RootShell.exec(shellCommand(target))
    }
}

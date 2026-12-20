// SPDX-License-Identifier: AGPL-3.0-only
package com.kilokoi.fodafterface

/**
 * Minimal root command runner. The restart is a best-effort action: a failure (no root,
 * su denied, process not running) is reported to the caller instead of thrown.
 */
object RootShell {

    /** Run a command through `su -c`. Returns true only when su exists and exits 0. */
    fun su(command: String): Boolean = try {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
        p.waitFor() == 0
    } catch (_: Throwable) {
        false
    }

    /** Restart SystemUI by killing its process; Android then starts it again. */
    fun restartSystemUi(): Boolean = su("kill \$(pidof com.android.systemui)")
}

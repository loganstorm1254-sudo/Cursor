package com.s23debug.menu

import android.content.Context
import android.os.PowerManager

object PowerActions {
    data class Outcome(val ok: Boolean, val detail: String, val needsRoot: Boolean)

    fun run(context: Context, op: PowerOp): Outcome {
        if (Shell.hasRoot()) {
            val result = Shell.run(op.command, asRoot = true, timeoutMs = 8000)
            if (result.timedOut) {
                return Outcome(
                    ok = false,
                    detail = "Root request timed out. Allow S23 Debug in Magisk or KernelSU, then try again.",
                    needsRoot = false,
                )
            }
            if (result.code == 0) return Outcome(true, "Sent.", needsRoot = false)
            val err = result.err.ifBlank { result.out }.trim()
            if (err.isBlank() && op != PowerOp.SYSTEMUI) return Outcome(true, "Sent.", needsRoot = false)
            return Outcome(false, err.ifBlank { "Root command failed (${result.code})." }, needsRoot = false)
        }
        if (op.tryPowerManager && tryPowerManager(context, op.rebootReason)) {
            return Outcome(true, "Sent.", needsRoot = false)
        }
        return Outcome(
            ok = false,
            detail = "This action needs root (Magisk or KernelSU), or a system install with the reboot permission.",
            needsRoot = true,
        )
    }

    private fun tryPowerManager(context: Context, reason: String?): Boolean {
        return try {
            val power = context.getSystemService(PowerManager::class.java) ?: return false
            power.reboot(reason)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}

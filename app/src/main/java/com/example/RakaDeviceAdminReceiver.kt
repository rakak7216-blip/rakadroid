package com.example

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class RakaDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lockUntil = maxOf(
                prefs.getLong(KEY_STRICT_LOCK_UNTIL, 0L),
                now + LOCK_DURATION_MS,
            )
            prefs.edit()
                .putLong(KEY_ADMIN_LOCK_START_MS, prefs.getLong(KEY_ADMIN_LOCK_START_MS, now).let { if (it > 0L) it else now })
                .putLong(KEY_STRICT_LOCK_UNTIL, lockUntil)
                .apply()
            Toast.makeText(
                context,
                "RakaDroid Strict Anti-Uninstall Lock Enabled",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()

            val lockStart = prefs.getLong(KEY_ADMIN_LOCK_START_MS, 0L)
            val adminRemaining = if (lockStart > 0L) {
                (LOCK_DURATION_MS - (now - lockStart)).coerceAtLeast(0L)
            } else {
                0L
            }

            val challengeDays = prefs.getInt(KEY_CHALLENGE_DAYS, 0)
            val challengeStart = prefs.getLong(KEY_CHALLENGE_START_MS, 0L)
            val challengeRemaining = if (challengeDays > 0 && challengeStart > 0L) {
                ((challengeDays * LOCK_DURATION_MS) - (now - challengeStart)).coerceAtLeast(0L)
            } else {
                0L
            }

            val strictLockUntil = prefs.getLong(KEY_STRICT_LOCK_UNTIL, 0L)
            val strictUntilRemaining = if (strictLockUntil > now) {
                strictLockUntil - now
            } else {
                0L
            }

            val maxRemaining = maxOf(adminRemaining, challengeRemaining, strictUntilRemaining)
            if (maxRemaining > 0L) {
                val days = maxRemaining / LOCK_DURATION_MS
                val hours = (maxRemaining % LOCK_DURATION_MS) / 3_600_000L
                val mins = (maxRemaining % 3_600_000L) / 60_000L
                val secs = (maxRemaining % 60_000L) / 1_000L
                if (days > 0L) {
                    String.format(
                        "Strict Mode Active: Locked until streak ends (%dd %02d:%02d:%02d remaining).",
                        days,
                        hours,
                        mins,
                        secs,
                    )
                } else {
                    String.format(
                        "Strict Mode Active: Locked until timer/streak ends (%02d:%02d:%02d remaining).",
                        hours,
                        mins,
                        secs,
                    )
                }
            } else {
                "Strict lock expired. You may deactivate Device Admin now."
            }
        }.getOrDefault("RakaDroid Strict Mode active.")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .remove(KEY_ADMIN_LOCK_START_MS)
                .remove(KEY_STRICT_LOCK_UNTIL)
                .apply()
            Toast.makeText(
                context,
                "RakaDroid Uninstall Protection Deactivated",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    companion object {
        const val PREFS_NAME = "rakadroid_prefs"
        const val KEY_ADMIN_LOCK_START_MS = "admin_lock_start_ms"
        const val KEY_CHALLENGE_DAYS = "strict_challenge_days"
        const val KEY_CHALLENGE_START_MS = "strict_challenge_start_ms"
        const val KEY_STRICT_LOCK_UNTIL = "strict_lock_until"
        const val LOCK_DURATION_MS = 86_400_000L // 24 hours
    }
}

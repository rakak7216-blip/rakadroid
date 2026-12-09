package com.example.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.NightShieldReceiver
import java.util.Calendar

object NightShieldScheduler {

    const val ACTION_NIGHT_SHIELD_START = "com.example.action.NIGHT_SHIELD_START"
    const val ACTION_NIGHT_SHIELD_END = "com.example.action.NIGHT_SHIELD_END"

    private const val REQ_CODE_NIGHT_START = 2300
    private const val REQ_CODE_NIGHT_END = 600

    fun isWithinNightWindowNow(): Boolean {
        return runCatching {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            hour >= 23 || hour < 6
        }.getOrDefault(false)
    }

    fun scheduleDailyAlarms(context: Context) {
        runCatching {
            val appCtx = context.applicationContext
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

            val startIntent = Intent(appCtx, NightShieldReceiver::class.java).apply {
                action = ACTION_NIGHT_SHIELD_START
            }
            val startPending = PendingIntent.getBroadcast(
                appCtx,
                REQ_CODE_NIGHT_START,
                startIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val startTriggerMs = nextTriggerTimeMillis(hourOfDay = 23, minute = 0)
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, startTriggerMs, startPending)

            val endIntent = Intent(appCtx, NightShieldReceiver::class.java).apply {
                action = ACTION_NIGHT_SHIELD_END
            }
            val endPending = PendingIntent.getBroadcast(
                appCtx,
                REQ_CODE_NIGHT_END,
                endIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val endTriggerMs = nextTriggerTimeMillis(hourOfDay = 6, minute = 0)
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endTriggerMs, endPending)
        }
    }

    fun cancelDailyAlarms(context: Context) {
        runCatching {
            val appCtx = context.applicationContext
            val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

            val startIntent = Intent(appCtx, NightShieldReceiver::class.java).apply {
                action = ACTION_NIGHT_SHIELD_START
            }
            val startPending = PendingIntent.getBroadcast(
                appCtx,
                REQ_CODE_NIGHT_START,
                startIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (startPending != null) {
                alarmManager.cancel(startPending)
            }

            val endIntent = Intent(appCtx, NightShieldReceiver::class.java).apply {
                action = ACTION_NIGHT_SHIELD_END
            }
            val endPending = PendingIntent.getBroadcast(
                appCtx,
                REQ_CODE_NIGHT_END,
                endIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (endPending != null) {
                alarmManager.cancel(endPending)
            }
        }
    }

    private fun nextTriggerTimeMillis(hourOfDay: Int, minute: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return target.timeInMillis
    }
}

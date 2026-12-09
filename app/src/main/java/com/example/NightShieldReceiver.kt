package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.FocusShieldRepository
import com.example.data.NightShieldScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NightShieldReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appCtx = context.applicationContext
                val prefs = appCtx.getSharedPreferences(
                    RakaDeviceAdminReceiver.PREFS_NAME,
                    Context.MODE_PRIVATE,
                )
                val repo = FocusShieldRepository(appCtx)

                when (action) {
                    NightShieldScheduler.ACTION_NIGHT_SHIELD_START -> {
                        val nightEnabled = prefs.getBoolean(
                            FocusShieldRepository.KEY_NIGHT_SHIELD_SCHEDULE,
                            false,
                        )
                        if (nightEnabled) {
                            prefs.edit()
                                .putBoolean(FocusShieldRepository.KEY_SHORTS_BLOCKER, true)
                                .putBoolean(FocusShieldRepository.KEY_ADULT_BLOCKER, true)
                                .apply()
                            val isRooted = prefs.getBoolean("persisted_is_rooted", false)
                            if (isRooted) {
                                repo.applyFamilyDnsWithRoot()
                                repo.applyHostsBlockerWithRoot(
                                    enableAdultDomains = true,
                                    enableShortFormDomains = true,
                                )
                            }
                            FocusGuardService.start(appCtx)
                            NightShieldScheduler.scheduleDailyAlarms(appCtx)
                        }
                    }

                    NightShieldScheduler.ACTION_NIGHT_SHIELD_END -> {
                        val nightEnabled = prefs.getBoolean(
                            FocusShieldRepository.KEY_NIGHT_SHIELD_SCHEDULE,
                            false,
                        )
                        if (nightEnabled) {
                            NightShieldScheduler.scheduleDailyAlarms(appCtx)
                        }
                    }

                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        val state = repo.loadState()
                        if (state.nightShieldScheduleEnabled) {
                            NightShieldScheduler.scheduleDailyAlarms(appCtx)
                            if (NightShieldScheduler.isWithinNightWindowNow()) {
                                prefs.edit()
                                    .putBoolean(FocusShieldRepository.KEY_SHORTS_BLOCKER, true)
                                    .putBoolean(FocusShieldRepository.KEY_ADULT_BLOCKER, true)
                                    .apply()
                            }
                        }
                        val shouldStartService = state.isDeviceAdminActive ||
                            state.challengeRemainingMs > 0L ||
                            state.focusSessionEndMs > System.currentTimeMillis() ||
                            state.socialLimiterEnabled ||
                            (state.nightShieldScheduleEnabled && NightShieldScheduler.isWithinNightWindowNow())
                        if (shouldStartService) {
                            FocusGuardService.start(appCtx)
                        }
                    }
                }
            } catch (_: Throwable) {
                // Keep receiver resilient against background restrictions
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }
}

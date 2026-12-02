package com.example.pomodorotimer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log

class PomodoroAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val scheduledTarget = intent.getLongExtra(EXTRA_TARGET_TIME, INVALID_TARGET_TIME)

        if (scheduledTarget == INVALID_TARGET_TIME) {
            Log.w(LOG_TAG, "Ignoring alarm without targetTime")
            return
        }

        val delayMillis = SystemClock.elapsedRealtime() - scheduledTarget
        Log.d(
            LOG_TAG,
            "Alarm received: target=$scheduledTarget, delay=${delayMillis}ms"
        )

        val scheduledSessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1L)

        val serviceIntent = Intent(context, PomodoroService::class.java).apply {
            action = PomodoroService.ACTION_ALARM
            putExtra(EXTRA_TARGET_TIME, scheduledTarget)
            putExtra(EXTRA_SESSION_ID, scheduledSessionId)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
    }

    private companion object {
        const val EXTRA_TARGET_TIME = "targetTime"
        const val INVALID_TARGET_TIME = -1L
        const val LOG_TAG = "PomodoroAlarm"
        const val EXTRA_SESSION_ID = "sessionId"
    }
}
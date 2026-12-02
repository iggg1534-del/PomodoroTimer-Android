package com.example.pomodorotimer

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.MediaPlayer
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

class PomodoroService : Service() {

    companion object {
        const val ACTION_START = "com.example.pomodorotimer.START"
        const val ACTION_PAUSE = "com.example.pomodorotimer.PAUSE"
        const val ACTION_RESUME = "com.example.pomodorotimer.RESUME"
        const val ACTION_RESET = "com.example.pomodorotimer.RESET"
        const val ACTION_ALARM = "com.example.pomodorotimer.ACTION_ALARM"
        const val ACTION_RESTORE = "com.example.pomodorotimer.RESTORE"

        private const val NOTIFICATION_CHANNEL_ID = "pomodoro"
        private const val NOTIFICATION_ID = 1
        private const val OPEN_APP_REQUEST_CODE = 100
        private const val TIMER_ACTION_REQUEST_CODE = 101
        private const val ALARM_REQUEST_CODE = 0
        private const val ALARM_LOG_TAG = "PomodoroAlarm"

        private const val DEFAULT_WORK_DURATION = 25 * 60
        private const val DEFAULT_SHORT_BREAK_DURATION = 5 * 60
        private const val DEFAULT_LONG_BREAK_DURATION = 15 * 60
        private const val DEFAULT_LONG_BREAK_AFTER_SETS = 4
    }

    private var timerJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val alarmStopHandler = Handler(Looper.getMainLooper())
    private val alarmStopRunnable = Runnable { stopAlarmPlayback() }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var workDuration = DEFAULT_WORK_DURATION
    private var shortBreakDuration = DEFAULT_SHORT_BREAK_DURATION
    private var longBreakDuration = DEFAULT_LONG_BREAK_DURATION
    private var longBreakAfterSets = DEFAULT_LONG_BREAK_AFTER_SETS

    private var targetTime = 0L
    private var sessionId = 0L

    private fun scheduleNextAlarm() {
        val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager

        val intent =
            Intent(this, PomodoroAlarmReceiver::class.java).apply {
                putExtra("targetTime", targetTime)
                putExtra("sessionId", sessionId)
            }

        val pendingIntent =
            PendingIntent.getBroadcast(
                this,
                ALARM_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
            )

        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWallClock = System.currentTimeMillis()

        val alarmTimeMillis =
            nowWallClock + (targetTime - nowElapsed)

        Log.d(
            ALARM_LOG_TAG,
            "scheduleNextAlarm: now=$nowElapsed, " +
                    "target=$targetTime, " +
                    "diff=${targetTime - nowElapsed}"
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {

            if (alarmManager.canScheduleExactAlarms()) {
                val alarmClockInfo =
                    AlarmManager.AlarmClockInfo(
                        alarmTimeMillis,
                        pendingIntent
                    )

                alarmManager.setAlarmClock(
                    alarmClockInfo,
                    pendingIntent
                )

                Log.d(
                    ALARM_LOG_TAG,
                    "Exact alarm set: target=$targetTime"
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    targetTime,
                    pendingIntent
                )

                Log.w(
                    ALARM_LOG_TAG,
                    "Exact alarm permission denied; inexact fallback set: target=$targetTime"
                )
            }

        } else {

            val alarmClockInfo =
                AlarmManager.AlarmClockInfo(
                    alarmTimeMillis,
                    pendingIntent
                )

            alarmManager.setAlarmClock(
                alarmClockInfo,
                pendingIntent
            )

            Log.d(
                ALARM_LOG_TAG,
                "ALARM SET: target=$targetTime"
            )
        }
    }

    private fun cancelNextAlarm() {
        val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager

        val intent =
            Intent(this, PomodoroAlarmReceiver::class.java)

        val pendingIntent =
            PendingIntent.getBroadcast(
                this,
                ALARM_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
            )

        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    override fun onCreate() {
        super.onCreate()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "Pomodoro Timer",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        when (intent?.action) {

            ACTION_START -> {
                updateTimerDurations(intent)
                startTimer()

            }

            ACTION_PAUSE -> {
                pauseTimer()
            }

            ACTION_RESUME -> {
                resumeTimer()
            }

            ACTION_RESET -> {
                updateTimerDurations(intent)
                resetTimer()
            }

            ACTION_ALARM -> {
                startForegroundServiceNotification()
                val scheduledTarget = intent.getLongExtra("targetTime", -1L)
                val scheduledSessionId = intent.getLongExtra("sessionId", -1L)

                serviceScope.launch {
                    if (!PomodoroState.isRunning.value) {
                        val saved = PomodoroStore.session(applicationContext).first()
                        if (
                            saved != null &&
                            saved.isRunning &&
                            saved.bootCount == currentBootCount()
                        ) {
                            applySavedSession(saved)
                            targetTime = saved.targetElapsedRealtime
                        }
                    }
                    handleAlarm(scheduledTarget, scheduledSessionId)
                }
            }

            ACTION_RESTORE -> {
                startForegroundServiceNotification()
                serviceScope.launch {
                    restoreSavedSession()
                }
            }
        }

        return START_STICKY
    }


    private fun updateTimerDurations(intent: Intent) {
        workDuration = intent.getIntExtra("workDuration", DEFAULT_WORK_DURATION)
        shortBreakDuration =
            intent.getIntExtra("shortBreakDuration", DEFAULT_SHORT_BREAK_DURATION)
        longBreakDuration =
            intent.getIntExtra("longBreakDuration", DEFAULT_LONG_BREAK_DURATION)
        longBreakAfterSets =
            intent.getIntExtra("longBreakAfterSets", DEFAULT_LONG_BREAK_AFTER_SETS)
    }

    private fun startTimer() {
        timerJob?.cancel()

        PomodoroState.setSeconds(workDuration)
        PomodoroState.setIsRunning(true)
        PomodoroState.setIsStarted(true)
        PomodoroState.setIsWorkTime(true)
        PomodoroState.setCompletedSets(0)
        PomodoroState.setIsLongBreak(false)

        targetTime =
            SystemClock.elapsedRealtime() + workDuration * 1000L

        sessionId = System.currentTimeMillis()
        persistSession()

        scheduleNextAlarm()

        startForegroundServiceNotification()

        startTimerJob()
    }

    private fun pauseTimer() {
        updateRemainingSeconds()

        PomodoroState.setIsRunning(false)

        timerJob?.cancel()
        timerJob = null

        cancelNextAlarm()

        persistSession()

        updateNotification()
    }

    private fun resumeTimer() {
        if (PomodoroState.isRunning.value) {
            return
        }

        targetTime =
            SystemClock.elapsedRealtime() +
                    PomodoroState.seconds.value * 1000L

        PomodoroState.setIsRunning(true)

        scheduleNextAlarm()

        persistSession()

        startTimerJob()

        updateNotification()
    }

    private fun resetTimer() {
        PomodoroState.setIsRunning(false)

        timerJob?.cancel()
        timerJob = null

        cancelNextAlarm()

        PomodoroState.setSeconds(workDuration)
        PomodoroState.setIsWorkTime(true)
        PomodoroState.setIsStarted(false)
        PomodoroState.setCompletedSets(0)
        PomodoroState.setIsLongBreak(false)

        targetTime = 0L

        serviceScope.launch {
            PomodoroStore.clearSession(applicationContext)
        }

        updateNotification()
    }

    private fun playAlarm() {
        stopAlarmPlayback()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val audioManager = getSystemService(AudioManager::class.java)

        if (audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            val player = MediaPlayer.create(
                this,
                R.raw.alarm_pomodoro,
                audioAttributes,
                0
            ) ?: return

            mediaPlayer = player
            player.setOnCompletionListener {
                if (mediaPlayer === it) {
                    alarmStopHandler.removeCallbacks(alarmStopRunnable)
                    mediaPlayer = null
                    it.release()
                }
            }
            player.isLooping = false
            player.start()
        } else {
            val deviceVibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            }

            vibrator = deviceVibrator

            // 500ms振動、500ms停止を3回。合計約2.5秒で終了する。
            val vibrationPattern = longArrayOf(0, 500, 500, 500, 500, 500)

            if (Build.VERSION.SDK_INT >= 33) {
                val effect = VibrationEffect.createWaveform(vibrationPattern, -1)
                deviceVibrator.vibrate(
                    effect,
                    VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createWaveform(vibrationPattern, -1)
                deviceVibrator.vibrate(effect, audioAttributes)
            } else {
                @Suppress("DEPRECATION")
                deviceVibrator.vibrate(vibrationPattern, -1)
            }
        }

        alarmStopHandler.postDelayed(alarmStopRunnable, 3_000L)
    }

    private fun stopAlarmPlayback() {
        alarmStopHandler.removeCallbacks(alarmStopRunnable)
        mediaPlayer?.release()
        mediaPlayer = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun handleAlarm(scheduledTarget: Long, scheduledSessionId: Long) {
        Log.d(
            ALARM_LOG_TAG,
            "handleAlarm: scheduledTarget=$scheduledTarget, " +
                    "currentTarget=$targetTime, " +
                    "isRunning=${PomodoroState.isRunning.value}"
        )

        if (
            !PomodoroState.isRunning.value ||
            scheduledTarget != targetTime ||
            scheduledSessionId != sessionId
        ) {
            Log.d(ALARM_LOG_TAG, "Ignoring stale alarm")
            if (!PomodoroState.isRunning.value && targetTime == 0L) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }

        finishCurrentMode()

        targetTime =
            SystemClock.elapsedRealtime() +
                    PomodoroState.seconds.value * 1000L

        scheduleNextAlarm()

        persistSession()

        updateNotification()
    }

    private fun startTimerJob() {
        timerJob?.cancel()

        timerJob = serviceScope.launch {
            var lastCheckpointSecond = -1

            while (PomodoroState.isRunning.value) {
                updateRemainingSeconds()
                updateNotification()

                val currentSecond = PomodoroState.seconds.value
                if (currentSecond % 10 == 0 && currentSecond != lastCheckpointSecond) {
                    persistSession()
                    lastCheckpointSecond = currentSecond
                }

                delay(200L)
            }
        }
    }

    private fun currentBootCount(): Int =
        Settings.Global.getInt(
            contentResolver,
            Settings.Global.BOOT_COUNT,
            0
        )

    private fun applySavedSession(saved: SavedPomodoroSession) {
        workDuration = saved.workDuration
        shortBreakDuration = saved.shortBreakDuration
        longBreakDuration = saved.longBreakDuration
        longBreakAfterSets = saved.longBreakAfterSets
        sessionId = saved.sessionId

        PomodoroState.setIsStarted(saved.isStarted)
        PomodoroState.setIsRunning(saved.isRunning)
        PomodoroState.setIsWorkTime(saved.isWorkTime)
        PomodoroState.setIsLongBreak(saved.isLongBreak)
        PomodoroState.setCompletedSets(saved.completedSets)
        PomodoroState.setSeconds(
            ((saved.remainingMillis + 999L) / 1000L).toInt()
        )
    }

    private suspend fun restoreSavedSession() {
        val saved = PomodoroStore.session(applicationContext).first()

        if (saved == null || !saved.isStarted) {
            val settings = PomodoroStore.settings(applicationContext).first()

            workDuration = settings.workDuration
            shortBreakDuration = settings.shortBreakDuration
            longBreakDuration = settings.longBreakDuration
            longBreakAfterSets = settings.longBreakAfterSets

            PomodoroState.setSeconds(settings.workDuration)
            PomodoroState.setIsRunning(false)
            PomodoroState.setIsStarted(false)
            PomodoroState.setIsWorkTime(true)
            PomodoroState.setIsLongBreak(false)

            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        applySavedSession(saved)

        if (!saved.isRunning) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            updateNotification()
            stopSelf()
            return
        }

        val now = SystemClock.elapsedRealtime()
        val rebooted = saved.bootCount != currentBootCount()
        val remaining = if (rebooted || saved.targetElapsedRealtime <= 0L) {
            saved.remainingMillis
        } else {
            saved.targetElapsedRealtime - now
        }

        PomodoroState.setIsRunning(true)
        startForegroundServiceNotification()

        if (remaining <= 0L) {
            targetTime = now
            finishCurrentMode()
            targetTime = SystemClock.elapsedRealtime() +
                    PomodoroState.seconds.value * 1000L
        } else if (rebooted || saved.targetElapsedRealtime <= 0L) {
            targetTime = now + remaining
        } else {
            targetTime = saved.targetElapsedRealtime
        }

        scheduleNextAlarm()
        persistSession()
        startTimerJob()
        updateNotification()
    }

    private fun persistSession() {
        val running = PomodoroState.isRunning.value
        val remainingMillis = if (running) {
            (targetTime - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        } else {
            PomodoroState.seconds.value * 1000L
        }

        val savedSession = SavedPomodoroSession(
            isStarted = PomodoroState.isStarted.value,
            isRunning = running,
            isWorkTime = PomodoroState.isWorkTime.value,
            isLongBreak = PomodoroState.isLongBreak.value,
            completedSets = PomodoroState.completedSets.value,
            remainingMillis = remainingMillis,
            targetElapsedRealtime = if (running) targetTime else 0L,
            targetWallClockMillis = if (running) {
                System.currentTimeMillis() + remainingMillis
            } else {
                0L
            },
            sessionId = sessionId,
            bootCount = Settings.Global.getInt(
                contentResolver,
                Settings.Global.BOOT_COUNT,
                0
            ),
            workDuration = workDuration,
            shortBreakDuration = shortBreakDuration,
            longBreakDuration = longBreakDuration,
            longBreakAfterSets = longBreakAfterSets
        )

        serviceScope.launch {
            PomodoroStore.saveSession(applicationContext, savedSession)
        }
    }

    private fun updateRemainingSeconds() {
        if (!PomodoroState.isRunning.value) {
            return
        }

        val remainingMillis =
            targetTime - SystemClock.elapsedRealtime()

        val remainingSeconds =
            if (remainingMillis > 0) {
                ((remainingMillis + 999L) / 1000L).toInt()
            } else {
                0
            }

        PomodoroState.setSeconds(remainingSeconds)
    }

    private fun finishCurrentMode() {
        Log.d(
            ALARM_LOG_TAG,
            "finishCurrentMode: isWork=${PomodoroState.isWorkTime.value}"
        )

        playAlarm()

        if (PomodoroState.isWorkTime.value) {

            PomodoroState.setCompletedSets(
                PomodoroState.completedSets.value + 1
            )

            if (PomodoroState.completedSets.value >= longBreakAfterSets) {
                PomodoroState.setIsLongBreak(true)
                PomodoroState.setSeconds(longBreakDuration)
            } else {
                PomodoroState.setIsLongBreak(false)
                PomodoroState.setSeconds(shortBreakDuration)
            }

            PomodoroState.setIsWorkTime(false)

        } else {

            if (PomodoroState.isLongBreak.value) {
                PomodoroState.setCompletedSets(0)
                PomodoroState.setIsLongBreak(false)
            }

            PomodoroState.setIsWorkTime(true)
            PomodoroState.setSeconds(workDuration)
        }
    }

    private fun startForegroundServiceNotification() {
        val notification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("Pomodoro Timer")
            .setContentText("Timer is running")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    private fun updateNotification() {
        val seconds = PomodoroState.seconds.value

        val minutes = seconds / 60
        val remainingSeconds = seconds % 60

        val timeText =
            String.format("%02d:%02d", minutes, remainingSeconds)

        val modeText =
            if (PomodoroState.isWorkTime.value) {
                "Work time"
            } else {
                "Break time"
            }

        // 通知をタップしたときにアプリを開く
        val openAppIntent =
            Intent(this, MainActivity::class.java)

        val openAppPendingIntent =
            PendingIntent.getActivity(
                this,
                OPEN_APP_REQUEST_CODE,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
            )

        // Pause / Resume ボタン
        val action =
            if (PomodoroState.isRunning.value) {
                ACTION_PAUSE
            } else {
                ACTION_RESUME
            }

        val actionText =
            if (PomodoroState.isRunning.value) {
                "Pause"
            } else {
                "Resume"
            }

        val actionIntent =
            Intent(this, PomodoroService::class.java).apply {
                setAction(action)
            }

        val actionPendingIntent =
            PendingIntent.getService(
                this,
                TIMER_ACTION_REQUEST_CODE,
                actionIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
            )

        val notification =
            NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
                .setContentTitle("$modeText $timeText")
                .setContentText("Pomodoro Timer")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(openAppPendingIntent)
                .setOngoing(true)
                .addAction(
                    android.R.drawable.ic_media_pause,
                    actionText,
                    actionPendingIntent
                )
                .build()

        val manager =
            getSystemService(NotificationManager::class.java)

        manager.notify(NOTIFICATION_ID, notification)
    }

    override fun onDestroy() {
        timerJob?.cancel()

        stopAlarmPlayback()

        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}
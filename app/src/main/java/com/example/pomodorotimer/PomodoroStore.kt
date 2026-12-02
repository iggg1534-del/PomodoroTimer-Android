package com.example.pomodorotimer

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.pomodoroDataStore by preferencesDataStore(name = "pomodoro_settings")

data class PomodoroSettings(
    val workDuration: Int = 25 * 60,
    val shortBreakDuration: Int = 5 * 60,
    val longBreakDuration: Int = 15 * 60,
    val longBreakAfterSets: Int = 4
)

data class SavedPomodoroSession(
    val isStarted: Boolean = false,
    val isRunning: Boolean = false,
    val isWorkTime: Boolean = true,
    val isLongBreak: Boolean = false,
    val completedSets: Int = 0,
    val remainingMillis: Long = 0L,
    val targetElapsedRealtime: Long = 0L,
    val targetWallClockMillis: Long = 0L,
    val sessionId: Long = 0L,
    val bootCount: Int = 0,
    val workDuration: Int = 25 * 60,
    val shortBreakDuration: Int = 5 * 60,
    val longBreakDuration: Int = 15 * 60,
    val longBreakAfterSets: Int = 4
)

private object PomodoroKeys {
    val workDuration = intPreferencesKey("work_duration")
    val shortBreakDuration = intPreferencesKey("short_break_duration")
    val longBreakDuration = intPreferencesKey("long_break_duration")
    val longBreakAfterSets = intPreferencesKey("long_break_after_sets")

    val hasSession = booleanPreferencesKey("has_session")
    val isStarted = booleanPreferencesKey("session_is_started")
    val isRunning = booleanPreferencesKey("session_is_running")
    val isWorkTime = booleanPreferencesKey("session_is_work_time")
    val isLongBreak = booleanPreferencesKey("session_is_long_break")
    val completedSets = intPreferencesKey("session_completed_sets")
    val remainingMillis = longPreferencesKey("session_remaining_millis")
    val targetElapsedRealtime = longPreferencesKey("session_target_elapsed")
    val targetWallClockMillis = longPreferencesKey("session_target_wall_clock")
    val sessionId = longPreferencesKey("session_id")
    val bootCount = intPreferencesKey("session_boot_count")
    val sessionWorkDuration = intPreferencesKey("session_work_duration")
    val sessionShortBreakDuration = intPreferencesKey("session_short_break_duration")
    val sessionLongBreakDuration = intPreferencesKey("session_long_break_duration")
    val sessionLongBreakAfterSets = intPreferencesKey("session_long_break_after_sets")
}

object PomodoroStore {
    private fun preferences(context: Context) =
        context.pomodoroDataStore.data.catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }

    fun settings(context: Context): Flow<PomodoroSettings> =
        preferences(context).map { values ->
            PomodoroSettings(
                workDuration = values[PomodoroKeys.workDuration] ?: 25 * 60,
                shortBreakDuration = values[PomodoroKeys.shortBreakDuration] ?: 5 * 60,
                longBreakDuration = values[PomodoroKeys.longBreakDuration] ?: 15 * 60,
                longBreakAfterSets = values[PomodoroKeys.longBreakAfterSets] ?: 4
            )
        }

    suspend fun saveSettings(context: Context, settings: PomodoroSettings) {
        context.pomodoroDataStore.edit { values ->
            values[PomodoroKeys.workDuration] = settings.workDuration
            values[PomodoroKeys.shortBreakDuration] = settings.shortBreakDuration
            values[PomodoroKeys.longBreakDuration] = settings.longBreakDuration
            values[PomodoroKeys.longBreakAfterSets] = settings.longBreakAfterSets
        }
    }

    fun session(context: Context): Flow<SavedPomodoroSession?> =
        preferences(context).map { values ->
            if (values[PomodoroKeys.hasSession] != true) {
                null
            } else {
                SavedPomodoroSession(
                    isStarted = values[PomodoroKeys.isStarted] ?: false,
                    isRunning = values[PomodoroKeys.isRunning] ?: false,
                    isWorkTime = values[PomodoroKeys.isWorkTime] ?: true,
                    isLongBreak = values[PomodoroKeys.isLongBreak] ?: false,
                    completedSets = values[PomodoroKeys.completedSets] ?: 0,
                    remainingMillis = values[PomodoroKeys.remainingMillis] ?: 0L,
                    targetElapsedRealtime = values[PomodoroKeys.targetElapsedRealtime] ?: 0L,
                    targetWallClockMillis = values[PomodoroKeys.targetWallClockMillis] ?: 0L,
                    sessionId = values[PomodoroKeys.sessionId] ?: 0L,
                    bootCount = values[PomodoroKeys.bootCount] ?: 0,
                    workDuration = values[PomodoroKeys.sessionWorkDuration] ?: 25 * 60,
                    shortBreakDuration = values[PomodoroKeys.sessionShortBreakDuration] ?: 5 * 60,
                    longBreakDuration = values[PomodoroKeys.sessionLongBreakDuration] ?: 15 * 60,
                    longBreakAfterSets = values[PomodoroKeys.sessionLongBreakAfterSets] ?: 4
                )
            }
        }

    suspend fun saveSession(context: Context, session: SavedPomodoroSession) {
        context.pomodoroDataStore.edit { values ->
            values[PomodoroKeys.hasSession] = true
            values[PomodoroKeys.isStarted] = session.isStarted
            values[PomodoroKeys.isRunning] = session.isRunning
            values[PomodoroKeys.isWorkTime] = session.isWorkTime
            values[PomodoroKeys.isLongBreak] = session.isLongBreak
            values[PomodoroKeys.completedSets] = session.completedSets
            values[PomodoroKeys.remainingMillis] = session.remainingMillis
            values[PomodoroKeys.targetElapsedRealtime] = session.targetElapsedRealtime
            values[PomodoroKeys.targetWallClockMillis] = session.targetWallClockMillis
            values[PomodoroKeys.sessionId] = session.sessionId
            values[PomodoroKeys.bootCount] = session.bootCount
            values[PomodoroKeys.sessionWorkDuration] = session.workDuration
            values[PomodoroKeys.sessionShortBreakDuration] = session.shortBreakDuration
            values[PomodoroKeys.sessionLongBreakDuration] = session.longBreakDuration
            values[PomodoroKeys.sessionLongBreakAfterSets] = session.longBreakAfterSets
        }
    }

    suspend fun clearSession(context: Context) {
        context.pomodoroDataStore.edit { values ->
            values[PomodoroKeys.hasSession] = false
        }
    }
}
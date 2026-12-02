package com.example.pomodorotimer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object PomodoroState {
    private val _seconds = MutableStateFlow(25 * 60)
    val seconds: StateFlow<Int> = _seconds.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _isStarted = MutableStateFlow(false)
    val isStarted: StateFlow<Boolean> = _isStarted.asStateFlow()

    private val _isWorkTime = MutableStateFlow(true)
    val isWorkTime: StateFlow<Boolean> = _isWorkTime.asStateFlow()

    private val _completedSets = MutableStateFlow(0)
    val completedSets: StateFlow<Int> = _completedSets.asStateFlow()

    private val _isLongBreak = MutableStateFlow(false)
    val isLongBreak: StateFlow<Boolean> = _isLongBreak.asStateFlow()

    fun setSeconds(value: Int) {
        _seconds.value = value
    }

    fun tick() {
        if (_seconds.value > 0) {
            _seconds.value--
        }
    }

    fun setIsRunning(value: Boolean) {
        _isRunning.value = value
    }

    fun setIsStarted(value: Boolean) {
        _isStarted.value = value
    }

    fun setIsWorkTime(value: Boolean) {
        _isWorkTime.value = value
    }

    fun setCompletedSets(value: Int) {
        _completedSets.value = value
    }

    fun setIsLongBreak(value: Boolean) {
        _isLongBreak.value = value
    }
}
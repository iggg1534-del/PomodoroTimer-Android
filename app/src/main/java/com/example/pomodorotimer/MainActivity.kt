package com.example.pomodorotimer

import android.content.Intent
import android.app.AlarmManager
import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.Manifest
import android.content.pm.PackageManager

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

import com.example.pomodorotimer.ui.theme.PomodoroTimerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                300
            )
        }

        setContent {
            PomodoroTimerTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    PomodoroScreen(
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }

        startService(
            Intent(this, PomodoroService::class.java).apply {
                action = PomodoroService.ACTION_RESTORE
            }
        )
    }
}

@Composable
fun PomodoroScreen(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val context = LocalContext.current
        val savedSettings by PomodoroStore.settings(context)
            .collectAsState(initial = PomodoroSettings())
        val coroutineScope = rememberCoroutineScope()

        var workDuration by remember(savedSettings) {
            mutableStateOf(savedSettings.workDuration)
        }
        var shortBreakDuration by remember(savedSettings) {
            mutableStateOf(savedSettings.shortBreakDuration)
        }
        var longBreakDuration by remember(savedSettings) {
            mutableStateOf(savedSettings.longBreakDuration)
        }
        var longBreakAfterSets by remember(savedSettings) {
            mutableStateOf(savedSettings.longBreakAfterSets)
        }

        val seconds by PomodoroState.seconds.collectAsState()
        val isRunning by PomodoroState.isRunning.collectAsState()
        val isStarted by PomodoroState.isStarted.collectAsState()
        val isWorkTime by PomodoroState.isWorkTime.collectAsState()
        val isLongBreak by PomodoroState.isLongBreak.collectAsState()

        var isSettingsOpen by remember { mutableStateOf(false) }
        var openPicker by remember { mutableStateOf<String?>(null) }

        val minutes = seconds / 60
        val remainingSeconds = seconds % 60
        val modeText = when {
            isWorkTime -> "Work time"
            isLongBreak -> "Long Break"
            else -> "Short Break"
        }

        if (!isSettingsOpen) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = modeText,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = String.format("%02d:%02d", minutes, remainingSeconds),
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(
                    modifier = Modifier.height(20.dp)
                )

                fun createServiceIntent(action: String): Intent {
                    return Intent(context, PomodoroService::class.java).apply {
                        this.action = action

                        putExtra("workDuration", workDuration)
                        putExtra("shortBreakDuration", shortBreakDuration)
                        putExtra("longBreakDuration", longBreakDuration)
                        putExtra("longBreakAfterSets", longBreakAfterSets)
                    }
                }

                TimerControls(
                    isStarted = isStarted,
                    isRunning = isRunning,
                    onStart = {
                        val startTimer = {
                            val intent = createServiceIntent(PomodoroService.ACTION_START)
                            ContextCompat.startForegroundService(context, intent)
                        }

                        val alarmManager = context.getSystemService(AlarmManager::class.java)

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            !alarmManager.canScheduleExactAlarms()
                        ) {
                            AlertDialog.Builder(context)
                                .setTitle("正確なアラームの許可")
                                .setMessage(
                                    "許可すると画面オフ中のフェーズ切り替えがより正確になります。" +
                                            "許可しなくてもタイマーは開始できますが、切り替えが遅れることがあります。"
                                )
                                .setPositiveButton("設定を開く") { _, _ ->
                                    val settingsIntent = Intent(
                                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                    context.startActivity(settingsIntent)
                                }
                                .setNegativeButton("許可せずに開始") { _, _ ->
                                    startTimer()
                                }
                                .show()
                        } else {
                            startTimer()
                        }
                    },
                    onPauseResume = {
                        val action =
                            if (isRunning) {
                                PomodoroService.ACTION_PAUSE
                            } else {
                                PomodoroService.ACTION_RESUME
                            }

                        context.startService(
                            createServiceIntent(action)
                        )
                    },
                    onReset = {
                        val intent =
                            createServiceIntent(PomodoroService.ACTION_RESET)

                        context.startService(intent)
                    }
                )

                Button(
                    onClick = {
                        isSettingsOpen = true
                    },
                    modifier = Modifier.width(130.dp)
                ) {
                    Text(
                        text = "Settings",
                        fontSize = 20.sp
                    )
                }
            }
        }

        if (isSettingsOpen) {
            SettingsScreen(
                workDuration = workDuration,
                shortBreakDuration = shortBreakDuration,
                longBreakDuration = longBreakDuration,
                longBreakAfterSets = longBreakAfterSets,

                openPicker = openPicker,

                isStarted = isStarted,

                onWorkDurationChange = { workDuration = it },
                onShortBreakDurationChange = { shortBreakDuration = it },
                onLongBreakDurationChange = { longBreakDuration = it },
                onLongBreakAfterSetsChange = { longBreakAfterSets = it },

                onOpenPickerChange = { openPicker = it },

                onBack = {
                    coroutineScope.launch {
                        PomodoroStore.saveSettings(
                            context,
                            PomodoroSettings(
                                workDuration = workDuration,
                                shortBreakDuration = shortBreakDuration,
                                longBreakDuration = longBreakDuration,
                                longBreakAfterSets = longBreakAfterSets
                            )
                        )
                    }

                    if (!isStarted) {
                        PomodoroState.setSeconds(workDuration)
                    }
                    isSettingsOpen = false
                }
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun PomodoroScreenPreview() {
    PomodoroTimerTheme {
        PomodoroScreen()
    }
}

@Composable
fun SettingsScreen(
    workDuration: Int,
    shortBreakDuration: Int,
    longBreakDuration: Int,
    longBreakAfterSets: Int,

    openPicker: String?,

    isStarted: Boolean,

    onWorkDurationChange: (Int) -> Unit,
    onShortBreakDurationChange: (Int) -> Unit,
    onLongBreakDurationChange: (Int) -> Unit,
    onLongBreakAfterSetsChange: (Int) -> Unit,

    onOpenPickerChange: (String?) -> Unit,

    onBack: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Text(
            text = "Settings",
            fontSize = 48.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.offset(y = (-30).dp)
        )

        NumberPicker(
            title = "Work time",
            value = workDuration / 60,
            unit = "min",
            isOpen = openPicker == "work",
            minValue = 5,
            maxValue = 90,
            step = 5,
            onOpenChange = {
                onOpenPickerChange(
                    if (it) "work" else null
                )
            },
            onValueChange = {
                onWorkDurationChange(it * 60)
            }
        )

        NumberPicker(
            title = "Short break",
            value = shortBreakDuration / 60,
            unit = "min",
            isOpen = openPicker == "shortBreak",
            minValue = 1,
            maxValue = 20,
            step = 1,
            onOpenChange = {
                onOpenPickerChange(
                    if (it) "shortBreak" else null
                )
            },
            onValueChange = {
                onShortBreakDurationChange(it * 60)
            }
        )

        NumberPicker(
            title = "Long break",
            value = longBreakDuration / 60,
            unit = "min",
            isOpen = openPicker == "longBreak",
            minValue = 1,
            maxValue = 30,
            step = 1,
            onOpenChange = {
                onOpenPickerChange(
                    if (it) "longBreak" else null
                )
            },
            onValueChange = {
                onLongBreakDurationChange(it * 60)
            }
        )

        NumberPicker(
            title = "Long break after",
            value = longBreakAfterSets,
            unit = "sets",
            isOpen = openPicker == "longBreakAfterSets",
            minValue = 1,
            maxValue = 10,
            step = 1,
            onOpenChange = {
                onOpenPickerChange(
                    if (it) "longBreakAfterSets" else null
                )
            },
            onValueChange = {
                onLongBreakAfterSetsChange(it)
            }
        )

        Button(
            onClick = onBack,
            modifier = Modifier
                .width(130.dp)
                .offset(y = 50.dp)
        ) {
            Text(
                text = "Back",
                fontSize = 20.sp
            )
        }
    }
}

@Composable
fun TimerControls(
    isStarted: Boolean,
    isRunning: Boolean,
    onStart: () -> Unit,
    onPauseResume: () -> Unit,
    onReset: () -> Unit
) {
    if (!isStarted) {
        Button(
            onClick = onStart,
            modifier = Modifier.width(130.dp)
        ) {
            Text(
                text = "Start",
                fontSize = 20.sp
            )
        }
    } else {
        Button(
            onClick = onPauseResume,
            modifier = Modifier.width(130.dp)
        ) {
            Text(
                text = if (isRunning) "Pause" else "Resume",
                fontSize = 20.sp
            )
        }
    }

    Button(
        onClick = onReset,
        modifier = Modifier.width(130.dp)
    ) {
        Text(
            text = "Reset",
            fontSize = 20.sp
        )
    }
}

@Composable
fun NumberPicker(
    title: String,
    value: Int,
    unit: String,
    isOpen: Boolean,
    minValue: Int,
    maxValue: Int,
    step: Int,
    onOpenChange: (Boolean) -> Unit,
    onValueChange: (Int) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .width(300.dp)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline,
                    shape = RoundedCornerShape(8.dp)
                )
                .clickable {
                    onOpenChange(!isOpen)
                }
                .padding(
                    horizontal = 16.dp,
                    vertical = 12.dp
                )
        ) {
            Text(
                text = "$title: $value $unit",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )

            Text(
                text = if (isOpen) "▲" else "▼",
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }

        if (isOpen) {
            NumberPickerBody(
                value = value,
                minValue = minValue,
                maxValue = maxValue,
                step = step,
                onValueChange = onValueChange
            )
        }
    }
}

@Composable
fun NumberPickerBody(
    value: Int,
    minValue: Int,
    maxValue: Int,
    step: Int,
    onValueChange: (Int) -> Unit
) {
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val currentValue by rememberUpdatedState(value)

    Box(
        modifier = Modifier
            .height(160.dp)
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount ->
                    dragOffset += dragAmount

                    if (dragOffset <= -50f) {
                        onValueChange(
                            minOf(
                                maxValue,
                                currentValue + step
                            )
                        )
                        dragOffset += 50f
                    } else if (dragOffset >= 50f) {
                        onValueChange(
                            maxOf(
                                minValue,
                                currentValue - step
                            )
                        )
                        dragOffset -= 50f
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (value > minValue) {
                Text(
                    text = "${value - step}",
                    fontSize = 24.sp
                )
            }

            HorizontalDivider(
                modifier = Modifier.width(80.dp)
            )

            Text(
                text = "$value",
                fontSize = 32.sp
            )

            HorizontalDivider(
                modifier = Modifier.width(80.dp)
            )

            if (value < maxValue) {
                Text(
                    text = "${value + step}",
                    fontSize = 24.sp
                )
            }
        }
    }
}
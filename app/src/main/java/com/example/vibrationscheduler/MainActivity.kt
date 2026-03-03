package com.example.vibrationscheduler

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.vibrationscheduler.ui.theme.VibrationSchedulerTheme
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class VibrationSchedule(
    val id: Long = System.currentTimeMillis(),
    val name: String,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val selectedDays: Set<String>,
    val repeatText: String
)

class ScheduleViewModel(context: Context) : ViewModel() {
    var schedules = mutableStateListOf<VibrationSchedule>()
        private set

    init {
        schedules.addAll(ScheduleStorage.loadSchedules(context))
    }

    fun addSchedule(context: Context, schedule: VibrationSchedule) {
        schedules.add(schedule)
        ScheduleStorage.saveSchedules(context, schedules)
        scheduleAlarms(context)
    }

    fun updateSchedule(context: Context, updatedSchedule: VibrationSchedule) {
        val index = schedules.indexOfFirst { it.id == updatedSchedule.id }
        if (index != -1) {
            schedules[index] = updatedSchedule
            ScheduleStorage.saveSchedules(context, schedules)
            scheduleAlarms(context)
        }
    }

    fun deleteSchedule(context: Context, scheduleId: Long) {
        schedules.removeIf { it.id == scheduleId }
        ScheduleStorage.saveSchedules(context, schedules)
        scheduleAlarms(context)
    }

    fun scheduleAlarms(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, VibrationReceiver::class.java).apply {
            action = "com.example.vibrationScheduler.ACTION_VIBRATE"
        }

        schedules.forEach { schedule ->
            scheduleBoundaryAlarm(context, alarmManager, intent, schedule.startTime)
            scheduleBoundaryAlarm(context, alarmManager, intent, schedule.endTime)
        }
        
        context.sendBroadcast(intent)
    }

    private fun scheduleBoundaryAlarm(context: Context, alarmManager: AlarmManager, intent: Intent, time: LocalTime) {
        val now = LocalDateTime.now()
        var alarmTime = now.with(time)
        if (alarmTime.isBefore(now)) {
            alarmTime = alarmTime.plusDays(1)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context, 
            alarmTime.hashCode(), 
            intent, 
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    alarmTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    pendingIntent
                )
            }
        } else {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                alarmTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                pendingIntent
            )
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VibrationSchedulerTheme {
                val context = LocalContext.current
                val viewModel: ScheduleViewModel = viewModel(factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return ScheduleViewModel(context) as T
                    }
                })
                
                LaunchedEffect(Unit) {
                    checkAndRequestPermissions(context)
                }

                val navController = rememberNavController()
                NavHost(navController = navController, startDestination = "home") {
                    composable("home") { HomeScreen(navController, viewModel) }
                    composable(
                        "add_schedule?scheduleId={scheduleId}",
                        arguments = listOf(navArgument("scheduleId") { 
                            type = NavType.LongType
                            defaultValue = -1L
                        })
                    ) { backStackEntry ->
                        val scheduleId = backStackEntry.arguments?.getLong("scheduleId") ?: -1L
                        AddScheduleScreen(navController, viewModel, scheduleId)
                    }
                }
            }
        }
    }

    private fun checkAndRequestPermissions(context: Context) {
        val notificationManager = context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (!notificationManager.isNotificationPolicyAccessGranted) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            startActivity(intent)
        }

        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = "package:${context.packageName}".toUri()
            }
            startActivity(intent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(navController: NavHostController, viewModel: ScheduleViewModel) {
    val formatter = DateTimeFormatter.ofPattern("HH:mm")

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Vibration scheduler") },
                actions = {
                    IconButton(onClick = { navController.navigate("add_schedule") }) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = "Add")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (viewModel.schedules.isEmpty()) {
            Box(modifier = Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No schedules yet. Click + to add.")
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(viewModel.schedules) { schedule ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { 
                                navController.navigate("add_schedule?scheduleId=${schedule.id}")
                            },
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(16.dp)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = schedule.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                                Text(
                                    text = schedule.repeatText,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                text = "${schedule.startTime.format(formatter)} - ${schedule.endTime.format(formatter)}",
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddScheduleScreen(navController: NavHostController, viewModel: ScheduleViewModel, scheduleId: Long = -1L) {
    val existingSchedule = remember(scheduleId) {
        viewModel.schedules.find { it.id == scheduleId }
    }

    var name by remember { mutableStateOf(existingSchedule?.name ?: "") }
    var startTime by remember { mutableStateOf(existingSchedule?.startTime ?: LocalTime.of(9, 0)) }
    var endTime by remember { mutableStateOf(existingSchedule?.endTime ?: LocalTime.of(17, 0)) }
    var selectedDays by remember { mutableStateOf(existingSchedule?.selectedDays ?: emptySet()) }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    var expandedRepeat by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val daysOfWeek = listOf(
        "Mon" to "Monday",
        "Tue" to "Tuesday",
        "Wed" to "Wednesday",
        "Thu" to "Thursday",
        "Fri" to "Friday",
        "Sat" to "Saturday",
        "Sun" to "Sunday"
    )
    val formatter = DateTimeFormatter.ofPattern("HH:mm")

    val repeatText = remember(selectedDays) {
        val allDays = daysOfWeek.map { it.first }.toSet()
        val weekdays = setOf("Mon", "Tue", "Wed", "Thu", "Fri")
        val weekend = setOf("Sat", "Sun")

        when {
            selectedDays.isEmpty() -> "Select Days"
            selectedDays == allDays -> "Everyday"
            selectedDays == weekdays -> "Weekdays"
            selectedDays == weekend -> "Weekend"
            else -> {
                daysOfWeek.map { it.first }
                    .filter { it in selectedDays }
                    .joinToString(", ")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existingSchedule == null) "Add Schedule" else "Edit Schedule") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (existingSchedule != null) {
                        IconButton(onClick = {
                            viewModel.deleteSchedule(context, scheduleId)
                            navController.popBackStack()
                        }) {
                            Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete", tint = Color.Red)
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                modifier = Modifier.fillMaxWidth()
            )

            // Start Time
            OutlinedTextField(
                value = startTime.format(formatter),
                onValueChange = {},
                label = { Text("Start Time") },
                modifier = Modifier.fillMaxWidth(),
                readOnly = true,
                trailingIcon = {
                    IconButton(onClick = { showStartTimePicker = true }) {
                        Text("Pick")
                    }
                }
            )

            // End Time
            OutlinedTextField(
                value = endTime.format(formatter),
                onValueChange = {},
                label = { Text("End Time") },
                modifier = Modifier.fillMaxWidth(),
                readOnly = true,
                trailingIcon = {
                    IconButton(onClick = { showEndTimePicker = true }) {
                        Text("Pick")
                    }
                }
            )

            // Repeat (Days of Week)
            ExposedDropdownMenuBox(
                expanded = expandedRepeat,
                onExpandedChange = { expandedRepeat = !expandedRepeat }
            ) {
                OutlinedTextField(
                    value = repeatText,
                    onValueChange = {},
                    label = { Text("Repeat") },
                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedRepeat) }
                )
                ExposedDropdownMenu(
                    expanded = expandedRepeat,
                    onDismissRequest = { expandedRepeat = false }
                ) {
                    daysOfWeek.forEach { (abbr, full) ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = abbr in selectedDays,
                                        onCheckedChange = null
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(full)
                                }
                            },
                            onClick = {
                                selectedDays = if (abbr in selectedDays) {
                                    selectedDays - abbr
                                } else {
                                    selectedDays + abbr
                                }
                            }
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val newSchedule = VibrationSchedule(
                        id = existingSchedule?.id ?: System.currentTimeMillis(),
                        name = name.ifBlank { "Untitled" },
                        startTime = startTime,
                        endTime = endTime,
                        selectedDays = selectedDays,
                        repeatText = repeatText
                    )
                    if (existingSchedule == null) {
                        viewModel.addSchedule(context, newSchedule)
                    } else {
                        viewModel.updateSchedule(context, newSchedule)
                    }
                    navController.popBackStack()
                },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(if (existingSchedule == null) "Save" else "Update")
            }
        }
    }

    if (showStartTimePicker) {
        TimePickerDialog(
            onDismiss = { showStartTimePicker = false },
            onConfirm = { hour, minute ->
                startTime = LocalTime.of(hour, minute)
                showStartTimePicker = false
            },
            initialHour = startTime.hour,
            initialMinute = startTime.minute
        )
    }

    if (showEndTimePicker) {
        TimePickerDialog(
            onDismiss = { showEndTimePicker = false },
            onConfirm = { hour, minute ->
                endTime = LocalTime.of(hour, minute)
                showEndTimePicker = false
            },
            initialHour = endTime.hour,
            initialMinute = endTime.minute
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
    initialHour: Int,
    initialMinute: Int
) {
    val state = rememberTimePickerState(initialHour = initialHour, initialMinute = initialMinute)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour, state.minute) }) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        text = {
            TimePicker(state = state)
        }
    )
}

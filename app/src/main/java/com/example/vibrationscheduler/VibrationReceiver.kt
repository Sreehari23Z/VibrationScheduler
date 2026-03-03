package com.example.vibrationscheduler

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import java.time.LocalTime
import java.time.LocalDateTime

class VibrationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "com.example.vibrationscheduler.ACTION_VIBRATE" || 
            intent.action == Intent.ACTION_BOOT_COMPLETED) {
            updateVibrationState(context)
        }
    }

    private fun updateVibrationState(context: Context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (!notificationManager.isNotificationPolicyAccessGranted) {
            Log.e("VibrationReceiver", "No Notification Policy Access")
            return
        }

        val schedules = ScheduleStorage.loadSchedules(context)
        val now = LocalDateTime.now()
        val currentTime = now.toLocalTime()
        val currentDayAbbr = now.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() } 

        var shouldBeSilent = false
        for (schedule in schedules) {
            if (currentDayAbbr in schedule.selectedDays) {
                if (isTimeInRange(currentTime, schedule.startTime, schedule.endTime)) {
                    shouldBeSilent = true
                    break
                }
            }
        }

        if (shouldBeSilent) {
            audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
            
            val streamsToMute = listOf(
                AudioManager.STREAM_RING,
                AudioManager.STREAM_NOTIFICATION,
                AudioManager.STREAM_SYSTEM,
                AudioManager.STREAM_MUSIC,
                AudioManager.STREAM_ALARM
            )
            
            streamsToMute.forEach { stream ->
                try {
                    audioManager.setStreamVolume(stream, 0, 0)
                } catch (e: Exception) {
                    Log.e("VibrationReceiver", "Error muting stream $stream", e)
                }
            }

            // Turn on "Vibrate when ringing" if we have WRITE_SETTINGS permission
            if (Settings.System.canWrite(context)) {
                try {
                    Settings.System.putInt(context.contentResolver, "vibrate_when_ringing", 1)
                    Log.d("VibrationReceiver", "Vibrate when ringing enabled")
                } catch (e: Exception) {
                    Log.e("VibrationReceiver", "Error setting vibrate_when_ringing", e)
                }
            }
            
            Log.d("VibrationReceiver", "Device set to VIBRATE mode")
        } else {
            audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
            Log.d("VibrationReceiver", "Device restored to NORMAL mode")
        }
    }

    private fun isTimeInRange(now: LocalTime, start: LocalTime, end: LocalTime): Boolean {
        return if (start <= end) {
            !now.isBefore(start) && !now.isAfter(end)
        } else {
            !now.isBefore(start) || !now.isAfter(end)
        }
    }
}

package com.example.vibrationscheduler

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer
import com.google.gson.reflect.TypeToken
import java.lang.reflect.Type
import java.time.LocalTime
import java.time.format.DateTimeFormatter

object ScheduleStorage {
    private const val PREFS_NAME = "schedules_prefs"
    private const val KEY_SCHEDULES = "schedules_list"
    
    private val gson: Gson = GsonBuilder()
        .registerTypeAdapter(LocalTime::class.java, object : JsonSerializer<LocalTime> {
            override fun serialize(src: LocalTime, typeOfSrc: Type, context: JsonSerializationContext): JsonElement {
                return JsonPrimitive(src.format(DateTimeFormatter.ISO_LOCAL_TIME))
            }
        })
        .registerTypeAdapter(LocalTime::class.java, object : JsonDeserializer<LocalTime> {
            override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): LocalTime {
                return LocalTime.parse(json.asString, DateTimeFormatter.ISO_LOCAL_TIME)
            }
        })
        .create()

    fun saveSchedules(context: Context, schedules: List<VibrationSchedule>) {
        val json = gson.toJson(schedules)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SCHEDULES, json)
            .apply()
    }

    fun loadSchedules(context: Context): List<VibrationSchedule> {
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SCHEDULES, null) ?: return emptyList()
        val type = object : TypeToken<List<VibrationSchedule>>() {}.type
        return try {
            gson.fromJson(json, type)
        } catch (e: Exception) {
            emptyList()
        }
    }
}

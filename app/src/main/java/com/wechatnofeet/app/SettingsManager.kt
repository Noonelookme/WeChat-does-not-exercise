package com.wechatnofeet.app

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class SlotConfig(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "时段",
    val hour: Int = 8,
    val minute: Int = 0,
    val steps: Int = 1000,
    val gradual: Boolean = false,
    val gradualEndHour: Int = 9,
    val gradualEndMinute: Int = 0,
    val enabled: Boolean = true
)

class SettingsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("wechat_no_step_prefs", Context.MODE_PRIVATE)

    private val gson = Gson()

    // ===================== 运行日 =====================
    // bitmask: bit0=周一, bit1=周二, ... bit6=周日, 默认 0x1F = 周一到周五
    var runDays: Int
        get() = prefs.getInt(KEY_RUN_DAYS, 0x1F)
        set(value) = prefs.edit().putInt(KEY_RUN_DAYS, value).apply()

    fun isRunDay(dayOfWeek: java.time.DayOfWeek): Boolean {
        val bit = when (dayOfWeek) {
            java.time.DayOfWeek.MONDAY -> 0
            java.time.DayOfWeek.TUESDAY -> 1
            java.time.DayOfWeek.WEDNESDAY -> 2
            java.time.DayOfWeek.THURSDAY -> 3
            java.time.DayOfWeek.FRIDAY -> 4
            java.time.DayOfWeek.SATURDAY -> 5
            java.time.DayOfWeek.SUNDAY -> 6
            else -> return false
        }
        return (runDays and (1 shl bit)) != 0
    }

    fun nextRunDay(from: LocalDate): LocalDate? {
        for (i in 1..7) {
            val d = from.plusDays(i.toLong())
            if (isRunDay(d.dayOfWeek)) return d
        }
        return null
    }

    // ===================== 动态时段 =====================
    var slots: List<SlotConfig>
        get() {
            val json = prefs.getString(KEY_SLOTS, null)
            if (json != null) {
                return try {
                    val type = object : TypeToken<List<SlotConfig>>() {}.type
                    gson.fromJson(json, type)
                } catch (_: Exception) {
                    migrateOldSlots()
                }
            }
            return migrateOldSlots()
        }
        set(value) = prefs.edit().putString(KEY_SLOTS, gson.toJson(value)).apply()

    /**
     * 从旧的 morning/afternoon 配置迁移到 slots
     */
    private fun migrateOldSlots(): List<SlotConfig> {
        val hasOldData = prefs.contains("morning_hour")
        if (!hasOldData) {
            // 全新安装，返回默认一个时段
            return listOf(
                SlotConfig(id = UUID.randomUUID().toString(), label = "时段一", hour = 8, minute = 0, steps = 1000)
            )
        }

        val slots = listOf(
            SlotConfig(
                id = UUID.randomUUID().toString(),
                label = "上午",
                hour = prefs.getInt("morning_hour", 8),
                minute = prefs.getInt("morning_minute", 0),
                steps = prefs.getInt("morning_steps", 1000),
                gradual = prefs.getBoolean("morning_gradual", false),
                gradualEndHour = prefs.getInt("morning_grad_end_hour", 9),
                gradualEndMinute = prefs.getInt("morning_grad_end_min", 0),
                enabled = true
            ),
            SlotConfig(
                id = UUID.randomUUID().toString(),
                label = "下午",
                hour = prefs.getInt("afternoon_hour", 18),
                minute = prefs.getInt("afternoon_minute", 0),
                steps = prefs.getInt("afternoon_steps", 1000),
                gradual = prefs.getBoolean("afternoon_gradual", false),
                gradualEndHour = prefs.getInt("afternoon_grad_end_hour", 19),
                gradualEndMinute = prefs.getInt("afternoon_grad_end_min", 0),
                enabled = true
            )
        )

        // 保存并清理旧 key
        prefs.edit().putString(KEY_SLOTS, gson.toJson(slots)).apply()
        prefs.edit()
            .remove("morning_hour").remove("morning_minute").remove("morning_steps")
            .remove("morning_gradual").remove("morning_grad_end_hour").remove("morning_grad_end_min")
            .remove("afternoon_hour").remove("afternoon_minute").remove("afternoon_steps")
            .remove("afternoon_gradual").remove("afternoon_grad_end_hour").remove("afternoon_grad_end_min")
            .apply()
        return slots
    }

    // ===================== 时段完成状态 =====================
    private var slotsDone: MutableMap<String, Boolean>
        get() {
            val json = prefs.getString(KEY_SLOTS_DONE, null) ?: return mutableMapOf()
            return try {
                val type = object : TypeToken<MutableMap<String, Boolean>>() {}.type
                gson.fromJson(json, type)
            } catch (_: Exception) { mutableMapOf() }
        }
        set(value) = prefs.edit().putString(KEY_SLOTS_DONE, gson.toJson(value)).apply()

    fun isSlotDone(slotId: String): Boolean = slotsDone[slotId] ?: false

    fun setSlotDone(slotId: String, done: Boolean) {
        val map = slotsDone
        map[slotId] = done
        slotsDone = map
    }

    fun resetAllSlotDone() {
        slotsDone = mutableMapOf()
    }

    // ===================== 自动更新开关 =====================
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    // ===================== 今日步数 / 天数 =====================
    var totalDays: Int
        get() = prefs.getInt(KEY_TOTAL_DAYS, 0)
        set(value) = prefs.edit().putInt(KEY_TOTAL_DAYS, value).apply()

    var lastUpdateDate: String
        get() = prefs.getString(KEY_UPDATE_DATE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_UPDATE_DATE, value).apply()

    var todaySteps: Int
        get() = prefs.getInt(KEY_TODAY_STEPS, 0)
        set(value) = prefs.edit().putInt(KEY_TODAY_STEPS, value).apply()

    fun resetDailyState() {
        val today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString()
        if (lastUpdateDate != today) {
            todaySteps = 0
            lastUpdateDate = today
            resetAllSlotDone()
        }
    }

    // ===================== 设备 ID =====================
    var deviceId: String
        get() {
            var id = prefs.getString(KEY_DEVICE_ID, "") ?: ""
            if (id.isBlank()) {
                id = "02:00:00:00:00:00"
                prefs.edit().putString(KEY_DEVICE_ID, id).apply()
            }
            return id
        }
        set(value) = prefs.edit().putString(KEY_DEVICE_ID, value).apply()

    // ===================== Zepp Life 账号 =====================
    var zeppLifeAccount: String
        get() = prefs.getString(KEY_ZEPP_ACCOUNT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ZEPP_ACCOUNT, value).apply()

    var zeppLifePassword: String
        get() = prefs.getString(KEY_ZEPP_PASSWORD, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ZEPP_PASSWORD, value).apply()

    var zeppLifeLoginToken: String
        get() = prefs.getString(KEY_ZEPP_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ZEPP_TOKEN, value).apply()

    var zeppLifeUserId: String
        get() = prefs.getString(KEY_ZEPP_USER_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ZEPP_USER_ID, value).apply()

    var zeppLifeAppToken: String
        get() = prefs.getString(KEY_ZEPP_APP_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ZEPP_APP_TOKEN, value).apply()

    var zeppLifeManualToken: Boolean
        get() = prefs.getBoolean(KEY_ZEPP_MANUAL_TOKEN, false)
        set(value) = prefs.edit().putBoolean(KEY_ZEPP_MANUAL_TOKEN, value).apply()

    var zeppLifeUseProxy: Boolean
        get() = prefs.getBoolean(KEY_ZEPP_USE_PROXY, false)
        set(value) = prefs.edit().putBoolean(KEY_ZEPP_USE_PROXY, value).apply()

    val isZeppLifeLoggedIn: Boolean
        get() = zeppLifeLoginToken.isNotBlank()

    // ===================== 旧版兼容（保留以支持反序列化，不再使用）=====================
    // 这些属性保留 getter 但返回默认值，避免已存的数据导致崩溃
    var morningDone: Boolean
        get() = false
        set(_) {}

    var afternoonDone: Boolean
        get() = false
        set(_) {}

    fun reset() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_RUN_DAYS = "run_days"
        private const val KEY_SLOTS = "slots"
        private const val KEY_SLOTS_DONE = "slots_done"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_TOTAL_DAYS = "total_days"
        private const val KEY_UPDATE_DATE = "last_update_date"
        private const val KEY_TODAY_STEPS = "today_steps"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_ZEPP_ACCOUNT = "zepp_account"
        private const val KEY_ZEPP_PASSWORD = "zepp_password"
        private const val KEY_ZEPP_TOKEN = "zepp_login_token"
        private const val KEY_ZEPP_USER_ID = "zepp_user_id"
        private const val KEY_ZEPP_APP_TOKEN = "zepp_app_token"
        private const val KEY_ZEPP_MANUAL_TOKEN = "zepp_manual_token"
        private const val KEY_ZEPP_USE_PROXY = "zepp_use_proxy"
    }
}

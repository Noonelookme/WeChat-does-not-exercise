package com.wechatnofeet.app

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.time.ZoneId

class SettingsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("wechat_no_step_prefs", Context.MODE_PRIVATE)

    // 上午时段 (默认 8:00, 1000 步)
    var morningHour: Int
        get() = prefs.getInt(KEY_MORNING_HOUR, 8)
        set(value) = prefs.edit().putInt(KEY_MORNING_HOUR, value).apply()

    var morningMinute: Int
        get() = prefs.getInt(KEY_MORNING_MINUTE, 0)
        set(value) = prefs.edit().putInt(KEY_MORNING_MINUTE, value).apply()

    var morningSteps: Int
        get() = prefs.getInt(KEY_MORNING_STEPS, 1000)
        set(value) = prefs.edit().putInt(KEY_MORNING_STEPS, value).apply()

    var morningGradual: Boolean
        get() = prefs.getBoolean(KEY_MORNING_GRADUAL, false)
        set(value) = prefs.edit().putBoolean(KEY_MORNING_GRADUAL, value).apply()

    var morningGradualEndHour: Int
        get() = prefs.getInt(KEY_MORNING_GRADUAL_END_HOUR, 9)
        set(value) = prefs.edit().putInt(KEY_MORNING_GRADUAL_END_HOUR, value).apply()

    var morningGradualEndMinute: Int
        get() = prefs.getInt(KEY_MORNING_GRADUAL_END_MINUTE, 0)
        set(value) = prefs.edit().putInt(KEY_MORNING_GRADUAL_END_MINUTE, value).apply()

    // 下午时段 (默认 18:00, 1000 步)
    var afternoonHour: Int
        get() = prefs.getInt(KEY_AFTERNOON_HOUR, 18)
        set(value) = prefs.edit().putInt(KEY_AFTERNOON_HOUR, value).apply()

    var afternoonMinute: Int
        get() = prefs.getInt(KEY_AFTERNOON_MINUTE, 0)
        set(value) = prefs.edit().putInt(KEY_AFTERNOON_MINUTE, value).apply()

    var afternoonSteps: Int
        get() = prefs.getInt(KEY_AFTERNOON_STEPS, 1000)
        set(value) = prefs.edit().putInt(KEY_AFTERNOON_STEPS, value).apply()

    var afternoonGradual: Boolean
        get() = prefs.getBoolean(KEY_AFTERNOON_GRADUAL, false)
        set(value) = prefs.edit().putBoolean(KEY_AFTERNOON_GRADUAL, value).apply()

    var afternoonGradualEndHour: Int
        get() = prefs.getInt(KEY_AFTERNOON_GRADUAL_END_HOUR, 19)
        set(value) = prefs.edit().putInt(KEY_AFTERNOON_GRADUAL_END_HOUR, value).apply()

    var afternoonGradualEndMinute: Int
        get() = prefs.getInt(KEY_AFTERNOON_GRADUAL_END_MINUTE, 0)
        set(value) = prefs.edit().putInt(KEY_AFTERNOON_GRADUAL_END_MINUTE, value).apply()

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var totalDays: Int
        get() = prefs.getInt(KEY_TOTAL_DAYS, 0)
        set(value) = prefs.edit().putInt(KEY_TOTAL_DAYS, value).apply()

    var lastUpdateDate: String
        get() = prefs.getString(KEY_UPDATE_DATE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_UPDATE_DATE, value).apply()

    var todaySteps: Int
        get() = prefs.getInt(KEY_TODAY_STEPS, 0)
        set(value) = prefs.edit().putInt(KEY_TODAY_STEPS, value).apply()

    var deviceId: String
        get() {
            var id = prefs.getString(KEY_DEVICE_ID, "") ?: ""
            if (id.isBlank()) {
                // 使用标准格式 device_id（所有已知开源项目均使用此值）
                id = "02:00:00:00:00:00"
                prefs.edit().putString(KEY_DEVICE_ID, id).apply()
            }
            return id
        }
        set(value) = prefs.edit().putString(KEY_DEVICE_ID, value).apply()

    // 今日上下午是否已更新
    var morningDone: Boolean
        get() = prefs.getBoolean(KEY_MORNING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_MORNING_DONE, value).apply()

    var afternoonDone: Boolean
        get() = prefs.getBoolean(KEY_AFTERNOON_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_AFTERNOON_DONE, value).apply()

    // Zepp Life 账号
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

    val isNewDay: Boolean
        get() = lastUpdateDate != LocalDate.now(ZoneId.of("Asia/Shanghai")).toString()

    fun resetDailyState() {
        val today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString()
        if (lastUpdateDate != today) {
            todaySteps = 0
            morningDone = false
            afternoonDone = false
            lastUpdateDate = today
        }
    }

    fun reset() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_MORNING_HOUR = "morning_hour"
        private const val KEY_MORNING_MINUTE = "morning_minute"
        private const val KEY_MORNING_STEPS = "morning_steps"
        private const val KEY_MORNING_GRADUAL = "morning_gradual"
        private const val KEY_MORNING_GRADUAL_END_HOUR = "morning_grad_end_hour"
        private const val KEY_MORNING_GRADUAL_END_MINUTE = "morning_grad_end_min"
        private const val KEY_AFTERNOON_HOUR = "afternoon_hour"
        private const val KEY_AFTERNOON_MINUTE = "afternoon_minute"
        private const val KEY_AFTERNOON_STEPS = "afternoon_steps"
        private const val KEY_AFTERNOON_GRADUAL = "afternoon_gradual"
        private const val KEY_AFTERNOON_GRADUAL_END_HOUR = "afternoon_grad_end_hour"
        private const val KEY_AFTERNOON_GRADUAL_END_MINUTE = "afternoon_grad_end_min"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_TOTAL_DAYS = "total_days"
        private const val KEY_UPDATE_DATE = "last_update_date"
        private const val KEY_TODAY_STEPS = "today_steps"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_MORNING_DONE = "morning_done"
        private const val KEY_AFTERNOON_DONE = "afternoon_done"
        private const val KEY_ZEPP_ACCOUNT = "zepp_account"
        private const val KEY_ZEPP_PASSWORD = "zepp_password"
        private const val KEY_ZEPP_TOKEN = "zepp_login_token"
        private const val KEY_ZEPP_USER_ID = "zepp_user_id"
        private const val KEY_ZEPP_APP_TOKEN = "zepp_app_token"
        private const val KEY_ZEPP_MANUAL_TOKEN = "zepp_manual_token"
        private const val KEY_ZEPP_USE_PROXY = "zepp_use_proxy"
    }
}

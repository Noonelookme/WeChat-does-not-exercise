package com.wechatnofeet.app

import android.content.Context
import android.util.Log
import androidx.work.*
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class StepScheduler(private val context: Context) {

    private val settings = SettingsManager(context)

    companion object {
        private const val TAG = "StepScheduler"
        private const val MORNING_WORK = "morning_step_update"
        private const val AFTERNOON_WORK = "afternoon_step_update"
    }

    /**
     * 调度上午任务 (周一至周五)
     */
    fun scheduleMorning() {
        if (!settings.enabled) return
        if (isWeekend()) {
            Log.d(TAG, "Weekend, skipping morning schedule")
            // 周五下午执行完后，已经调度到下周一了
            return
        }
        schedule(MORNING_WORK, settings.morningHour, settings.morningMinute)
    }

    /**
     * 调度下午任务 (周一至周五)
     */
    fun scheduleAfternoon() {
        if (!settings.enabled) return
        if (isWeekend()) {
            Log.d(TAG, "Weekend, skipping afternoon schedule")
            return
        }
        schedule(AFTERNOON_WORK, settings.afternoonHour, settings.afternoonMinute)
    }

    private fun schedule(workName: String, hour: Int, minute: Int) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(workName)

        val initialDelay = calculateInitialDelay(hour, minute)
        if (initialDelay < 0) {
            Log.d(TAG, "Target time has passed and tomorrow is weekend, skipping")
            scheduleNextMonday(workName, hour, minute)
            return
        }

        val inputData = workDataOf("slot" to if (workName == MORNING_WORK) "morning" else "afternoon")

        val workRequest = OneTimeWorkRequestBuilder<StepUpdateWorker>()
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag(workName)
            .build()

        workManager.enqueueUniqueWork(
            workName,
            ExistingWorkPolicy.REPLACE,
            workRequest
        )

        Log.d(TAG, "Scheduled $workName in ${initialDelay / 60000} minutes")
    }

    /**
     * 计算到下一个工作日指定时间的延迟（毫秒）。
     * 如果今天已经过了指定时间，跳到下一个工作日。
     */
    private fun calculateInitialDelay(hour: Int, minute: Int): Long {
        val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
        var target = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)

        // 如果时间已过，跳到下一天
        if (!target.isAfter(now)) {
            target = target.plusDays(1)
        }

        // 跳过周末
        var attempts = 0
        while (target.dayOfWeek == DayOfWeek.SATURDAY || target.dayOfWeek == DayOfWeek.SUNDAY) {
            target = target.plusDays(1)
            attempts++
            if (attempts > 7) return -1 // 安全保护
        }

        return Duration.between(now, target).toMillis()
    }

    private fun scheduleNextMonday(workName: String, hour: Int, minute: Int) {
        val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
        var target = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)

        // 找到下一个周一
        while (target.dayOfWeek != DayOfWeek.MONDAY) {
            target = target.plusDays(1)
        }

        val delay = Duration.between(now, target).toMillis()
        if (delay <= 0) return

        val inputData = workDataOf("slot" to if (workName == MORNING_WORK) "morning" else "afternoon")
        val workRequest = OneTimeWorkRequestBuilder<StepUpdateWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag(workName)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            workName,
            ExistingWorkPolicy.REPLACE,
            workRequest
        )

        Log.d(TAG, "Scheduled $workName next Monday in ${delay / 60000} minutes")
    }

    fun reschedule() {
        cancel()
        // 只有在工作日才调度当日剩余任务
        if (!isWeekend()) {
            val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
            val morningTarget = now.withHour(settings.morningHour)
                .withMinute(settings.morningMinute).withSecond(0).withNano(0)
            val afternoonTarget = now.withHour(settings.afternoonHour)
                .withMinute(settings.afternoonMinute).withSecond(0).withNano(0)

            // 如果上午时间还没过且上午没完成，调度上午
            if (now.isBefore(morningTarget) && !settings.morningDone) {
                scheduleMorning()
            }
            // 如果下午时间还没过且下午没完成，调度下午
            if (now.isBefore(afternoonTarget) && !settings.afternoonDone) {
                scheduleAfternoon()
            }
            // 如果两个都过了，调度明天上午
            if (now.isAfter(afternoonTarget) || (settings.morningDone && settings.afternoonDone)) {
                scheduleNextMorning()
            }
        }
    }

    fun scheduleNextMorning() {
        val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
        var target = now.withHour(settings.morningHour)
            .withMinute(settings.morningMinute).withSecond(0).withNano(0)

        // 明天
        target = target.plusDays(1)

        // 跳过周末
        var attempts = 0
        while (target.dayOfWeek == DayOfWeek.SATURDAY || target.dayOfWeek == DayOfWeek.SUNDAY) {
            target = target.plusDays(1)
            attempts++
            if (attempts > 7) return
        }

        val delay = Duration.between(now, target).toMillis()
        if (delay <= 0) return

        val inputData = workDataOf("slot" to "morning")
        val workRequest = OneTimeWorkRequestBuilder<StepUpdateWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag(MORNING_WORK)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            MORNING_WORK,
            ExistingWorkPolicy.REPLACE,
            workRequest
        )
        Log.d(TAG, "Scheduled next morning in ${delay / 60000} minutes")
    }

    fun cancel() {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(MORNING_WORK)
        wm.cancelUniqueWork(AFTERNOON_WORK)
    }

    private fun isWeekend(): Boolean {
        val dayOfWeek = ZonedDateTime.now(ZoneId.of("Asia/Shanghai")).dayOfWeek
        return dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY
    }

    val morningRunTime: String?
        get() = getNextRunTime(settings.morningHour, settings.morningMinute)

    val afternoonRunTime: String?
        get() = getNextRunTime(settings.afternoonHour, settings.afternoonMinute)

    private fun getNextRunTime(hour: Int, minute: Int): String? {
        val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
        var target = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)

        if (!target.isAfter(now)) {
            target = target.plusDays(1)
        }

        var attempts = 0
        while (target.dayOfWeek == DayOfWeek.SATURDAY || target.dayOfWeek == DayOfWeek.SUNDAY) {
            target = target.plusDays(1)
            attempts++
            if (attempts > 7) return null
        }

        return "${target.monthValue}月${target.dayOfMonth}日 ${String.format("%02d:%02d", target.hour, target.minute)}"
    }
}

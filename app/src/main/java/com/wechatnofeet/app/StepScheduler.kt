package com.wechatnofeet.app

import android.content.Context
import android.util.Log
import androidx.work.*
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class StepScheduler(private val context: Context) {

    private val settings = SettingsManager(context)

    companion object {
        private const val TAG = "StepScheduler"
        private const val PREFIX_WORK = "slot_"
    }

    /**
     * 取消所有调度并重新计算
     */
    fun reschedule() {
        cancel()

        if (!settings.enabled) return

        val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))

        // 如果不是运行日，跳到下一个运行日
        if (!settings.isRunDay(now.dayOfWeek)) {
            Log.d(TAG, "Today is not a run day, scheduling next run day")
            scheduleNextRunDay()
            return
        }

        // 遍历启用的时段，找到第一个未完成且时间未过的进行调度
        val enabledSlots = settings.slots.filter { it.enabled }
        var found = false
        for (slot in enabledSlots) {
            if (settings.isSlotDone(slot.id)) continue
            val slotTime = now.withHour(slot.hour).withMinute(slot.minute).withSecond(0).withNano(0)
            if (now.isBefore(slotTime)) {
                scheduleSlot(slot)
                found = true
                break
            }
        }

        // 所有时段都已过，跳到下一个时段（次日第一个时段 或 下一个运行日）
        if (!found) {
            scheduleNextSlot(null)
        }
    }

    /**
     * 调度指定时段
     */
    private fun scheduleSlot(slot: SlotConfig) {
        val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
        var target = now.withHour(slot.hour).withMinute(slot.minute).withSecond(0).withNano(0)

        if (!target.isAfter(now)) {
            // 时间已过，调度到下一个运行日的该时段
            scheduleNextSlot(slot.id)
            return
        }

        val delay = Duration.between(now, target).toMillis()
        if (delay < 0) return

        val workName = "$PREFIX_WORK${slot.id}"
        val inputData = workDataOf("slot_id" to slot.id)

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

        Log.d(TAG, "Scheduled slot '${slot.label}' at ${slot.hour}:${slot.minute} in ${delay / 60000} minutes")
    }

    /**
     * 调度当前时段之后的下一个时段
     * @param currentSlotId 当前刚执行完的时段 ID，传 null 表示所有时段均已过
     */
    fun scheduleNextSlot(currentSlotId: String?) {
        val enabledSlots = settings.slots.filter { it.enabled }
        if (enabledSlots.isEmpty()) return

        if (currentSlotId != null) {
            val currentIndex = enabledSlots.indexOfFirst { it.id == currentSlotId }
            if (currentIndex >= 0) {
                // 往后找第一个未完成的时段
                for (i in (currentIndex + 1) until enabledSlots.size) {
                    val nextSlot = enabledSlots[i]
                    if (!settings.isSlotDone(nextSlot.id)) {
                        scheduleSlot(nextSlot)
                        return
                    }
                }
            }
        }

        // 所有时段已完成，调度下一个运行日
        scheduleNextRunDay()
    }

    /**
     * 调度下一个运行日的第一个时段
     */
    fun scheduleNextRunDay() {
        val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
        val enabledSlots = settings.slots.filter { it.enabled }
        if (enabledSlots.isEmpty()) return

        val today = now.toLocalDate()
        val nextDay = settings.nextRunDay(today) ?: return

        val firstSlot = enabledSlots.first()
        var target = now.withHour(firstSlot.hour)
            .withMinute(firstSlot.minute).withSecond(0).withNano(0)
            .withDayOfMonth(nextDay.dayOfMonth)
            .withMonth(nextDay.monthValue)
            .withYear(nextDay.year)

        val delay = Duration.between(now, target).toMillis()
        if (delay <= 0) return

        val workName = "$PREFIX_WORK${firstSlot.id}"
        val inputData = workDataOf("slot_id" to firstSlot.id)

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

        Log.d(TAG, "Scheduled next run day: $nextDay, first slot '${firstSlot.label}' in ${delay / 60000} minutes")
    }

    fun cancel() {
        val wm = WorkManager.getInstance(context)
        // 取消所有时段调度
        for (slot in settings.slots) {
            wm.cancelUniqueWork("$PREFIX_WORK${slot.id}")
        }
    }

    /**
     * 获取下一个即将运行的时段标签和时间
     */
    val nextSlotInfo: Pair<String, String>?
        get() {
            val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
            if (!settings.isRunDay(now.dayOfWeek)) {
                val nextDay = settings.nextRunDay(now.toLocalDate()) ?: return null
                val enabledSlots = settings.slots.filter { it.enabled }
                if (enabledSlots.isEmpty()) return null
                val first = enabledSlots.first()
                return first.label to "${nextDay.monthValue}月${nextDay.dayOfMonth}日 ${String.format("%02d:%02d", first.hour, first.minute)}"
            }

            // 今日内找最近的未来时段
            val enabledSlots = settings.slots.filter { it.enabled }
            for (slot in enabledSlots) {
                val slotTime = now.withHour(slot.hour).withMinute(slot.minute).withSecond(0).withNano(0)
                if (slotTime.isAfter(now) && !settings.isSlotDone(slot.id)) {
                    return slot.label to String.format("%02d:%02d", slot.hour, slot.minute)
                }
            }
            return null
        }
}

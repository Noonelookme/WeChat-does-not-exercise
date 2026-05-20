package com.wechatnofeet.app

import android.content.Context
import android.util.Log
import androidx.work.*

class StepUpdateWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    companion object {
        private const val TAG = "StepUpdateWorker"
    }

    override suspend fun doWork(): Result {
        val slotId = inputData.getString("slot_id") ?: return Result.failure()
        Log.d(TAG, "Step update worker started for slot_id: $slotId")
        return try {
            val settings = SettingsManager(applicationContext)
            if (!settings.enabled) {
                Log.d(TAG, "Auto-update is disabled")
                return Result.success()
            }

            if (!settings.isZeppLifeLoggedIn) {
                Log.w(TAG, "Zepp Life not logged in, skipping")
                return Result.success()
            }

            settings.resetDailyState()

            // 读取时段配置
            val slot = settings.slots.find { it.id == slotId } ?: run {
                Log.w(TAG, "Slot not found: $slotId")
                return Result.success()
            }

            if (!slot.enabled) {
                Log.d(TAG, "Slot '${slot.label}' is disabled, skipping")
                return Result.success()
            }

            if (settings.isSlotDone(slotId)) {
                Log.d(TAG, "Slot '${slot.label}' already done today")
                return Result.success()
            }

            val generator = StepGenerator(settings)
            val zeppLife = ZeppLifeManager(settings)
            val result: kotlin.Result<String>

            if (slot.gradual) {
                result = uploadGradual(
                    generator, zeppLife, slot
                )
            } else {
                val steps = generator.generateSlotSteps(slot.steps)
                result = zeppLife.uploadSteps(steps)
            }

            result.fold(
                onSuccess = {
                    settings.setSlotDone(slotId, true)
                    val finalSteps = settings.todaySteps
                    Log.d(TAG, "Slot '${slot.label}' update success: $finalSteps steps")
                    sendNotification(finalSteps, "${slot.label}步数已更新")
                },
                onFailure = { err ->
                    Log.e(TAG, "Slot '${slot.label}' update failed: ${err.message}")
                    if (err.message?.contains("重新登录") == true) {
                        zeppLife.logout()
                    }
                }
            )

            // 调度下个时段（无论本次是否成功）
            val scheduler = StepScheduler(applicationContext)
            scheduler.scheduleNextSlot(slotId)

            if (result.isSuccess) Result.success() else Result.retry()
        } catch (e: Exception) {
            Log.e(TAG, "Step update error", e)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    /**
     * 缓增模式：生成多个时间点的步数条目并批量上传
     */
    private suspend fun uploadGradual(
        generator: StepGenerator,
        zeppLife: ZeppLifeManager,
        slot: SlotConfig
    ): kotlin.Result<String> {
        val today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString()
        val entries = generator.generateGradualEntries(
            slot.steps, slot.hour, slot.minute,
            slot.gradualEndHour, slot.gradualEndMinute
        )
        val stepEntries = entries.map { (time, steps) ->
            ZeppLifeManager.StepEntry(steps = steps, time = "$today $time")
        }

        // 更新 todaySteps 为最终步数
        val finalSteps = entries.lastOrNull()?.second ?: slot.steps
        generator.setManualSteps(finalSteps)

        Log.d(TAG, "Gradual upload: ${entries.size} entries, target=${slot.steps}")
        return zeppLife.uploadSteps(stepEntries)
    }

    private fun sendNotification(steps: Int, title: String) {
        try {
            val notification = android.app.Notification.Builder(
                applicationContext,
                WeChatNoStepApp.CHANNEL_ID
            )
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText("当前步数: ${String.format("%,d", steps)} 步")
                .setAutoCancel(true)
                .build()

            val manager = applicationContext
                .getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            manager.notify(1001, notification)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send notification", e)
        }
    }
}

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
        val slot = inputData.getString("slot") ?: "morning"
        Log.d(TAG, "Step update worker started for slot: $slot")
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

            // 检查该时段是否已更新
            when (slot) {
                "morning" -> {
                    if (settings.morningDone) {
                        Log.d(TAG, "Morning already done today")
                        return Result.success()
                    }
                }
                "afternoon" -> {
                    if (settings.afternoonDone) {
                        Log.d(TAG, "Afternoon already done today")
                        return Result.success()
                    }
                }
            }

            val generator = StepGenerator(settings)
            val zeppLife = ZeppLifeManager(settings)
            val result: kotlin.Result<String>

            when (slot) {
                "morning" -> {
                    if (settings.morningGradual) {
                        result = uploadGradual(
                            generator, zeppLife,
                            settings.morningSteps,
                            settings.morningHour, settings.morningMinute,
                            settings.morningGradualEndHour, settings.morningGradualEndMinute
                        )
                    } else {
                        val steps = generator.generateMorningSteps()
                        result = zeppLife.uploadSteps(steps)
                    }
                }
                "afternoon" -> {
                    if (settings.afternoonGradual) {
                        result = uploadGradual(
                            generator, zeppLife,
                            settings.afternoonSteps,
                            settings.afternoonHour, settings.afternoonMinute,
                            settings.afternoonGradualEndHour, settings.afternoonGradualEndMinute
                        )
                    } else {
                        val steps = generator.generateAfternoonSteps()
                        result = zeppLife.uploadSteps(steps)
                    }
                }
                else -> {
                    val steps = generator.generateMorningSteps()
                    result = zeppLife.uploadSteps(steps)
                }
            }

            result.fold(
                onSuccess = {
                    // 上传成功后才标记该时段已完成
                    when (slot) {
                        "morning" -> settings.morningDone = true
                        "afternoon" -> settings.afternoonDone = true
                    }
                    val finalSteps = settings.todaySteps
                    Log.d(TAG, "Step update success: $finalSteps steps")
                    sendNotification(finalSteps, when (slot) {
                        "morning" -> "上午步数已更新"
                        "afternoon" -> "下午步数已更新"
                        else -> "步数已更新"
                    })
                },
                onFailure = { err ->
                    Log.e(TAG, "Step update failed: ${err.message}")
                    if (err.message?.contains("重新登录") == true) {
                        zeppLife.logout()
                    }
                }
            )

            // 调度下一次（无论本次是否成功，都推进调度避免卡死）
            val scheduler = StepScheduler(applicationContext)
            when (slot) {
                "morning" -> scheduler.scheduleAfternoon()
                "afternoon" -> scheduler.scheduleNextMorning()
            }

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
        targetSteps: Int,
        startHour: Int, startMinute: Int,
        endHour: Int, endMinute: Int
    ): kotlin.Result<String> {
        val today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString()
        val entries = generator.generateGradualEntries(
            targetSteps, startHour, startMinute, endHour, endMinute
        )
        val stepEntries = entries.map { (time, steps) ->
            ZeppLifeManager.StepEntry(steps = steps, time = "$today $time")
        }

        // 更新 todaySteps 为最终步数
        val finalSteps = entries.lastOrNull()?.second ?: targetSteps
        generator.setManualSteps(finalSteps)

        Log.d(TAG, "Gradual upload: ${entries.size} entries, target=$targetSteps")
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

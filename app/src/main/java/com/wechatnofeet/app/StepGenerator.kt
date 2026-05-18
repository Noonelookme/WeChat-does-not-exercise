package com.wechatnofeet.app

import kotlin.math.roundToInt
import kotlin.random.Random

class StepGenerator(private val settings: SettingsManager) {

    /**
     * 生成指定步数（带 ±5% 随机波动）
     */
    fun generateSteps(target: Int): Int {
        val variation = (target * 0.05).roundToInt().coerceAtLeast(1)
        return Random.nextInt(target - variation, target + variation + 1)
            .coerceAtLeast(1)
    }

    /**
     * 生成上午步数
     */
    fun generateMorningSteps(): Int {
        settings.resetDailyState()
        val steps = generateSteps(settings.morningSteps)
        settings.todaySteps = steps
        settings.morningDone = true
        settings.totalDays = settings.totalDays + 1
        return steps
    }

    /**
     * 追加下午步数（在上午基础上追加设定的步数）
     */
    fun generateAfternoonSteps(): Int {
        settings.resetDailyState()
        val additional = generateSteps(settings.afternoonSteps)
        val total = settings.todaySteps + additional
        settings.todaySteps = total
        settings.afternoonDone = true
        return total
    }

    /**
     * 为缓增模式生成多个时间点的步数条目
     * 从 startMinute 到 endMinute，步数从 0 逐渐增加到 target
     * 返回 (time, steps) 列表
     */
    fun generateGradualEntries(
        target: Int,
        startHour: Int, startMinute: Int,
        endHour: Int, endMinute: Int
    ): List<Pair<String, Int>> {
        val startTotal = startHour * 60 + startMinute
        val endTotal = endHour * 60 + endMinute
        val totalMinutes = endTotal - startTotal

        if (totalMinutes <= 0) return listOf(formatTime(startHour, startMinute) to target)

        // 每段间隔 ~15 分钟，最少 2 段，最多 8 段
        val segmentCount = (totalMinutes / 15).coerceIn(2, 8)
        val interval = totalMinutes / segmentCount

        return (0..segmentCount).map { i ->
            val minutes = startTotal + interval * i
            val h = minutes / 60
            val m = minutes % 60
            val ratio = i.toDouble() / segmentCount
            val steps = (target * ratio).roundToInt().coerceAtLeast(if (i == 0) 0 else 1)
            formatTime(h, m) to steps
        }
    }

    private fun formatTime(h: Int, m: Int): String =
        String.format("%02d:%02d:00", h, m)

    val todaySteps: Int
        get() = settings.todaySteps

    /**
     * 纯粹按指定步数生成并更新今日总计（用于手动输入）
     */
    fun setManualSteps(steps: Int): Int {
        settings.resetDailyState()
        settings.todaySteps = steps
        return steps
    }
}

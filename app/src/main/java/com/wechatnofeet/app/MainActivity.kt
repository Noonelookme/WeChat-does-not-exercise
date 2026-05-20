package com.wechatnofeet.app

import android.app.TimePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID

class MainActivity : ComponentActivity() {

    private lateinit var settings: SettingsManager
    private lateinit var generator: StepGenerator
    private lateinit var scheduler: StepScheduler
    private lateinit var zeppLifeManager: ZeppLifeManager

    private lateinit var tvTodaySteps: TextView
    private lateinit var tvNextSlotRun: TextView
    private lateinit var tvTotalDays: TextView
    private lateinit var switchEnabled: MaterialSwitch

    // 运行日
    private val dayToggleIds = intArrayOf(
        R.id.toggleMon, R.id.toggleTue, R.id.toggleWed,
        R.id.toggleThu, R.id.toggleFri, R.id.toggleSat, R.id.toggleSun
    )

    // 时段
    private lateinit var layoutSlotsContainer: LinearLayout
    private lateinit var btnAddSlot: MaterialButton
    private val slotViewList = mutableListOf<View>()

    // 手动输入
    private lateinit var etManualSteps: EditText

    private lateinit var btnSave: MaterialButton
    private lateinit var btnManualUpdate: MaterialButton

    // Zepp Life views
    private lateinit var etZeppAccount: TextInputEditText
    private lateinit var etZeppPassword: TextInputEditText
    private lateinit var tvZeppStatus: TextView
    private lateinit var btnZeppLogin: MaterialButton
    private lateinit var btnZeppLogout: MaterialButton
    private lateinit var switchProxyMode: MaterialSwitch
    private lateinit var switchManualToken: MaterialSwitch
    private lateinit var layoutManualToken: View
    private lateinit var etLoginToken: TextInputEditText
    private lateinit var etAppToken: TextInputEditText
    private lateinit var btnSaveToken: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        settings = SettingsManager(this)
        generator = StepGenerator(settings)
        scheduler = StepScheduler(this)
        zeppLifeManager = ZeppLifeManager(settings)

        initViews()
        loadSettings()
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun initViews() {
        // 运行日按钮点击切换
        for (id in dayToggleIds) {
            findViewById<TextView>(id).setOnClickListener { v ->
                val btn = v as TextView
                btn.isSelected = !btn.isSelected
                updateDayButtonStyle(btn)
            }
        }

        tvTodaySteps = findViewById(R.id.tvTodaySteps)
        tvNextSlotRun = findViewById(R.id.tvNextSlotRun)
        tvTotalDays = findViewById(R.id.tvTotalDays)
        switchEnabled = findViewById(R.id.switchEnabled)

        // 时段容器
        layoutSlotsContainer = findViewById(R.id.layoutSlotsContainer)
        btnAddSlot = findViewById(R.id.btnAddSlot)


        // 手动
        etManualSteps = findViewById(R.id.etManualSteps)

        btnSave = findViewById(R.id.btnSave)
        btnManualUpdate = findViewById(R.id.btnManualUpdate)

        etZeppAccount = findViewById(R.id.etZeppAccount)
        etZeppPassword = findViewById(R.id.etZeppPassword)
        tvZeppStatus = findViewById(R.id.tvZeppStatus)
        btnZeppLogin = findViewById(R.id.btnZeppLogin)
        btnZeppLogout = findViewById(R.id.btnZeppLogout)
        switchProxyMode = findViewById(R.id.switchProxyMode)
        switchManualToken = findViewById(R.id.switchManualToken)
        layoutManualToken = findViewById(R.id.layoutManualToken)
        etLoginToken = findViewById(R.id.etLoginToken)
        etAppToken = findViewById(R.id.etAppToken)
        btnSaveToken = findViewById(R.id.btnSaveToken)

        // 添加时段
        btnAddSlot.setOnClickListener {
            var maxNum = 0
            for (row in slotViewList) {
                val etLabel = row.findViewById<EditText>(R.id.etSlotLabel)
                val text = etLabel.text?.toString()?.trim() ?: ""
                if (text.startsWith("时段")) {
                    val numStr = text.removePrefix("时段")
                    val n = parseChineseNum(numStr) ?: numStr.toIntOrNull() ?: 0
                    if (n > maxNum) maxNum = n
                }
            }
            addSlotRow(SlotConfig(
                id = UUID.randomUUID().toString(),
                label = "时段${toChineseNum(maxNum + 1)}",
                hour = 8,
                minute = 0,
                steps = 1000
            ))
        }

        btnSave.setOnClickListener { saveSettings() }
        btnManualUpdate.setOnClickListener { manualUpdate() }
        btnZeppLogin.setOnClickListener { zeppLogin() }
        btnZeppLogout.setOnClickListener { zeppLogout() }

        switchProxyMode.setOnCheckedChangeListener { _, isChecked ->
            settings.zeppLifeUseProxy = isChecked
            if (isChecked) {
                switchManualToken.isChecked = false
                layoutManualToken.visibility = View.GONE
            }
        }

        switchManualToken.setOnCheckedChangeListener { _, isChecked ->
            layoutManualToken.visibility = if (isChecked) View.VISIBLE else View.GONE
            if (isChecked && settings.zeppLifeManualToken) {
                etLoginToken.setText(settings.zeppLifeLoginToken)
                etAppToken.setText(settings.zeppLifeAppToken)
            }
        }

        btnSaveToken.setOnClickListener {
            val loginToken = etLoginToken.text?.toString()?.trim() ?: ""
            val appToken = etAppToken.text?.toString()?.trim() ?: ""
            if (loginToken.isBlank()) {
                Toast.makeText(this, "请输入 login_token", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            settings.zeppLifeLoginToken = loginToken
            settings.zeppLifeAppToken = appToken
            settings.zeppLifeManualToken = true
            settings.zeppLifeAccount = "手动 Token"
            updateZeppStatus()
            Toast.makeText(this, "Token 已保存，可开始上传步数", Toast.LENGTH_LONG).show()
        }

        switchEnabled.setOnCheckedChangeListener { _, isChecked ->
            settings.enabled = isChecked
            if (isChecked) scheduler.reschedule() else scheduler.cancel()
            refreshStatus()
        }
    }

    private fun addSlotRow(slot: SlotConfig) {
        val inflater = LayoutInflater.from(this)
        val row = inflater.inflate(R.layout.item_slot, layoutSlotsContainer, false)
        row.tag = slot.id  // 存储 ID 以跟踪

        val etLabel = row.findViewById<EditText>(R.id.etSlotLabel)
        val btnTime = row.findViewById<MaterialButton>(R.id.btnSlotTime)
        val etSteps = row.findViewById<EditText>(R.id.etSlotSteps)
        val switchGradual = row.findViewById<MaterialSwitch>(R.id.switchSlotGradual)
        val layoutGradualEnd = row.findViewById<View>(R.id.layoutSlotGradualEnd)
        val btnGradualEnd = row.findViewById<MaterialButton>(R.id.btnSlotGradualEnd)
        val btnDelete = row.findViewById<MaterialButton>(R.id.btnDeleteSlot)

        // 填充数据
        etLabel.setText(slot.label)
        btnTime.text = String.format("%02d:%02d", slot.hour, slot.minute)
        etSteps.setText(slot.steps.toString())
        switchGradual.isChecked = slot.gradual
        btnGradualEnd.text = String.format("%02d:%02d", slot.gradualEndHour, slot.gradualEndMinute)
        layoutGradualEnd.visibility = if (slot.gradual) View.VISIBLE else View.GONE

        // 时间选择
        btnTime.setOnClickListener {
            val h = slot.hour
            val m = slot.minute
            TimePickerDialog(this, { _, hour, minute ->
                btnTime.text = String.format("%02d:%02d", hour, minute)
            }, h, m, true).show()
        }

        // 缓增开关
        switchGradual.setOnCheckedChangeListener { _, isChecked ->
            layoutGradualEnd.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        // 缓增结束时间
        btnGradualEnd.setOnClickListener {
            TimePickerDialog(this, { _, hour, minute ->
                btnGradualEnd.text = String.format("%02d:%02d", hour, minute)
            }, slot.gradualEndHour, slot.gradualEndMinute, true).show()
        }

        // 删除
        btnDelete.setOnClickListener {
            layoutSlotsContainer.removeView(row)
            slotViewList.remove(row)
        }

        layoutSlotsContainer.addView(row)
        slotViewList.add(row)
    }

    private fun loadSettings() {
        switchEnabled.isChecked = settings.enabled

        // 加载运行日
        val days = settings.runDays
        for (i in 0..6) {
            val button = findViewById<TextView>(dayToggleIds[i])
            button.isSelected = (days and (1 shl i)) != 0
            updateDayButtonStyle(button)
        }

        // 加载时段
        layoutSlotsContainer.removeAllViews()
        slotViewList.clear()
        for (slot in settings.slots.sortedBy { it.hour * 60 + it.minute }) {
            addSlotRow(slot)
        }

        // Zepp Life
        if (settings.zeppLifeAccount.isNotBlank() && !settings.zeppLifeManualToken) {
            etZeppAccount.setText(settings.zeppLifeAccount)
        }
        switchProxyMode.isChecked = settings.zeppLifeUseProxy
        switchManualToken.isChecked = settings.zeppLifeManualToken
        layoutManualToken.visibility = if (settings.zeppLifeManualToken) View.VISIBLE else View.GONE
        if (settings.zeppLifeManualToken) {
            etLoginToken.setText(settings.zeppLifeLoginToken)
            etAppToken.setText(settings.zeppLifeAppToken)
            etZeppAccount.isEnabled = false
            etZeppPassword.isEnabled = false
        }
        updateZeppStatus()
    }

    private fun refreshStatus() {
        val steps = generator.todaySteps
        tvTodaySteps.text = NumberFormat.getNumberInstance(Locale.CHINA)
            .format(if (steps > 0) steps else 0)

        tvTotalDays.text = "${settings.totalDays} 天"

        if (settings.enabled) {
            val info = scheduler.nextSlotInfo
            tvNextSlotRun.text = if (info != null) "${info.first} ${info.second}" else "全部已完成"
        } else {
            tvNextSlotRun.text = "已暂停"
        }
    }

    // ===================== 中文数字转换 =====================
    private fun toChineseNum(n: Int): String {
        val digits = arrayOf("零", "一", "二", "三", "四", "五", "六", "七", "八", "九")
        return when {
            n in 1..9 -> digits[n]
            n == 10 -> "十"
            n in 11..19 -> "十${digits[n - 10]}"
            n % 10 == 0 -> "${digits[n / 10]}十"
            n in 21..99 -> "${digits[n / 10]}十${digits[n % 10]}"
            else -> n.toString()
        }
    }

    private fun parseChineseNum(s: String): Int? {
        if (s.isEmpty()) return null
        val digits = mapOf(
            '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5,
            '六' to 6, '七' to 7, '八' to 8, '九' to 9, '十' to 10
        )
        if (s.length == 1 && s[0] in digits) return digits[s[0]]?.let { if (it == 10) 10 else it }
        if (s.startsWith("十") && s.length == 2) { // 十一 ~ 十九
            val second = digits[s[1]] ?: return null
            return 10 + second
        }
        if (s.length == 2 && s[1] == '十') { // 二十、三十...
            val first = digits[s[0]] ?: return null
            return first * 10
        }
        if (s.length == 3) { // 二十一 ~ 九十九
            val tens = digits[s[0]] ?: return null
            if (s[1] != '十') return null
            val ones = digits[s[2]] ?: return null
            return tens * 10 + ones
        }
        return null
    }

    private fun updateDayButtonStyle(btn: TextView) {
        if (btn.isSelected) {
            btn.setBackgroundColor(0xFF4CAF50.toInt())
            btn.setTextColor(0xFFFFFFFF.toInt())
        } else {
            btn.setBackgroundColor(0xFFE0E0E0.toInt())
            btn.setTextColor(0xFF333333.toInt())
        }
    }

    private fun updateZeppStatus() {
        if (settings.isZeppLifeLoggedIn) {
            tvZeppStatus.text = "已登录: ${settings.zeppLifeAccount}"
            tvZeppStatus.setTextColor(0xFF4CAF50.toInt())
            btnZeppLogin.isEnabled = false
            btnZeppLogout.isEnabled = true
            etZeppAccount.isEnabled = false
            etZeppPassword.isEnabled = false
        } else {
            tvZeppStatus.text = "未登录"
            tvZeppStatus.setTextColor(0xFFF44336.toInt())
            btnZeppLogin.isEnabled = true
            btnZeppLogout.isEnabled = false
            etZeppAccount.isEnabled = true
            etZeppPassword.isEnabled = true
        }
    }

    private fun collectSlotsFromUi(): List<SlotConfig> {
        return slotViewList.map { row ->
            val id = row.tag as? String ?: UUID.randomUUID().toString()
            val etLabel = row.findViewById<EditText>(R.id.etSlotLabel)
            val btnTime = row.findViewById<MaterialButton>(R.id.btnSlotTime)
            val etSteps = row.findViewById<EditText>(R.id.etSlotSteps)
            val switchGradual = row.findViewById<MaterialSwitch>(R.id.switchSlotGradual)
            val btnGradualEnd = row.findViewById<MaterialButton>(R.id.btnSlotGradualEnd)

            val timeText = btnTime.text.toString()
            val parts = timeText.split(":")
            val hour = parts.getOrNull(0)?.toIntOrNull() ?: 8
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0

            val gradText = btnGradualEnd.text.toString()
            val gradParts = gradText.split(":")
            val gradHour = gradParts.getOrNull(0)?.toIntOrNull() ?: 9
            val gradMin = gradParts.getOrNull(1)?.toIntOrNull() ?: 0

            SlotConfig(
                id = id,
                label = etLabel.text?.toString()?.takeIf { it.isNotBlank() } ?: "时段",
                hour = hour,
                minute = minute,
                steps = etSteps.text.toString().toIntOrNull()?.coerceIn(1, 50000) ?: 1000,
                gradual = switchGradual.isChecked,
                gradualEndHour = gradHour,
                gradualEndMinute = gradMin,
                enabled = true
            )
        }
    }

    private fun saveSettings() {
        if (!settings.isZeppLifeLoggedIn) {
            Toast.makeText(this, "请先登录 Zepp Life 账号", Toast.LENGTH_SHORT).show()
            return
        }

        if (slotViewList.isEmpty()) {
            Toast.makeText(this, "请至少添加一个时段", Toast.LENGTH_SHORT).show()
            return
        }

        // 保存运行日
        var days = 0
        for (i in 0..6) {
            val button = findViewById<TextView>(dayToggleIds[i])
            if (button.isSelected) {
                days = days or (1 shl i)
            }
        }
        settings.runDays = days

        // 保存时段（按时段时间排序，确保调度顺序正确）
        settings.slots = collectSlotsFromUi().sortedBy { it.hour * 60 + it.minute }

        // 重载 UI 显示排序后的时段
        // 重载 UI 显示排序后的时段
        layoutSlotsContainer.removeAllViews()
        slotViewList.clear()
        for (slot in settings.slots) {
            addSlotRow(slot)
        }

        settings.resetAllSlotDone()
        scheduler.reschedule()
        Toast.makeText(this, "设置已保存", Toast.LENGTH_LONG).show()
        refreshStatus()
    }

    private fun zeppLogin() {
        if (switchManualToken.isChecked) {
            val loginToken = etLoginToken.text?.toString()?.trim() ?: ""
            val appToken = etAppToken.text?.toString()?.trim() ?: ""
            if (loginToken.isBlank()) {
                Toast.makeText(this, "请先在上方填入 login_token", Toast.LENGTH_SHORT).show()
                return
            }
            settings.zeppLifeLoginToken = loginToken
            settings.zeppLifeAppToken = appToken
            settings.zeppLifeManualToken = true
            settings.zeppLifeAccount = "手动 Token"
            updateZeppStatus()
            Toast.makeText(this, "Token 已保存，点击保存设置后即可使用", Toast.LENGTH_LONG).show()
            return
        }

        val account = etZeppAccount.text?.toString()?.trim() ?: ""
        val password = etZeppPassword.text?.toString() ?: ""

        if (account.isBlank() || password.isBlank()) {
            Toast.makeText(this, "请输入账号和密码", Toast.LENGTH_SHORT).show()
            return
        }

        btnZeppLogin.isEnabled = false
        btnZeppLogin.text = "登录中..."
        tvZeppStatus.text = "正在登录..."

        lifecycleScope.launch {
            val result = zeppLifeManager.login(account, password)
            result.fold(
                onSuccess = { msg ->
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    updateZeppStatus()
                    if (!settings.zeppLifeUseProxy) {
                        autoUploadAfterLogin()
                    }
                },
                onFailure = { err ->
                    Toast.makeText(this@MainActivity, "失败: ${err.message}", Toast.LENGTH_LONG).show()
                    tvZeppStatus.text = "登录失败: ${err.message}"
                    tvZeppStatus.setTextColor(0xFFF44336.toInt())
                }
            )
            btnZeppLogin.isEnabled = true
            btnZeppLogin.text = "登录"
        }
    }

    private suspend fun autoUploadAfterLogin() {
        try {
            settings.resetDailyState()
            val slots = settings.slots.filter { it.enabled }
            if (slots.isEmpty()) return
            val steps = generator.generateSlotSteps(slots.first().steps)
            settings.setSlotDone(slots.first().id, true)
            val result = zeppLifeManager.uploadSteps(steps)
            result.fold(
                onSuccess = {
                    Toast.makeText(this@MainActivity, "已同步 $steps 步", Toast.LENGTH_SHORT).show()
                },
                onFailure = { }
            )
            refreshStatus()
        } catch (_: Exception) { }
    }

    private fun zeppLogout() {
        zeppLifeManager.logout()
        settings.zeppLifeManualToken = false
        settings.zeppLifeUseProxy = false
        settings.zeppLifeAccount = ""
        etZeppAccount.setText("")
        etZeppPassword.setText("")
        etLoginToken.setText("")
        etAppToken.setText("")
        switchManualToken.isChecked = false
        switchProxyMode.isChecked = false
        layoutManualToken.visibility = View.GONE
        etZeppAccount.isEnabled = true
        etZeppPassword.isEnabled = true
        updateZeppStatus()
        Toast.makeText(this, "已退出登录", Toast.LENGTH_SHORT).show()
    }

    private fun manualUpdate() {
        if (!settings.isZeppLifeLoggedIn) {
            Toast.makeText(this, "请先登录 Zepp Life 账号", Toast.LENGTH_SHORT).show()
            return
        }

        val manualInput = etManualSteps.text.toString().toIntOrNull()
        if (manualInput != null && (manualInput < 1 || manualInput > 99999)) {
            Toast.makeText(this, "请输入 1-99999 之间的步数", Toast.LENGTH_SHORT).show()
            return
        }

        btnManualUpdate.isEnabled = false
        btnManualUpdate.text = "更新中..."

        lifecycleScope.launch {
            try {
                settings.resetDailyState()

                if (manualInput != null) {
                    // 手动指定步数
                    generator.setManualSteps(manualInput)
                    val result = zeppLifeManager.uploadSteps(manualInput)
                    result.fold(
                        onSuccess = {
                            Toast.makeText(this@MainActivity, "已同步 ${NumberFormat.getNumberInstance(Locale.CHINA).format(manualInput)} 步", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            if (err.message?.contains("重新登录") == true) {
                                zeppLifeManager.logout()
                                updateZeppStatus()
                            }
                            Toast.makeText(this@MainActivity, "同步失败: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    )
                } else {
                    // 按当前时段逻辑：找第一个未完成的时段
                    val enabledSlots = settings.slots.filter { it.enabled }
                    val slot = enabledSlots.firstOrNull { !settings.isSlotDone(it.id) }
                        ?: enabledSlots.firstOrNull()

                    if (slot != null) {
                        val steps = generator.generateSlotSteps(slot.steps)
                        val result = zeppLifeManager.uploadSteps(steps)
                        result.fold(
                            onSuccess = {
                                settings.setSlotDone(slot.id, true)
                                Toast.makeText(this@MainActivity, "${slot.label}已同步 ${NumberFormat.getNumberInstance(Locale.CHINA).format(steps)} 步", Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { err ->
                                if (err.message?.contains("重新登录") == true) {
                                    zeppLifeManager.logout()
                                    updateZeppStatus()
                                }
                                Toast.makeText(this@MainActivity, "同步失败: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                        )
                    } else {
                        Toast.makeText(this@MainActivity, "没有可用的时段配置", Toast.LENGTH_SHORT).show()
                    }
                }

                refreshStatus()
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "更新失败: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
            btnManualUpdate.isEnabled = true
            btnManualUpdate.text = "立即更新步数"
        }
    }
}

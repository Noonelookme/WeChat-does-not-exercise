package com.wechatnofeet.app

import android.app.TimePickerDialog
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import android.widget.TextView
import android.widget.EditText
import android.widget.LinearLayout
import android.view.View
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

class MainActivity : ComponentActivity() {

    private lateinit var settings: SettingsManager
    private lateinit var generator: StepGenerator
    private lateinit var scheduler: StepScheduler
    private lateinit var zeppLifeManager: ZeppLifeManager

    private lateinit var tvTodaySteps: TextView
    private lateinit var tvMorningRun: TextView
    private lateinit var tvAfternoonRun: TextView
    private lateinit var tvTotalDays: TextView
    private lateinit var switchEnabled: MaterialSwitch

    // 上午设置
    private lateinit var btnMorningTime: MaterialButton
    private lateinit var etMorningSteps: EditText
    private lateinit var switchMorningGradual: MaterialSwitch
    private lateinit var btnMorningGradualEnd: MaterialButton
    private lateinit var layoutMorningGradual: View

    // 下午设置
    private lateinit var btnAfternoonTime: MaterialButton
    private lateinit var etAfternoonSteps: EditText
    private lateinit var switchAfternoonGradual: MaterialSwitch
    private lateinit var btnAfternoonGradualEnd: MaterialButton
    private lateinit var layoutAfternoonGradual: View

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

    // 代理模式
    private lateinit var switchProxyMode: MaterialSwitch

    // 手动 Token 视图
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

    private fun initViews() {
        tvTodaySteps = findViewById(R.id.tvTodaySteps)
        tvMorningRun = findViewById(R.id.tvMorningRun)
        tvAfternoonRun = findViewById(R.id.tvAfternoonRun)
        tvTotalDays = findViewById(R.id.tvTotalDays)
        switchEnabled = findViewById(R.id.switchEnabled)

        // 上午
        btnMorningTime = findViewById(R.id.btnMorningTime)
        etMorningSteps = findViewById(R.id.etMorningSteps)
        switchMorningGradual = findViewById(R.id.switchMorningGradual)
        btnMorningGradualEnd = findViewById(R.id.btnMorningGradualEnd)
        layoutMorningGradual = findViewById(R.id.layoutMorningGradual)

        // 下午
        btnAfternoonTime = findViewById(R.id.btnAfternoonTime)
        etAfternoonSteps = findViewById(R.id.etAfternoonSteps)
        switchAfternoonGradual = findViewById(R.id.switchAfternoonGradual)
        btnAfternoonGradualEnd = findViewById(R.id.btnAfternoonGradualEnd)
        layoutAfternoonGradual = findViewById(R.id.layoutAfternoonGradual)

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

        // 上午时间选择
        btnMorningTime.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                settings.morningHour = h
                settings.morningMinute = m
                btnMorningTime.text = String.format("%02d:%02d", h, m)
            }, settings.morningHour, settings.morningMinute, true).show()
        }

        // 上午缓增结束时间
        btnMorningGradualEnd.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                settings.morningGradualEndHour = h
                settings.morningGradualEndMinute = m
                btnMorningGradualEnd.text = String.format("%02d:%02d", h, m)
            }, settings.morningGradualEndHour, settings.morningGradualEndMinute, true).show()
        }

        // 上午缓增开关
        switchMorningGradual.setOnCheckedChangeListener { _, isChecked ->
            layoutMorningGradual.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        // 下午时间选择
        btnAfternoonTime.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                settings.afternoonHour = h
                settings.afternoonMinute = m
                btnAfternoonTime.text = String.format("%02d:%02d", h, m)
            }, settings.afternoonHour, settings.afternoonMinute, true).show()
        }

        // 下午缓增结束时间
        btnAfternoonGradualEnd.setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                settings.afternoonGradualEndHour = h
                settings.afternoonGradualEndMinute = m
                btnAfternoonGradualEnd.text = String.format("%02d:%02d", h, m)
            }, settings.afternoonGradualEndHour, settings.afternoonGradualEndMinute, true).show()
        }

        // 下午缓增开关
        switchAfternoonGradual.setOnCheckedChangeListener { _, isChecked ->
            layoutAfternoonGradual.visibility = if (isChecked) View.VISIBLE else View.GONE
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

    private fun loadSettings() {
        switchEnabled.isChecked = settings.enabled

        // 上午
        btnMorningTime.text = String.format("%02d:%02d", settings.morningHour, settings.morningMinute)
        etMorningSteps.setText(settings.morningSteps.toString())
        switchMorningGradual.isChecked = settings.morningGradual
        btnMorningGradualEnd.text = String.format("%02d:%02d", settings.morningGradualEndHour, settings.morningGradualEndMinute)
        layoutMorningGradual.visibility = if (settings.morningGradual) View.VISIBLE else View.GONE

        // 下午
        btnAfternoonTime.text = String.format("%02d:%02d", settings.afternoonHour, settings.afternoonMinute)
        etAfternoonSteps.setText(settings.afternoonSteps.toString())
        switchAfternoonGradual.isChecked = settings.afternoonGradual
        btnAfternoonGradualEnd.text = String.format("%02d:%02d", settings.afternoonGradualEndHour, settings.afternoonGradualEndMinute)
        layoutAfternoonGradual.visibility = if (settings.afternoonGradual) View.VISIBLE else View.GONE

        // Zepp Life
        if (settings.zeppLifeAccount.isNotBlank() && !settings.zeppLifeManualToken) {
            etZeppAccount.setText(settings.zeppLifeAccount)
        }
        // 代理模式
        switchProxyMode.isChecked = settings.zeppLifeUseProxy

        // 手动 Token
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
            val mr = scheduler.morningRunTime
            tvMorningRun.text = if (settings.morningDone) "已完成" else (mr ?: "--:--")
            val ar = scheduler.afternoonRunTime
            tvAfternoonRun.text = if (settings.afternoonDone) "已完成" else (ar ?: "--:--")
        } else {
            tvMorningRun.text = "已暂停"
            tvAfternoonRun.text = "已暂停"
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

    private fun saveSettings() {
        if (!settings.isZeppLifeLoggedIn) {
            Toast.makeText(this, "请先登录 Zepp Life 账号", Toast.LENGTH_SHORT).show()
            return
        }

        // 从 UI 保存设置
        val mSteps = etMorningSteps.text.toString().toIntOrNull() ?: 1000
        settings.morningSteps = mSteps.coerceIn(1, 50000)
        settings.morningGradual = switchMorningGradual.isChecked

        val aSteps = etAfternoonSteps.text.toString().toIntOrNull() ?: 1000
        settings.afternoonSteps = aSteps.coerceIn(1, 50000)
        settings.afternoonGradual = switchAfternoonGradual.isChecked

        scheduler.reschedule()
        Toast.makeText(this, "设置已保存", Toast.LENGTH_LONG).show()
        refreshStatus()
    }

    private fun zeppLogin() {
        // 手动 Token 模式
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
            val steps = generator.generateSteps(settings.morningSteps)
            settings.todaySteps = steps
            settings.morningDone = true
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

        // 读取手动输入的步数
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
                    // 无手动输入，按当前时段逻辑
                    val steps: Int
                    val slotLabel: String
                    when {
                        !settings.morningDone -> {
                            steps = generator.generateMorningSteps()
                            slotLabel = "上午"
                        }
                        !settings.afternoonDone -> {
                            steps = generator.generateAfternoonSteps()
                            slotLabel = "下午"
                        }
                        else -> {
                            steps = generator.generateSteps(settings.morningSteps)
                            settings.todaySteps += steps
                            slotLabel = "追加"
                        }
                    }

                    val result = zeppLifeManager.uploadSteps(steps)
                    result.fold(
                        onSuccess = {
                            Toast.makeText(this@MainActivity, "${slotLabel}已同步 ${NumberFormat.getNumberInstance(Locale.CHINA).format(steps)} 步", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            if (err.message?.contains("重新登录") == true) {
                                zeppLifeManager.logout()
                                updateZeppStatus()
                            }
                            Toast.makeText(this@MainActivity, "同步失败: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    )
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

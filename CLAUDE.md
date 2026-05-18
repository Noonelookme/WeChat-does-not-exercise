# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目

- **项目名**: 微信不运动 — Android App，自动生成递增步数并通过 Zepp Life API 上传，同步到微信运动
- **技术栈**: Kotlin, Android (minSdk 26, targetSdk 34), OkHttp, WorkManager
- **手机适配**: 小米/Redmi MIUI/HyperOS（未 root）

## 核心架构

```
StepGenerator (递增步数算法)
    → StepUpdateWorker (WorkManager 定时执行)
        → ZeppLifeManager (调用 Huami API 上传步数)
            → Zepp Life App (数据同步)
                → 微信运动
```

## 关键文件

| 文件 | 功能 |
|------|------|
| `MainActivity.kt` | 主界面：Zepp Life 登录、时间设置、手动更新 |
| `StepGenerator.kt` | 递增步数算法，每日 +50~200，上限 15000，±10% 波动 |
| `StepScheduler.kt` | 基于 WorkManager 的每日定时调度 |
| `StepUpdateWorker.kt` | 后台执行：生成步数 → Zepp Life API 上传 |
| `ZeppLifeManager.kt` | Huami/Zepp Life 登录 + 步数上传 API |
| `SettingsManager.kt` | SharedPreferences 存储所有配置和登录状态 |
| `BootReceiver.kt` | 开机后重新调度每日任务 |

## Zepp Life API

- **登录**: `POST https://account.huami.com/v2/client/login`
- **上传步数**: `POST https://api-mifit.huami.com/v1/data/step_data.json`
- **密码加密**: `base64(xor(base64(password), key="23D7B8E9A1F4C6B0"))`
- **认证方式**: Bearer token + apptoken

## 构建与运行

用 Android Studio 打开项目根目录 → 等待 Gradle 同步 → Run。

## 用户操作流程

1. 安装 Zepp Life App → 注册账号 → 绑定微信（我的→设置→第三方账号管理）
2. 在本 App 中登录同一 Zepp Life 账号
3. 设置每日更新时间（默认 20:00）
4. 开启自动更新 → WorkManager 每天定时执行
5. 生成的步数自动上传到 Zepp Life → 同步到微信运动

## 会话持久化

每次会话结束时，将本次进展追加到 `memory/project-wechat-no-step.md`。

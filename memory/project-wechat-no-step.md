# 微信不运动 项目记录

## 2026-05-20 会话

### 代理模式上传修复
- 135top.com 的 step.php 是增量累加步数，不符合需求（用户要求绝对设置）
- 修改 `proxyUpload()`：保留 135top.com 登录获取 token，上传改为直调 Zepp Life 官方 API（`api-mifit-cn.zepp.com/v1/data/step_data.json`）
- 删除未使用的 `PROXY_STEP_URL` 常量

### 自动更新 Bug 修复
- `StepGenerator.generateMorningSteps()` 和 `generateAfternoonSteps()` 在上传前就设了 `morningDone`/`afternoonDone`，导致上传失败后重试时跳过
- 修复：移除 StepGenerator 中的 done 标记设置，移到 StepUpdateWorker 中上传成功后才设置
- `StepScheduler.reschedule()` 在周末直接返回不做任何调度
- 修复：周末时调用 `scheduleNextMorning()` 调度到下周一

### GitHub 推送
- 清理个人信息（.idea/workspace.xml 中的设备序列号）
- 完善 .gitignore（排除 build/ .idea/ .gradle/ .claude/ local.properties）
- 推送到 github.com/Noonelookme/WeChat-does-not-exercise

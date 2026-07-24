# 2026-07-23 工程验证证据

- `rk-agent-home.png`：RK3576 Agent 首页与显式患者／牙医说话入口。
- `rk-agent-listening.png`：RK 采音状态。
- `rk-agent-result.png`：模拟最终原文、译文和实体结果。
- `patient-h5-waiting-mobile-viewport.png`：390×844 手机视口下诊前信息已提交、等待牙医发布。
- `patient-h5-approved-summary-mobile.png`：390×844 手机视口下已批准 v1 小结。
- `dentist-review-desktop.png`：1280×900 牙医审核工作台，含诊前摘要、实体和患者草稿。
- `rk-previsit-home.png`：RK 首页的待提交诊前登记卡片，诊中按钮保持禁用。
- `rk-previsit-qr-screen.png`：RK 全屏患者二维码，二维码源图为 480×480。
- `rk-previsit-ready-final.png`：已授权诊前摘要和“开始诊中翻译”入口。
- `rk-consultation-unlocked.png`：点击开始后诊中按钮解锁。
- `rk-previsit-blocked.png`：未同意采音时的红色阻止提示，诊中按钮保持禁用。
- `rk-three-stage-previsit.png`：三阶段导航下的独立诊前页。
- `rk-previsit-details.png`：医生在 RK 只读查看完整患者诊前信息。
- `rk-three-stage-postvisit-pending.png`：未经医生确认时只显示待审核状态，不显示草稿。
- `rk-three-stage-postvisit-published.png`：医生批准后的患者版诊后小结。
- `rk-postvisit-qr.png`：患者手机查看批准小结的全屏二维码。
- `rk-three-stage-1280x800.png`：1280×800 产品基准下的诊前响应式布局。

已验证：局域网 HTTP、诊前／诊中／诊后三页面隔离、翻译机全屏二维码、医生展开完整诊前信息、AI／采音双授权门禁、离开诊中自动暂停采音、会话结束自动生成草稿、医生专属发布、患者只见最新批准版本、诊后患者二维码、teach-back，以及中文／English／ไทย界面入口。

硬件阻塞：RK 扬声器尚未连接；TTS PCM 下发已覆盖自动化测试，但真实发声和防回灌没有验收。

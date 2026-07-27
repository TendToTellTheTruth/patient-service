# 本地实时与就诊服务

`node src/server.js` 同时启动：

- `127.0.0.1:8765`：RK 实时协议服务，经 `adb reverse tcp:8765 tcp:8765` 访问。
- `0.0.0.0:8780`：管理员、牙医、患者 H5 和就诊 API，经局域网访问。

实时协议为 4 字节大端 payload 长度、1 字节类型和 payload：类型 `1` 是 JSON，`2` 是 RK 上传 PCM，`3` 是服务端下发 TTS PCM。只有 VAD 完成后的最终结果会按 `visitId` 写入就诊记录，原始音频不保存。

主要入口：

- `/`：门诊管理员通过 `LOCAL_ADMIN_TOKEN` 创建就诊，查看五阶段状态、设备配对码、患者验证码和可恢复入口。
- `/doctor.html?visitId=...&doctorToken=...`：牙医通过就诊专属令牌查看依据，分别确认医生记录、关键实体和双语患者版本后发布。
- `/patient.html?token=...`：患者先输入六位验证码，再完成分项授权、诊前填写、自动等待发布和 teach-back。
- `/api/health`：健康检查和当前局域网公开地址。

实时最终片段使用 `sessionId + sequence` 幂等写入。当前本地 Bearer 令牌只用于工程验证访问边界，不替代生产身份系统。`MockProvider` 明确返回 `simulated: true`，真实患者试点前必须替换为现有云端 ASR／翻译接口，并完成三语牙科实体和安全评测。

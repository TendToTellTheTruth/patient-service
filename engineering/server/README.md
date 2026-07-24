# 本地实时与就诊服务

`node src/server.js` 同时启动：

- `127.0.0.1:8765`：RK 实时协议服务，经 `adb reverse tcp:8765 tcp:8765` 访问。
- `0.0.0.0:8780`：管理员、牙医、患者 H5 和就诊 API，经局域网访问。

实时协议为 4 字节大端 payload 长度、1 字节类型和 payload：类型 `1` 是 JSON，`2` 是 RK 上传 PCM，`3` 是服务端下发 TTS PCM。只有 VAD 完成后的最终结果会按 `visitId` 写入就诊记录，原始音频不保存。

主要入口：

- `/`：门诊管理员创建就诊与二维码。
- `/doctor.html?visitId=...`：牙医查看诊前摘要、最终对话依据、双草稿、关键实体和发布状态。
- `/patient.html?token=...`：患者诊前填写，发布前等待，发布后查看最新小结并提交 teach-back。
- `/api/health`：健康检查和当前局域网公开地址。

当前 `MockProvider` 明确返回 `simulated: true`，只验证硬件、协议、UI 和跨端状态流。真实患者试点前必须替换为现有云端 ASR／翻译接口，并完成三语牙科实体和安全评测。

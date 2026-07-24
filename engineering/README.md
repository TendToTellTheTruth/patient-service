# RK3576 牙科沟通 Agent 最小闭环

本目录实现泰国牙科第一阶段的本地工程验证：患者手机诊前填写、RK3576 单屏诊中翻译、牙医 Web 审核，以及患者手机查看已批准的诊后小结。电脑暂时同时承担实时服务和门诊 Web 服务。

## 当前架构

- RK3576 → USB ADB reverse → 电脑 `127.0.0.1:8765`：16 kHz PCM、会话事件、模拟识别／翻译、TTS PCM。
- RK3576 → USB ADB reverse → 电脑 `127.0.0.1:8780`：诊前完整信息安全投影、诊前二维码、诊后批准状态和患者二维码。
- 电脑 `0.0.0.0:8780` → 同一 Wi-Fi：管理员页、牙医页、患者 H5 和二维码。
- 诊前、诊中和诊后数据以同一个 `visitId` 关联；只有最终字幕进入就诊记录。
- 患者只看到自己的诊前信息和牙医已发布的最新小结；医生内部草稿、原文依据和关键实体不向患者返回。

## 安全边界

- 使用独立包名 `com.patientservice.dentalagent.debug`，不覆盖正式应用 `com.oak.translator`。
- 当前 `MockProvider` 的结果明确标注为“工程验证 · 模拟识别”，不能用于真实诊断或治疗决策。
- 原始 PCM 只在内存和设备临时 tinycap 文件中流转；停止会话时清理，不持久化录音。
- 所有演示数据必须是模拟或脱敏信息；患者小结必须由牙医确认后发布。

## 启动与访问

```bash
PUBLIC_BASE_URL='http://<电脑局域网IP>:8780' engineering/scripts/start_local_server.sh

engineering/scripts/build_install_rk.sh --check
engineering/scripts/build_install_rk.sh
```

同一局域网中的电脑或手机访问：

- 管理员创建就诊：`http://<电脑局域网IP>:8780/`
- 牙医审核：管理员创建就诊后页面生成链接。
- 患者 H5：管理员创建就诊后扫描二维码。

RK 应用当前工程演示就诊 ID 为 `RK-DEMO-001`。管理员需先创建相同 ID，最终字幕才能进入对应就诊。

## 最小用户旅程

1. 管理员创建就诊并生成患者二维码。
2. RK 顶部固定“①诊前／②诊中／③诊后”。诊前页点击“显示全屏二维码”，患者选择中文、English 或ไทย并提交结构化信息与授权。
3. 诊前页默认显示临床摘要；医生点击“查看完整诊前信息”可只读查看全部患者回答。只有 AI 与采音均授权后才可开始诊中翻译。
4. 点击“开始诊中翻译”自动进入诊中页。RK 上选择“患者说／牙医说”，VAD 自动断句，服务返回最终原文、译文、关键实体和 TTS PCM。
5. 离开诊中页会暂停采音；点击“结束并生成小结”确认后，系统自动进入诊后页并生成医生审核草稿。
6. 牙医 Web 查看诊前信息与最终对话，编辑草稿、确认关键实体并发布患者小结。
7. 未批准时 RK 不展示草稿；发布后诊后页显示患者版小结和患者手机二维码。患者原链接只显示最新批准版本。

## 测试

```bash
cd engineering/server && node --test

JAVA_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/jdk17' \
ANDROID_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/android-sdk' \
'/Users/pp/AAA开发项目/gpt-mic/.tools/gradle/gradle-8.13/bin/gradle' \
  -p engineering/android :app:testDebugUnitTest :app:assembleDebug

bash engineering/test-scripts.sh
bash engineering/android/test_main_activity_bootstrap.sh
bash engineering/android/test_previsit_ui_contract.sh
bash engineering/android/test_three_stage_ui_contract.sh
bash engineering/android/test_three_stage_rk.sh
bash engineering/android/test_1280_layout.sh
```

## 尚未验证

- 未接 RK 扬声器，因此只验证 TTS PCM 的生成、下发和播放状态机，未验证真实发声、音量和防回灌。
- 当前未接入现有云端 ASR／翻译接口，模拟内容不能代表真实准确率。
- 当前状态保存在电脑内存中，服务重启后清空；真实试点需换成数据库、鉴权、加密和审计实现。
- 第一阶段不保存照片、不接收患者文件、不自动诊断、不写回 EMR。

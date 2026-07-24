# RK Dental Agent Engineering Validation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build and run a standalone RK3576 engineering-validation app that streams real microphone PCM over USB to a local computer, receives deterministic mock transcript/translation events, and plays server-generated Chinese/English/Thai TTS without modifying the production translator app.

**Architecture:** A Java Android debug app connects to a Node.js TCP server through `adb reverse`. Both sides use the same length-prefixed event protocol: JSON control events, uplink PCM and downlink TTS PCM. The Android app tails the board's verified 48 kHz/8-channel `tinycap` stream, mixes ch0/ch1 to mono 16 kHz, and pauses capture during TTS. The server provides energy VAD and a replaceable translation-provider interface; this first validation uses deterministic mock ASR/translation because the existing cloud endpoint and credentials are not present in the workspace.

**Tech Stack:** Android Java/API 34+, Gradle 8.13/Android Gradle Plugin 8.13.1, Node.js 22 built-ins, `node:test`, raw TCP, ADB USB reverse, macOS `say` and `afconvert`.

**Workspace note:** `/Users/pp/AAA开发项目/patient service` is not a Git repository, so worktree and commit steps are not available. All production changes remain inside this isolated project directory; the installed `com.oak.translator` package is not overwritten.

---

### Task 1: Define and test the framed transport protocol

**Files:**
- Create: `engineering/server/src/protocol.js`
- Test: `engineering/server/test/protocol.test.js`
- Create: `engineering/server/package.json`

- [ ] **Step 1: Write failing protocol tests**

Tests must require `encodeJsonFrame`, `encodeBinaryFrame` and `FrameDecoder`, then assert: fragmented frames are reassembled; two coalesced frames are both emitted; payloads above 2 MiB are rejected.

```js
test('reassembles a fragmented JSON frame', () => {
  const frame = encodeJsonFrame({ event: 'session.start', visitId: 'demo-001' });
  const decoder = new FrameDecoder();
  assert.equal(decoder.push(frame.subarray(0, 3)).length, 0);
  assert.deepEqual(decoder.push(frame.subarray(3))[0].json, {
    event: 'session.start', visitId: 'demo-001'
  });
});
```

- [ ] **Step 2: Run the test and verify RED**

Run: `cd engineering/server && node --test test/protocol.test.js`  
Expected: FAIL because `src/protocol.js` does not exist.

- [ ] **Step 3: Implement the protocol**

Frame format is `uint32be payloadLength`, `uint8 type`, then payload. Types are `1=json`, `2=audio.pcm`, `3=tts.pcm`; `payloadLength` includes the type byte. JSON uses UTF-8. Decoder retains incomplete bytes between calls and rejects lengths outside `1..2097152`.

- [ ] **Step 4: Run the protocol tests and verify GREEN**

Run: `cd engineering/server && node --test test/protocol.test.js`  
Expected: all protocol tests pass.

### Task 2: Add energy VAD and utterance sequencing

**Files:**
- Create: `engineering/server/src/vad.js`
- Test: `engineering/server/test/vad.test.js`

- [ ] **Step 1: Write failing VAD tests**

Tests feed 20 ms PCM frames and assert: silence does not start speech; three frames above threshold start speech; 800 ms of trailing silence ends exactly one utterance; utterance sequence increments after reset.

```js
test('ends an utterance after trailing silence', () => {
  const vad = new EnergyVad({ startFrames: 3, endFrames: 40, threshold: 700 });
  for (let i = 0; i < 3; i++) vad.push(frame(1200));
  let event;
  for (let i = 0; i < 40; i++) event = vad.push(frame(0)) || event;
  assert.equal(event.type, 'utterance.end');
  assert.equal(event.sequence, 1);
});
```

- [ ] **Step 2: Run the test and verify RED**

Run: `cd engineering/server && node --test test/vad.test.js`  
Expected: FAIL because `EnergyVad` is missing.

- [ ] **Step 3: Implement minimal RMS-based VAD**

`EnergyVad.push(pcmBuffer)` returns `audio.level`, `speech.start`, `speech.active` or `utterance.end`. It keeps only in-memory counters and never writes audio to disk.

- [ ] **Step 4: Run tests and verify GREEN**

Run: `cd engineering/server && node --test test/vad.test.js`  
Expected: all VAD tests pass.

### Task 3: Add deterministic mock translation and local TTS

**Files:**
- Create: `engineering/server/src/mock-provider.js`
- Create: `engineering/server/src/tts.js`
- Test: `engineering/server/test/mock-provider.test.js`
- Test: `engineering/server/test/tts.test.js`

- [ ] **Step 1: Write failing provider tests**

Assert that `MockProvider.finalize({speaker:'patient', sourceLanguage:'zh', targetLanguage:'th'})` returns a Chinese dental sentence, Thai translation, entity chips and `simulated:true`. Assert the doctor direction returns Thai source and Chinese or English target based on session settings.

- [ ] **Step 2: Run and verify RED**

Run: `cd engineering/server && node --test test/mock-provider.test.js test/tts.test.js`  
Expected: FAIL because provider and TTS modules are missing.

- [ ] **Step 3: Implement provider and TTS adapter**

Mock utterances cycle through fixed dental consultation examples and always set `simulated:true`. `tts.js` maps `zh→Tingting`, `en→Samantha`, `th→Kanya`, invokes `say`, converts output with `afconvert`, extracts the WAV `data` chunk, and returns `{sampleRate:16000, channels:1, pcm}`. Command execution is injected so tests use a fake runner rather than calling system voices.

- [ ] **Step 4: Run and verify GREEN**

Run: `cd engineering/server && node --test test/mock-provider.test.js test/tts.test.js`  
Expected: all provider/TTS tests pass without creating persistent patient audio.

### Task 4: Build the local TCP session server

**Files:**
- Create: `engineering/server/src/session.js`
- Create: `engineering/server/src/server.js`
- Test: `engineering/server/test/session.test.js`
- Create: `engineering/server/README.md`

- [ ] **Step 1: Write failing session tests**

Use an in-memory sender and assert: `session.start` returns `session.ready`; PCM emits `audio.level`; VAD completion emits `transcript.final`, `translation.final`, `entity.detected`, `tts.start`, binary TTS PCM and `tts.end` in order; `utterance.cancel` resets VAD and does not produce a final transcript.

- [ ] **Step 2: Run and verify RED**

Run: `cd engineering/server && node --test test/session.test.js`  
Expected: FAIL because `DentalAgentSession` is missing.

- [ ] **Step 3: Implement session orchestration and TCP entry point**

Server listens on `127.0.0.1:8765`, handles one or more independent connections, logs only event names/sequence/RMS, and never logs or stores PCM or full medical text. It exits cleanly on SIGINT/SIGTERM.

- [ ] **Step 4: Run all server tests**

Run: `cd engineering/server && node --test`  
Expected: all server tests pass.

### Task 5: Define Android protocol, PCM conversion and state reducer with tests

**Files:**
- Create: `engineering/android/settings.gradle`
- Create: `engineering/android/build.gradle`
- Create: `engineering/android/gradle.properties`
- Create: `engineering/android/app/build.gradle`
- Create: `engineering/android/app/src/main/AndroidManifest.xml`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/ProtocolCodec.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/PcmConverter.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/SessionState.java`
- Test: `engineering/android/app/src/test/java/com/patientservice/dentalagent/ProtocolCodecTest.java`
- Test: `engineering/android/app/src/test/java/com/patientservice/dentalagent/PcmConverterTest.java`
- Test: `engineering/android/app/src/test/java/com/patientservice/dentalagent/SessionStateTest.java`

- [ ] **Step 1: Write failing Java unit tests**

Tests assert exact framing compatibility with Node, ch0/ch1 48 kHz 8-channel PCM downmix/downsample to 16 kHz mono, and legal state transitions `READY→LISTENING→TRANSLATING→SPEAKING→READY` plus `ERROR`.

- [ ] **Step 2: Run and verify RED**

Run with the bundled toolchain:

```bash
cd engineering/android
JAVA_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/jdk17' \
ANDROID_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/android-sdk' \
'/Users/pp/AAA开发项目/gpt-mic/.tools/gradle/gradle-8.13/bin/gradle' :app:testDebugUnitTest
```

Expected: compilation fails because production classes are missing.

- [ ] **Step 3: Implement the three pure Java classes**

Use the same 2 MiB frame limit and type values as the Node protocol. PCM conversion averages signed little-endian ch0/ch1 and keeps every third 48 kHz frame. State transitions reject invalid operations with `IllegalStateException`.

- [ ] **Step 4: Run and verify GREEN**

Run the same Gradle test command.  
Expected: all Java unit tests pass.

### Task 6: Implement RK microphone, socket and TTS playback services

**Files:**
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/FramedSocketClient.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/TinycapMicStreamer.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/PcmPlayer.java`

- [ ] **Step 1: Add failing tests for socket callbacks and PCM conversion boundaries**

Extend unit tests with a loopback socket fixture and assert that JSON/binary callbacks preserve ordering and closing the client stops both threads. Add a partial 8-channel frame test proving incomplete bytes are carried to the next conversion call.

- [ ] **Step 2: Run and verify RED**

Run `:app:testDebugUnitTest`.  
Expected: tests fail because the services are missing.

- [ ] **Step 3: Implement minimal services**

`TinycapMicStreamer` starts `tinycap <app-cache>/live.wav -D 0 -d 0 -c 8 -r 48000 -b 16 -T 3600`, tails after the 44-byte WAV header and forwards 16 kHz mono frames. `FramedSocketClient` connects to `127.0.0.1:8765`. `PcmPlayer` uses `AudioTrack` at the sample rate declared by `tts.start` and invokes completion only after playback drains.

- [ ] **Step 4: Run and verify GREEN**

Run `:app:testDebugUnitTest`.  
Expected: all Android unit tests pass.

### Task 7: Implement the shared Agent screen

**Files:**
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/MainActivity.java`
- Create: `engineering/android/app/src/main/res/values/strings.xml`
- Create: `engineering/android/app/src/main/res/values/styles.xml`

- [ ] **Step 1: Add failing state/view-model tests**

Assert that selecting doctor/patient sets source/target languages; `tts.start` pauses the mic; `tts.end` resumes the selected speaker; `重说` emits `utterance.cancel`; `结束` stops mic/socket and leaves the transcript visible.

- [ ] **Step 2: Run and verify RED**

Run `:app:testDebugUnitTest`.  
Expected: tests fail because screen behavior is missing.

- [ ] **Step 3: Implement the landscape UI**

Create a 1920×1080-responsive programmatic Android layout with top visit/connection/status row, scrollable conversation area, source/translation/entity display, language selectors, and bottom buttons `医生说`, `患者说`, `重说`, `暂停`, `结束`. Every mock result visibly includes `工程验证·模拟识别`; connection and ALSA permission errors are actionable.

- [ ] **Step 4: Run tests and assemble APK**

Run `:app:testDebugUnitTest :app:assembleDebug`.  
Expected: tests and APK assembly pass; output package is `com.patientservice.dentalagent.debug`.

### Task 8: Add repeatable start/build/deploy scripts

**Files:**
- Create: `engineering/scripts/start_local_server.sh`
- Create: `engineering/scripts/build_install_rk.sh`
- Create: `engineering/README.md`

- [ ] **Step 1: Write shell syntax checks before scripts**

Create empty scripts, run `bash -n`, and confirm the validation fails because required commands are absent using `rg 'adb reverse'` and `rg 'node src/server.js'`.

- [ ] **Step 2: Implement scripts**

`start_local_server.sh` runs Node from `engineering/server`. `build_install_rk.sh` uses the existing bundled JDK/SDK/Gradle, restores `/dev/snd/pcmC0D0c` permission through root, builds, installs only the debug package, configures `adb reverse tcp:8765 tcp:8765`, and launches the app.

- [ ] **Step 3: Verify script syntax and dry prerequisites**

Run: `bash -n engineering/scripts/*.sh` and `engineering/scripts/build_install_rk.sh --check`.  
Expected: syntax passes and check mode reports the connected RK3576 serial, toolchain paths and port mapping without installing.

### Task 9: Run real-device engineering validation

**Files:**
- Create: `engineering/evidence/README.md`
- Generate: `engineering/evidence/rk-agent-home.png`
- Generate: `engineering/evidence/rk-agent-listening.png`
- Generate: `engineering/evidence/rk-agent-result.png`
- Generate: `engineering/evidence/server-events.log`

- [ ] **Step 1: Start the server and deploy the app**

Run the local server in one process, then `engineering/scripts/build_install_rk.sh` against serial `e972a5773ddbc958`.

- [ ] **Step 2: Verify transport and real PCM**

Select `患者说`, speak or introduce a controlled sound near the microphone, and verify server logs show non-zero RMS/audio frames and one VAD utterance sequence. Stop immediately after the check; no PCM is persisted.

- [ ] **Step 3: Verify result ordering and TTS guard**

Verify the RK UI shows final source, translation and entities in order; the server sends TTS PCM; the app state is `SPEAKING` during playback and microphone frame count does not increase until playback completes.

- [ ] **Step 4: Verify controls and error state**

Verify doctor/patient switch, repeat/cancel, pause/resume, end, server disconnect and reconnect messaging.

- [ ] **Step 5: Capture evidence and run final regression**

Capture the three device screenshots and a redacted event log. Run `cd engineering/server && node --test`, Android unit tests, APK assembly and shell syntax checks again. Record exact pass/fail status and any blocked real-cloud items in `engineering/evidence/README.md`.


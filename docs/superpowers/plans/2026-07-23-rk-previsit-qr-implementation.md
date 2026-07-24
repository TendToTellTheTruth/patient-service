# RK3576 Pre-visit QR Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a visit-specific pre-visit QR flow to the RK3576 app so a patient can complete the existing H5 form before audio translation is enabled.

**Architecture:** The existing Node visit service exposes a device-safe pre-visit projection and a PNG QR that encodes the LAN patient URL. The RK app reaches HTTP over `adb reverse tcp:8780`, polls only while the QR overlay is visible, renders a minimal summary, and gates the existing speaker/microphone controller behind submitted AI and audio consent.

**Tech Stack:** Node.js 22, `node:test`, `qrcode` 1.5.4, Android 14/API 34 target SDK 36, Java 17, JUnit 4, `HttpURLConnection`, existing programmatic Android UI.

**Workspace note:** `/Users/pp/AAA开发项目/patient service` is not a Git repository. The plan uses verification checkpoints instead of commit steps and must not modify or replace `com.oak.translator`.

---

## File map

- Modify `engineering/server/src/visit-store.js`: return the allowlisted device pre-visit projection.
- Modify `engineering/server/src/http-server.js`: expose device JSON and PNG routes.
- Modify `engineering/server/test/visit-store.test.js`: cover pending, submitted, consent and field isolation.
- Modify `engineering/server/test/http-server.test.js`: cover device routes, LAN QR target and 404.
- Create `engineering/android/app/src/main/java/com/patientservice/dentalagent/PrevisitState.java`: parse and represent device pre-visit state.
- Create `engineering/android/app/src/main/java/com/patientservice/dentalagent/PrevisitClient.java`: asynchronously load JSON and PNG bytes over HTTP.
- Create `engineering/android/app/src/main/java/com/patientservice/dentalagent/PrevisitCoordinator.java`: own refresh, QR polling and consent gate behavior.
- Create matching JUnit tests for the three Android classes.
- Modify `engineering/android/app/src/main/java/com/patientservice/dentalagent/AgentController.java`: enforce pre-visit authorization before speaker selection.
- Modify `engineering/android/app/src/test/java/com/patientservice/dentalagent/AgentControllerTest.java`: prove the gate cannot be bypassed.
- Modify `engineering/android/app/src/main/java/com/patientservice/dentalagent/MainActivity.java`: render pending, QR, submitted and blocked UI states.
- Modify `engineering/android/app/src/main/AndroidManifest.xml`: allow loopback cleartext HTTP in the isolated engineering app.
- Modify `engineering/scripts/build_install_rk.sh` and `engineering/test-scripts.sh`: configure and verify both ADB reverse ports.
- Modify `engineering/README.md` and `engineering/evidence/README.md`: document the new flow and validation evidence.

---

### Task 1: Device-safe pre-visit projection

**Files:**
- Modify: `engineering/server/test/visit-store.test.js`
- Modify: `engineering/server/src/visit-store.js`

- [ ] **Step 1: Write failing pending and submitted projection tests**

Add tests that exercise real `VisitStore` state:

```js
test('device previsit projection is pending and excludes the public token', () => {
  const { store } = storeFixture();

  const device = store.getDevicePrevisit('RK-DEMO-001');

  assert.deepEqual(device, {
    visitId: 'RK-DEMO-001',
    patientDisplayName: '演示患者',
    patientLanguage: 'zh',
    status: 'pending',
    consent: { ai: false, audio: false },
    summary: null,
    updatedAt: '2026-07-23T06:00:00.000Z',
  });
  assert.equal('publicToken' in device, false);
});

test('device previsit projection exposes only consultation-critical intake fields', () => {
  const { store } = storeFixture();
  store.submitIntake('token-1', intake);

  const device = store.getDevicePrevisit('RK-DEMO-001');

  assert.equal(device.status, 'submitted');
  assert.deepEqual(device.consent, { ai: true, audio: true });
  assert.deepEqual(Object.keys(device.summary).sort(), [
    'allergies', 'anesthesiaIssues', 'bleedingRisk',
    'concerns', 'goal', 'medications',
  ]);
  assert.equal('medicalHistory' in device.summary, false);
  assert.equal('previousDental' in device.summary, false);
});
```

- [ ] **Step 2: Run the test and verify RED**

Run:

```bash
cd engineering/server
node --test test/visit-store.test.js
```

Expected: both new tests fail with `store.getDevicePrevisit is not a function`.

- [ ] **Step 3: Implement the allowlisted projection**

Add this public method to `VisitStore`:

```js
getDevicePrevisit(id) {
  const visit = this.#requireVisit(id);
  const intake = visit.intake;
  return {
    visitId: visit.id,
    patientDisplayName: visit.patientName,
    patientLanguage: visit.patientLanguage,
    status: intake ? 'submitted' : 'pending',
    consent: {
      ai: Boolean(intake?.aiConsent),
      audio: Boolean(intake?.audioConsent),
    },
    summary: intake ? {
      goal: intake.goal,
      concerns: intake.concerns,
      allergies: intake.allergies,
      medications: intake.medications,
      anesthesiaIssues: intake.anesthesiaIssues,
      bleedingRisk: intake.bleedingRisk,
    } : null,
    updatedAt: visit.intakeSubmittedAt ?? visit.createdAt,
  };
}
```

- [ ] **Step 4: Run the focused and full store tests**

Run:

```bash
cd engineering/server
node --test test/visit-store.test.js
```

Expected: all visit-store tests pass and the projection contains no token, conversation or draft fields.

- [ ] **Step 5: Record checkpoint**

Run `git rev-parse --is-inside-work-tree 2>/dev/null || echo 'non-git workspace: checkpoint verified by tests'` and keep the passing output in the task log.

---

### Task 2: Device JSON and PNG QR endpoints

**Files:**
- Modify: `engineering/server/test/http-server.test.js`
- Modify: `engineering/server/src/http-server.js`

- [ ] **Step 1: Write failing HTTP tests with a QR adapter**

Allow `fixture({ qrCode } = {})` to pass `qrCode` into `createVisitHttpServer`. Add:

```js
test('device reads pending state without public token or internal fields', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  store.createVisit({
    id: 'RK-DEMO-001', patientName: '演示患者', dentistName: 'Dr. Anan',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });

  const response = await fetch(`${baseUrl}/api/device/visits/RK-DEMO-001/previsit`);
  const body = await response.json();

  assert.equal(response.status, 200);
  assert.equal(body.previsit.status, 'pending');
  assert.equal(body.previsit.qrPngUrl,
    '/api/device/visits/RK-DEMO-001/previsit-qr.png');
  assert.equal('publicToken' in body.previsit, false);
});

test('device QR PNG encodes the LAN patient URL', async (t) => {
  let encodedUrl;
  const qrCode = {
    async toBuffer(url) {
      encodedUrl = url;
      return Buffer.from('89504e470d0a1a0a', 'hex');
    },
    async toString() { throw new Error('unexpected SVG call'); },
  };
  const { store, server, baseUrl } = await fixture({ qrCode });
  t.after(() => server.stop());
  store.createVisit({
    id: 'RK-DEMO-001', patientName: '演示患者', dentistName: 'Dr. Anan',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });

  const response = await fetch(
    `${baseUrl}/api/device/visits/RK-DEMO-001/previsit-qr.png`,
  );

  assert.equal(response.status, 200);
  assert.match(response.headers.get('content-type'), /image\/png/);
  assert.equal(encodedUrl,
    'http://192.168.100.40:8780/patient.html?token=public-1');
});

test('unknown device visit returns 404 for state and QR', async (t) => {
  const { server, baseUrl } = await fixture();
  t.after(() => server.stop());
  const state = await fetch(`${baseUrl}/api/device/visits/missing/previsit`);
  const qr = await fetch(`${baseUrl}/api/device/visits/missing/previsit-qr.png`);
  assert.equal(state.status, 404);
  assert.equal(qr.status, 404);
});
```

- [ ] **Step 2: Run the tests and verify RED**

Run `cd engineering/server && node --test test/http-server.test.js`.

Expected: device routes return 404 and the QR adapter is not called.

- [ ] **Step 3: Add injectable QR support and binary response helper**

Add `qrCode = QRCode` to `createVisitHttpServer` options. Add:

```js
function binary(response, status, contentType, body) {
  response.writeHead(status, {
    'content-type': contentType,
    'content-length': body.length,
    'cache-control': 'no-store',
  });
  response.end(body);
}
```

Change the existing SVG route to call `qrCode.toString(...)` so current behavior remains testable.

- [ ] **Step 4: Implement the two device routes before doctor routes**

```js
let params = routeMatch(pathname, /^\/api\/device\/visits\/([^/]+)\/previsit$/);
if (method === 'GET' && params) {
  const previsit = store.getDevicePrevisit(params[0]);
  previsit.qrPngUrl = `/api/device/visits/${encodeURIComponent(params[0])}/previsit-qr.png`;
  json(response, 200, { previsit });
  return;
}

params = routeMatch(pathname, /^\/api\/device\/visits\/([^/]+)\/previsit-qr\.png$/);
if (method === 'GET' && params) {
  const visit = store.getById(params[0]);
  const { patientUrl } = visitUrls(publicBaseUrl, visit);
  const png = await qrCode.toBuffer(patientUrl, {
    type: 'png', errorCorrectionLevel: 'M', margin: 2, width: 480,
  });
  binary(response, 200, 'image/png', png);
  return;
}
```

Because this becomes the first `params` declaration, change the existing admin QR line from `let params = ...` to `params = ...`.

- [ ] **Step 5: Run focused and full server tests**

Run:

```bash
cd engineering/server
node --test test/http-server.test.js
node --test
```

Expected: all HTTP tests and the full server suite pass.

---

### Task 3: Parse Android pre-visit state and enforce consent

**Files:**
- Create: `engineering/android/app/src/test/java/com/patientservice/dentalagent/PrevisitStateTest.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/PrevisitState.java`
- Modify: `engineering/android/app/src/test/java/com/patientservice/dentalagent/AgentControllerTest.java`
- Modify: `engineering/android/app/src/main/java/com/patientservice/dentalagent/AgentController.java`

- [ ] **Step 1: Write failing parser tests**

Create `PrevisitStateTest` with pending, ready and blocked examples:

```java
@Test public void submittedRequiresBothConsents() throws Exception {
    PrevisitState ready = PrevisitState.parse(response(true, true));
    assertEquals(PrevisitState.Type.SUBMITTED_READY, ready.type);
    assertTrue(ready.allowsConsultation());

    PrevisitState blocked = PrevisitState.parse(response(true, false));
    assertEquals(PrevisitState.Type.SUBMITTED_BLOCKED, blocked.type);
    assertFalse(blocked.allowsConsultation());
}

private static String response(boolean ai, boolean audio) {
    return "{\"previsit\":{"
            + "\"visitId\":\"RK-DEMO-001\",\"patientDisplayName\":\"演示患者\","
            + "\"patientLanguage\":\"zh\",\"status\":\"submitted\","
            + "\"consent\":{\"ai\":" + ai + ",\"audio\":" + audio + "},"
            + "\"summary\":{\"goal\":\"检查牙痛\",\"concerns\":\"咬合痛\","
            + "\"allergies\":\"青霉素过敏\",\"medications\":\"无\","
            + "\"anesthesiaIssues\":\"否\",\"bleedingRisk\":\"否\"},"
            + "\"qrPngUrl\":\"/api/device/visits/RK-DEMO-001/previsit-qr.png\"}}";
}
```

- [ ] **Step 2: Run and verify RED**

Run:

```bash
JAVA_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/jdk17' \
ANDROID_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/android-sdk' \
'/Users/pp/AAA开发项目/gpt-mic/.tools/gradle/gradle-8.13/bin/gradle' \
  -p engineering/android :app:testDebugUnitTest \
  --tests com.patientservice.dentalagent.PrevisitStateTest
```

Expected: compilation fails because `PrevisitState` does not exist.

- [ ] **Step 3: Implement immutable `PrevisitState`**

Define:

```java
public final class PrevisitState {
    public enum Type { PENDING, SUBMITTED_READY, SUBMITTED_BLOCKED }
    public final Type type;
    public final String visitId;
    public final String patientDisplayName;
    public final String patientLanguage;
    public final boolean aiConsent;
    public final boolean audioConsent;
    public final String qrPngUrl;
    public final Map<String, String> summary;

    public static PrevisitState parse(String body) throws JSONException {
        JSONObject value = new JSONObject(body).getJSONObject("previsit");
        JSONObject consent = value.getJSONObject("consent");
        boolean ai = consent.optBoolean("ai", false);
        boolean audio = consent.optBoolean("audio", false);
        String status = value.getString("status");
        Type type = "pending".equals(status)
                ? Type.PENDING
                : ai && audio ? Type.SUBMITTED_READY : Type.SUBMITTED_BLOCKED;
        Map<String, String> summary = new LinkedHashMap<>();
        JSONObject source = value.optJSONObject("summary");
        if (source != null) {
            for (String key : List.of("goal", "concerns", "allergies", "medications",
                    "anesthesiaIssues", "bleedingRisk")) {
                summary.put(key, source.optString(key, ""));
            }
        }
        return new PrevisitState(type, value.getString("visitId"),
                value.optString("patientDisplayName", ""),
                value.optString("patientLanguage", "zh"), ai, audio,
                value.optString("qrPngUrl", ""), summary);
    }

    public boolean allowsConsultation() {
        return type == Type.SUBMITTED_READY;
    }
}
```

The constructor copies `summary` into an unmodifiable map. Reject any status other than `pending` or `submitted` with `JSONException`.

- [ ] **Step 4: Add failing controller gate tests**

Add:

```java
@Test public void speakerCannotStartBeforeAuthorizedConsultation() {
    Fixture fixture = connectedWithoutPrevisit();
    assertThrows(IllegalStateException.class,
            () -> fixture.controller.selectSpeaker(AgentController.Speaker.PATIENT));
    assertFalse(fixture.mic.running);
}

@Test public void authorizedPrevisitAndExplicitStartUnlockSpeaker() {
    Fixture fixture = connectedWithoutPrevisit();
    fixture.controller.setPrevisitAuthorized(true);
    fixture.controller.beginConsultation();
    fixture.controller.selectSpeaker(AgentController.Speaker.PATIENT);
    assertTrue(fixture.mic.running);
}
```

Rename the current `connected()` fixture to authorize and begin by default so existing tests preserve their intent. Add `connectedWithoutPrevisit()` for the two gate tests.

- [ ] **Step 5: Run controller tests and verify RED**

Expected: compilation fails because `setPrevisitAuthorized` and `beginConsultation` do not exist.

- [ ] **Step 6: Implement the controller gate**

Add booleans and methods:

```java
private boolean previsitAuthorized;
private boolean consultationStarted;

public void setPrevisitAuthorized(boolean authorized) {
    previsitAuthorized = authorized;
    if (!authorized) consultationStarted = false;
}

public void beginConsultation() {
    if (!previsitAuthorized) {
        throw new IllegalStateException("previsit consent is required");
    }
    consultationStarted = true;
}
```

At the first line of `selectSpeaker`, throw `IllegalStateException("consultation has not started")` when `consultationStarted` is false. Reset both flags in `onDisconnected()`.

- [ ] **Step 7: Run focused Android tests**

Run both `PrevisitStateTest` and `AgentControllerTest`. Expected: all focused tests pass.

---

### Task 4: HTTP client and QR polling coordinator

**Files:**
- Create: `engineering/android/app/src/test/java/com/patientservice/dentalagent/PrevisitClientTest.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/PrevisitClient.java`
- Create: `engineering/android/app/src/test/java/com/patientservice/dentalagent/PrevisitCoordinatorTest.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/PrevisitCoordinator.java`

- [ ] **Step 1: Write a failing real-HTTP client test**

Use a one-request `java.net.ServerSocket` HTTP fixture on port 0. Android's unit-test compile classpath omits the JDK `jdk.httpserver` module, while `ServerSocket` is already used by the existing socket-client tests. Return device JSON from `/previsit` and eight PNG signature bytes from `/previsit-qr.png`. With a `CountDownLatch`, assert `PrevisitClient.fetchState` yields `PENDING` and `fetchQr` returns the exact bytes. Add a 404 test asserting `onError(404, "visit not found")`.

- [ ] **Step 2: Run the client test and verify RED**

Expected: compilation fails because `PrevisitClient` does not exist.

- [ ] **Step 3: Implement `PrevisitClient`**

Use this interface:

```java
public final class PrevisitClient implements PrevisitCoordinator.Gateway, AutoCloseable {
    public interface Callback<T> {
        void onSuccess(T value);
        void onError(int statusCode, String message);
    }

    public PrevisitClient(String baseUrl);
    public void fetchState(String visitId, Callback<PrevisitState> callback);
    public void fetchQr(String visitId, Callback<byte[]> callback);
    @Override public void close();
}
```

Implementation requirements:

- one single-thread executor;
- `URLEncoder.encode(visitId, UTF_8)` in both paths;
- 3-second connect and 5-second read timeouts;
- require HTTP 200;
- cap JSON at 1 MiB and PNG at 2 MiB;
- parse errors call `onError(-1, "invalid previsit response")`;
- `close()` calls `shutdownNow()`.

- [ ] **Step 4: Run client tests and verify GREEN**

Expected: pending, PNG and 404 cases pass without Android instrumentation.

- [ ] **Step 5: Write failing coordinator behavior tests**

Use fake `Gateway`, `Poller` and `Listener` objects. Assert:

```java
@Test public void openingQrLoadsImageAndPollsOnlyWhilePending() {
    fixture.coordinator.openQr();
    assertEquals(1, fixture.gateway.qrRequests);
    assertTrue(fixture.poller.running);
    fixture.gateway.completeState(submittedReady());
    assertFalse(fixture.poller.running);
    assertEquals(PrevisitState.Type.SUBMITTED_READY, fixture.listener.last.type);
}

@Test public void closingQrStopsPolling() {
    fixture.coordinator.openQr();
    fixture.coordinator.closeQr();
    assertFalse(fixture.poller.running);
}
```

- [ ] **Step 6: Implement `PrevisitCoordinator`**

Expose:

```java
public interface Gateway {
    void fetchState(String visitId, PrevisitClient.Callback<PrevisitState> callback);
    void fetchQr(String visitId, PrevisitClient.Callback<byte[]> callback);
}
public interface Poller { void start(Runnable action); void stop(); }
public interface Listener {
    void onState(PrevisitState state);
    void onQr(byte[] png);
    void onError(int statusCode, String message);
}
```

`start()` performs one state request. `openQr()` loads PNG, starts the poller and refreshes state. `closeQr()` stops the poller. Any non-pending state stops polling. `close()` stops polling and prevents later callbacks from reaching the listener.

- [ ] **Step 7: Run all new Android unit tests**

Expected: client and coordinator tests pass with no network or thread leaks.

---

### Task 5: RK home card, full-screen QR and submitted summary

**Files:**
- Modify: `engineering/android/app/src/main/java/com/patientservice/dentalagent/MainActivity.java`
- Modify: `engineering/android/app/src/main/AndroidManifest.xml`
- Create: `engineering/android/test_previsit_ui_contract.sh`

- [ ] **Step 1: Write a failing static UI contract test**

Create a script that checks the source contains the approved labels and lifecycle calls:

```bash
#!/usr/bin/env bash
set -euo pipefail
FILE="$(cd "$(dirname "$0")" && pwd)/app/src/main/java/com/patientservice/dentalagent/MainActivity.java"
MANIFEST="$(cd "$(dirname "$0")" && pwd)/app/src/main/AndroidManifest.xml"
rg -q '患者诊前登记' "$FILE"
rg -q '显示全屏二维码' "$FILE"
rg -q '开始诊中翻译' "$FILE"
rg -q '患者未授权 AI 辅助或采音' "$FILE"
rg -q 'previsitCoordinator\.closeQr\(\)' "$FILE"
rg -q 'previsitClient\.close\(\)' "$FILE"
rg -q 'android:usesCleartextTraffic="true"' "$MANIFEST"
echo 'previsit UI contract passed'
```

- [ ] **Step 2: Run and verify RED**

Run `bash engineering/android/test_previsit_ui_contract.sh`.

Expected: fails on the first missing approved label.

- [ ] **Step 3: Replace the static pre-visit strip with dynamic views**

Add fields for status, button, summary container, start button, `Dialog`, `ImageView`, client and coordinator. `buildPrevisitSummary()` must create:

- title `患者诊前登记`;
- current status text;
- `显示全屏二维码` button;
- hidden `开始诊中翻译` button;
- hidden six-field summary container.

Initialize the device client with `new PrevisitClient("http://127.0.0.1:8780")`.

In the engineering app manifest, add `android:usesCleartextTraffic="true"` to `<application>`. This is limited to the isolated `com.patientservice.dentalagent.debug` validation app; production deployment must use HTTPS or a scoped network security policy.

Wire the coordinator to a main-thread two-second poller:

```java
Handler handler = new Handler(Looper.getMainLooper());
PrevisitCoordinator.Poller poller = new PrevisitCoordinator.Poller() {
    private Runnable scheduled;
    @Override public void start(Runnable action) {
        stop();
        scheduled = new Runnable() {
            @Override public void run() {
                action.run();
                if (scheduled != null) handler.postDelayed(this, 2000);
            }
        };
        handler.post(scheduled);
    }
    @Override public void stop() {
        if (scheduled != null) handler.removeCallbacks(scheduled);
        scheduled = null;
    }
};
```

- [ ] **Step 4: Implement the full-screen dialog**

Use a full-screen `Dialog` containing an `ImageView` with at least `dp(360)` square display size, visit ID, `中文 · English · ไทย`, status text, “刷新状态” and “返回首页”. Decode only after checking the byte array begins with the PNG signature; otherwise show a readable load error. Start polling in `showPrevisitQr()` and call `closeQr()` from both back and dismiss listeners.

- [ ] **Step 5: Render coordinator states**

On the UI thread:

- `PENDING`: show pending status, hide summary/start, disable conversation controls;
- `SUBMITTED_READY`: show the six allowlisted fields, mark both consents confirmed, enable the explicit start button but keep speaker buttons disabled;
- `SUBMITTED_BLOCKED`: show summary plus the exact blocked message and keep all audio controls disabled;
- 404: show “未找到本次就诊，请先在管理员页面创建”；
- other errors: show “无法读取诊前状态 · 点击重试”.

The start button calls `controller.setPrevisitAuthorized(true)`, `controller.beginConsultation()`, then enables existing controls only when the TCP session is ready.

- [ ] **Step 6: Make session readiness and pre-visit readiness conjunctive**

Replace direct `setControlsEnabled(true)` in `session.ready` with `updateConversationControls()`. This helper enables speaker/repeat/pause/end only when `sessionReady && consultationStarted`. Disconnect, end and blocked states set both flags false.

- [ ] **Step 7: Close resources with Activity lifecycle**

In `onDestroy()`, dismiss the dialog, call `previsitCoordinator.close()`, call `previsitClient.close()`, then close mic/socket and invoke `super.onDestroy()`.

- [ ] **Step 8: Run UI contract, Android tests and APK build**

Run:

```bash
bash engineering/android/test_previsit_ui_contract.sh
JAVA_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/jdk17' \
ANDROID_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/android-sdk' \
'/Users/pp/AAA开发项目/gpt-mic/.tools/gradle/gradle-8.13/bin/gradle' \
  -p engineering/android :app:testDebugUnitTest :app:assembleDebug
```

Expected: UI contract passes, unit tests pass and the debug APK is generated.

---

### Task 6: USB mappings, documentation and end-to-end verification

**Files:**
- Modify: `engineering/scripts/build_install_rk.sh`
- Modify: `engineering/test-scripts.sh`
- Modify: `engineering/README.md`
- Modify: `engineering/evidence/README.md`

- [ ] **Step 1: Write the failing second-port script assertion**

Add to `engineering/test-scripts.sh`:

```bash
rg -q 'adb.*reverse.*tcp:8780.*tcp:8780' "${ROOT}/scripts/build_install_rk.sh"
```

Run `bash engineering/test-scripts.sh` and verify it fails.

- [ ] **Step 2: Add the HTTP reverse mapping**

After the existing 8765 mapping in `build_install_rk.sh`, add:

```bash
"${ADB_BIN}" -s "${SERIAL}" reverse tcp:8780 tcp:8780
```

In `--check` output, add `adb_reverse=tcp:8780->tcp:8780`.

- [ ] **Step 3: Run script and full automated verification**

Run:

```bash
bash engineering/test-scripts.sh
bash engineering/android/test_main_activity_bootstrap.sh
bash engineering/android/test_previsit_ui_contract.sh
cd engineering/server && node --test
cd ../..
JAVA_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/jdk17' \
ANDROID_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/android-sdk' \
'/Users/pp/AAA开发项目/gpt-mic/.tools/gradle/gradle-8.13/bin/gradle' \
  -p engineering/android :app:testDebugUnitTest :app:assembleDebug --rerun-tasks
```

Expected: zero test failures and `BUILD SUCCESSFUL` with all tasks executed.

- [ ] **Step 4: Restart the local service and create a fresh demo visit**

Start with:

```bash
PUBLIC_BASE_URL='http://192.168.100.40:8780' engineering/scripts/start_local_server.sh
```

Create `RK-DEMO-001` through the admin page or API. Verify:

```bash
curl -sS http://127.0.0.1:8780/api/device/visits/RK-DEMO-001/previsit
curl -sS -o /tmp/rk-previsit-qr.png \
  http://127.0.0.1:8780/api/device/visits/RK-DEMO-001/previsit-qr.png
file /tmp/rk-previsit-qr.png
```

Expected: pending JSON and a valid PNG image.

- [ ] **Step 5: Build, install and launch only the debug app**

Run:

```bash
ADB_BIN='/Users/pp/.local/bin/adb' engineering/scripts/build_install_rk.sh
```

Verify `com.patientservice.dentalagent.debug` is installed and `com.oak.translator` remains installed and untouched.

- [ ] **Step 6: Verify the real RK and phone flow**

1. On RK, open `牙科沟通 Agent 工程验证` and confirm conversation buttons are disabled.
2. Tap “显示全屏二维码”; capture a display-0 screenshot and verify the QR is at least 360 px square.
3. Scan with the test phone on the same Wi-Fi and open the visit-specific H5.
4. Submit demo Chinese intake with both consent boxes checked.
5. Confirm RK changes to the six-field summary within 3 seconds.
6. Tap “开始诊中翻译”; confirm doctor/patient speaker controls become enabled.
7. Repeat with one consent unchecked; confirm audio controls remain disabled.
8. Stop the HTTP service; confirm a readable retry state and no crash.

- [ ] **Step 7: Update evidence and limitations**

Document the exact server test count, Android build result, ADB reverse list, phone URL, valid screenshots and remaining speaker limitation. Do not claim audible TTS or anti-feedback validation until the RK speaker is connected.

---

## Final verification checklist

- [ ] Device JSON contains only the approved pre-visit fields.
- [ ] QR PNG encodes the LAN H5 URL, not the RK loopback URL.
- [ ] RK polls only while the QR page is visible.
- [ ] Both consent flags and an explicit start action are required before microphone activation.
- [ ] Existing TCP translation and visitId recording tests still pass.
- [ ] Both 8765 and 8780 ADB reverse mappings exist.
- [ ] The debug package is installed without changing `com.oak.translator`.
- [ ] Test phone completes the pending-to-submitted transition within 3 seconds.
- [ ] Speaker-dependent validation remains reported as blocked.

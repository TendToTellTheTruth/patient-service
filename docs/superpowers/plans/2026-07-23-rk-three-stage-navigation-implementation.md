# RK Three-Stage Navigation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Refactor the RK3576 validation App into separate previsit, consultation, and postvisit pages, allow the dentist to read all submitted previsit information on the RK device, and expose only approved postvisit content.

**Architecture:** Keep one Android Activity and one set of device/network services, and switch three page containers through a pure stage policy. Expand the existing device-safe previsit projection, add a device-safe postvisit projection, and generate drafts when the streaming session ends. All business gates stay in the controller/server rather than relying on hidden buttons.

**Tech Stack:** Java 17 Android SDK 36, programmatic Android Views, Node.js ESM HTTP/TCP servers, JUnit 4, Node test runner, ADB/RK3576.

---

This workspace is not a Git repository. Commit steps are intentionally replaced with explicit test and evidence checkpoints.

## File Structure

- Modify `engineering/server/src/visit-store.js`: safe previsit details and postvisit projection.
- Modify `engineering/server/src/http-server.js`: postvisit JSON and QR device routes.
- Modify `engineering/server/src/session.js`: session-end callback.
- Modify `engineering/server/src/stream-server.js`: pass session-end callback.
- Modify `engineering/server/src/local-system.js`: generate drafts when a consultation ends.
- Modify `engineering/server/test/visit-store.test.js`: projection privacy tests.
- Modify `engineering/server/test/http-server.test.js`: postvisit gate and QR tests.
- Modify `engineering/server/test/session.test.js`: session-end callback test.
- Modify `engineering/android/app/src/main/java/com/patientservice/dentalagent/PrevisitState.java`: parse complete safe intake details.
- Create `engineering/android/app/src/main/java/com/patientservice/dentalagent/PostvisitState.java`: parse approved postvisit projection.
- Create `engineering/android/app/src/main/java/com/patientservice/dentalagent/PostvisitClient.java`: postvisit HTTP/PNG access.
- Create `engineering/android/app/src/main/java/com/patientservice/dentalagent/PostvisitCoordinator.java`: polling lifecycle.
- Create `engineering/android/app/src/main/java/com/patientservice/dentalagent/VisitStagePolicy.java`: pure navigation decisions.
- Modify `engineering/android/app/src/main/java/com/patientservice/dentalagent/MainActivity.java`: three page containers and cross-page interaction.
- Modify/create matching Android unit tests and RK shell regression tests.

### Task 1: Expand the device-safe previsit projection

**Files:**
- Modify: `engineering/server/test/visit-store.test.js`
- Modify: `engineering/server/src/visit-store.js`
- Modify: `engineering/android/app/src/test/java/com/patientservice/dentalagent/PrevisitStateTest.java`
- Modify: `engineering/android/app/src/main/java/com/patientservice/dentalagent/PrevisitState.java`

- [ ] **Step 1: Write failing server projection tests**

Assert that a submitted projection contains `intakeDetails` with exactly these keys:

```js
assert.deepEqual(Object.keys(device.intakeDetails).sort(), [
  'aiConsent', 'allergies', 'anesthesiaIssues', 'audioConsent',
  'bleedingRisk', 'concerns', 'goal', 'medicalHistory', 'medications',
  'pregnancy', 'previousDental', 'wantsAlternatives', 'wantsCosts',
  'wantsRecovery',
]);
assert.equal(device.intakeDetails.medicalHistory, intake.medicalHistory);
assert.equal(device.intakeDetails.wantsCosts, true);
for (const key of ['publicToken', 'conversation', 'doctorDraft', 'patientDraft']) {
  assert.equal(key in device, false);
}
```

- [ ] **Step 2: Run the focused server test and verify RED**

Run:

```bash
cd engineering/server
node --test --test-name-pattern='device previsit projection'
```

Expected: FAIL because `intakeDetails` is absent.

- [ ] **Step 3: Add the minimal safe projection**

In `getDevicePrevisit`, retain the six-field `summary` and add:

```js
intakeDetails: intake ? Object.fromEntries(
  INTAKE_FIELDS.map((field) => [field, clone(intake[field])]),
) : null,
```

Do not expose the token or internal clinical fields.

- [ ] **Step 4: Write failing Android parser tests**

Add a submitted fixture containing string and boolean details, then assert:

```java
assertEquals("高血压", state.intakeDetails.get("medicalHistory"));
assertEquals("true", state.intakeDetails.get("wantsCosts"));
assertEquals("true", state.intakeDetails.get("aiConsent"));
```

- [ ] **Step 5: Run the focused Android parser test and verify RED**

Run:

```bash
cd engineering/android
JAVA_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/jdk17' \
ANDROID_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/android-sdk' \
'/Users/pp/AAA开发项目/gpt-mic/.tools/gradle/gradle-8.13/bin/gradle' \
  :app:testDebugUnitTest --tests '*PrevisitStateTest' --rerun-tasks
```

Expected: FAIL because `intakeDetails` is absent.

- [ ] **Step 6: Parse allowlisted details**

Add an immutable `Map<String,String> intakeDetails` and parse only the 14 server keys. Convert booleans with `String.valueOf(source.optBoolean(key, false))`; parse text with `optString`.

- [ ] **Step 7: Run focused server and Android tests and verify GREEN**

Expected: all focused tests pass.

### Task 2: Add the approved postvisit device boundary

**Files:**
- Modify: `engineering/server/test/visit-store.test.js`
- Modify: `engineering/server/test/http-server.test.js`
- Modify: `engineering/server/src/visit-store.js`
- Modify: `engineering/server/src/http-server.js`

- [ ] **Step 1: Write failing store tests for unpublished and published states**

Use this contract:

```js
assert.deepEqual(store.getDevicePostvisit('RK-DEMO-001'), {
  visitId: 'RK-DEMO-001',
  status: 'not_ready',
  summaryVersion: 0,
  approvedAt: null,
  summary: null,
});
```

After draft generation, expect `pending_approval` with `summary: null`. After publishing, expect `published`, version `1`, approved timestamp, and the immutable published content. After access revocation, expect `revoked` with `summary: null`. Assert that doctor draft, patient draft, token, conversation, critical entities, and historical versions are absent.

- [ ] **Step 2: Run the store tests and verify RED**

Expected: FAIL because `getDevicePostvisit` does not exist.

- [ ] **Step 3: Implement `getDevicePostvisit(id)`**

Map store state as follows:

```js
const published = visit.publishedVersions.at(-1);
const status = visit.patientAccessRevokedAt
  ? 'revoked'
  : published
  ? 'published'
  : visit.patientDraft
    ? 'pending_approval'
    : 'not_ready';
return {
  visitId: visit.id,
  status,
  summaryVersion: published?.version ?? 0,
  approvedAt: published?.approvedAt ?? null,
  summary: published ? clone(published.content) : null,
};
```

Add `patientAccessRevokedAt: null` at visit creation and `revokePatientAccess(id, { actorRole })`; accept only `admin` or `doctor`, require an existing published version, and preserve immutable versions while hiding them from public/device projections.

- [ ] **Step 4: Write failing HTTP tests**

Cover:

```text
GET /api/device/visits/:id/postvisit              200 for every known visit
GET /api/device/visits/:id/postvisit-qr.png       409 before publish
GET /api/device/visits/:id/postvisit-qr.png       200 PNG after publish
POST /api/admin/visits/:id/revoke-patient-access  200 after publish
GET public/device summary and QR after revoke      403 or hidden revoked state
GET both routes for an unknown visit              404
```

Assert that the postvisit QR encodes the patient H5 URL server-side and the JSON never contains `publicToken`.

- [ ] **Step 5: Implement the postvisit routes**

The JSON route adds `qrPngUrl` only when status is `published`. The PNG route first calls `getDevicePostvisit`; throw `new Error('patient summary is not published')` unless published, then generate the same patient H5 QR used by the previsit route. The admin revocation route invokes `revokePatientAccess`. `getPublicVisit` must reject revoked access and `errorStatus` maps the revoked error to HTTP 403.

- [ ] **Step 6: Run all server tests and verify GREEN**

Run `node --test`; expected zero failures.

### Task 3: Generate review drafts when the consultation ends

**Files:**
- Modify: `engineering/server/test/session.test.js`
- Modify: `engineering/server/src/session.js`
- Modify: `engineering/server/src/stream-server.js`
- Modify: `engineering/server/src/local-system.js`

- [ ] **Step 1: Write a failing session callback test**

Construct `DentalAgentSession` with:

```js
onSessionEnded: async ({ visitId }) => ended.push(visitId),
```

Send `session.start`, then `session.end`, and assert `ended` equals the visit ID before the `session.ended` event is emitted.

- [ ] **Step 2: Run the focused test and verify RED**

Expected: FAIL because the callback is ignored.

- [ ] **Step 3: Implement and propagate `onSessionEnded`**

Add a default async callback to `DentalAgentSession` and `createDentalAgentServer`. In `session.end`, reset audio state, await the callback, then send `session.ended`.

- [ ] **Step 4: Connect the local store**

In `createLocalDentalAgentSystem`, pass:

```js
onSessionEnded: async ({ visitId }) => {
  store.generateDrafts(visitId);
  logger(`visit drafts generated visitId=${visitId}`);
},
```

- [ ] **Step 5: Run all server tests and verify GREEN**

Expected: no regressions in session, stream server, or HTTP tests.

### Task 4: Add Android postvisit state and polling

**Files:**
- Create: `engineering/android/app/src/test/java/com/patientservice/dentalagent/PostvisitStateTest.java`
- Create: `engineering/android/app/src/test/java/com/patientservice/dentalagent/PostvisitClientTest.java`
- Create: `engineering/android/app/src/test/java/com/patientservice/dentalagent/PostvisitCoordinatorTest.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/PostvisitState.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/PostvisitClient.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/PostvisitCoordinator.java`

- [ ] **Step 1: Write failing parser tests**

The state contract is:

```java
enum Type { NOT_READY, PENDING_APPROVAL, PUBLISHED, REVOKED }
String visitId;
int summaryVersion;
String approvedAt;
String qrPngUrl;
Map<String, String> summary;
```

Assert unknown status throws, unpublished input produces an empty summary, and published input parses only `discussion`, `plan`, `fees`, `instructions`, `warningSigns`, `followUp`, and `teachBackQuestions`.

- [ ] **Step 2: Implement the parser and verify GREEN**

Keep maps immutable and flatten `teachBackQuestions` into newline-separated display text for the first device iteration.

- [ ] **Step 3: Write failing HTTP client tests**

Use the existing raw `ServerSocket` fixture pattern from `PrevisitClientTest`. Cover JSON success, PNG success, 409, 404, and closed-client behavior.

- [ ] **Step 4: Implement `PostvisitClient`**

Use one background executor, 3-second connect timeout, 5-second read timeout, 1 MiB JSON limit, 2 MiB PNG limit, URL-encoded visit ID, and the same callback signature as `PrevisitClient`.

- [ ] **Step 5: Write failing coordinator tests**

Verify that polling continues for `NOT_READY` and `PENDING_APPROVAL`, stops for `PUBLISHED` and `REVOKED`, stops when the page closes, and ignores callbacks after coordinator close.

- [ ] **Step 6: Implement `PostvisitCoordinator` and verify GREEN**

Expose `start()`, `refresh()`, `openQr()`, `closeQr()`, and `close()` without owning Android UI types.

### Task 5: Introduce pure three-stage navigation policy

**Files:**
- Create: `engineering/android/app/src/test/java/com/patientservice/dentalagent/VisitStagePolicyTest.java`
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/VisitStagePolicy.java`

- [ ] **Step 1: Write failing policy tests**

Use:

```java
enum Stage { PREVISIT, CONSULTATION, POSTVISIT }
record Decision(Stage stage, boolean pauseMic, String restrictionMessage) {}
```

Test these decisions:

- manual navigation always displays the selected page;
- leaving consultation while listening sets `pauseMic=true`;
- `afterConsultationBegin()` returns consultation;
- `afterConsultationEnd()` returns postvisit;
- postvisit before end carries `沟通尚未结束，暂无诊后小结`.

- [ ] **Step 2: Run and verify RED**

Expected: compile failure because the class is absent.

- [ ] **Step 3: Implement the minimal pure policy**

No Android imports are allowed in this file. Return immutable decisions only.

- [ ] **Step 4: Run and verify GREEN**

Expected: all policy tests pass.

### Task 6: Refactor MainActivity into three independent pages

**Files:**
- Modify: `engineering/android/app/src/main/java/com/patientservice/dentalagent/MainActivity.java`
- Modify: `engineering/android/test_previsit_ui_contract.sh`
- Create: `engineering/android/test_three_stage_ui_contract.sh`

- [ ] **Step 1: Write a failing source/UI contract**

Require source labels and methods for:

```text
① 诊前
② 诊中
③ 诊后
查看完整诊前信息
收起完整信息
结束并生成小结
显示患者手机二维码
showStage(VisitStagePolicy.Stage stage)
```

Also assert `showPrevisitQr()` is referenced only from the previsit page builder and not from the consultation page builder.

- [ ] **Step 2: Run the contract and verify RED**

Expected: missing stage navigation and page builder labels.

- [ ] **Step 3: Build the fixed navigation and page container**

Change the Activity root to:

```text
top bar (84dp)
stage navigation (64dp)
FrameLayout stage container (weight 1)
```

Create and retain three page Views. `showStage` changes visibility and selected tab styling without re-running `setupServices()`.

- [ ] **Step 4: Move existing functions into their owning pages**

- Previsit: current previsit card, summary, QR and start button.
- Consultation: transcript, translation, entities, history and audio controls.
- Postvisit: status, approved patient summary and patient QR.

The previsit QR button must not be present in consultation or postvisit View hierarchies.

- [ ] **Step 5: Add the dentist full-intake panel**

Render six summary rows by default. Add an initially collapsed `ScrollView` populated from `latestPrevisitState.intakeDetails` with the 14 labeled fields. Boolean values render as explicit Chinese labels. The panel is read-only: use `TextView`, never `EditText`.

- [ ] **Step 6: Connect navigation transitions**

- `beginConsultation()` calls `showStage(CONSULTATION)` after the business gate succeeds.
- Manual navigation away from an actively listening consultation invokes `controller.pause()` and changes the pause button to `继续`.
- Returning to consultation does not call `controller.resume()`.
- `endSession()` shows a confirmation dialog; confirmed end sends `session.end`, marks the session ended, starts postvisit polling, and calls `showStage(POSTVISIT)`.

- [ ] **Step 7: Render postvisit states**

- Not ready: `沟通尚未结束，暂无诊后小结` or generation wait state.
- Pending approval: `患者小结待医生在 Web 确认`; no summary and no QR button.
- Published: render the latest approved content and enable `显示患者手机二维码`.
- Revoked: hide any previously rendered summary and QR, and show `患者访问已撤销`.
- Error: show refresh without exposing draft content.

- [ ] **Step 8: Run unit and source contracts and verify GREEN**

Run all Android unit tests plus both contract scripts.

### Task 7: RK integration and regression verification

**Files:**
- Modify: `engineering/android/test_submitted_qr_dialog.sh`
- Create: `engineering/android/test_three_stage_rk.sh`
- Modify: `engineering/evidence/README.md`

- [ ] **Step 1: Extend the submitted QR regression**

Navigate to `① 诊前` before finding the QR button. Assert the dialog remains visible after two seconds for an already submitted visit.

- [ ] **Step 2: Add a three-stage RK regression**

Using UIAutomator and ADB, assert:

```text
诊前 page: QR button and full-intake button present; translation controls absent
诊中 page: translation controls present; previsit QR button absent
诊后 page before publish: no summary body and no patient QR button
begin action: automatically selects ② 诊中
end confirmation: automatically selects ③ 诊后
```

- [ ] **Step 3: Verify microphone lifecycle under navigation stress**

Start capture, alternate among all three tabs and both speakers, then assert one or zero `tinycap` processes as appropriate, no microphone errors, and no PCM growth while outside the consultation page.

- [ ] **Step 4: Publish a patient summary through the doctor endpoint**

Generate/update/confirm/publish using the existing doctor APIs. Wait for RK polling, assert approved patient summary appears, then open the patient QR and validate the PNG signature and LAN patient URL.

- [ ] **Step 5: Run fresh complete verification**

Run:

```bash
cd engineering/server && node --test
cd ../android && JAVA_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/jdk17' \
ANDROID_HOME='/Users/pp/AAA开发项目/gpt-mic/.tools/android-sdk' \
'/Users/pp/AAA开发项目/gpt-mic/.tools/gradle/gradle-8.13/bin/gradle' \
  :app:testDebugUnitTest :app:assembleDebug --rerun-tasks
cd ../../ && bash engineering/test-scripts.sh
bash engineering/android/test_main_activity_bootstrap.sh
bash engineering/android/test_previsit_ui_contract.sh
bash engineering/android/test_three_stage_ui_contract.sh
```

Expected: zero test failures and successful APK generation.

- [ ] **Step 6: Install the final APK and leave RK in a safe state**

Restore USB reverse mappings for 8765/8780, install the APK, run the RK regression, stop capture, and leave the App on `① 诊前` with the submitted patient summary visible.

- [ ] **Step 7: Capture evidence**

Save screenshots for the three pages, expanded intake, previsit QR, pending postvisit, published postvisit, and patient QR under `engineering/evidence/`, then update the evidence index.

# RK Realtime Agent Panel Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a safe realtime Agent panel to the RK consultation screen with structured clinical communication fields, provenance labels, and doctor-only gates for clinical conclusions.

**Architecture:** A pure Java `RealtimeAgentPanelState` owns panel entries and enforces provenance rules independently from Android views. `MainActivity` seeds it from the submitted previsit projection, applies only final utterances and final entity events, and renders a compact scrollable right-side panel. Observation, option, effect, risk, and fee conclusions accept only explicit doctor-originated entries and otherwise remain empty with a doctor-only notice.

**Tech Stack:** Java, Android SDK programmatic UI, JUnit 4, existing framed TCP event flow.

---

### Task 1: Provenance-safe Agent state

**Files:**
- Create: `engineering/android/app/src/main/java/com/patientservice/dentalagent/RealtimeAgentPanelState.java`
- Create: `engineering/android/app/src/test/java/com/patientservice/dentalagent/RealtimeAgentPanelStateTest.java`

- [ ] Write failing tests proving previsit seeding, final patient/doctor utterance routing, entity provenance, and rejection of patient-originated clinical conclusions.
- [ ] Run `:app:testDebugUnitTest --tests com.patientservice.dentalagent.RealtimeAgentPanelStateTest` and confirm RED.
- [ ] Implement the smallest state model that passes those tests.
- [ ] Re-run the targeted test and confirm GREEN.

### Task 2: Consultation Agent panel UI

**Files:**
- Modify: `engineering/android/app/src/main/java/com/patientservice/dentalagent/MainActivity.java`
- Modify: `engineering/android/test_three_stage_ui_contract.sh`

- [ ] Extend the UI contract test with the required panel labels and confirm RED.
- [ ] Replace the old instruction-only sidebar with a status header plus scrollable Agent sections.
- [ ] Seed the panel when submitted previsit data arrives.
- [ ] Apply only `transcript.final` and `entity.detected` events; partial text must never enter the panel.
- [ ] Show provenance as `患者诊前填写 / 患者原话 / 医生原话 / 医生确认` and mark unconfirmed clinical items `待医生确认`.
- [ ] Run UI contract and all Android unit tests.

### Task 3: RK build and validation

**Files:**
- Evidence: `engineering/evidence/test-2026-07-27-agent-panel.png`

- [ ] Build and install the debug APK with `engineering/scripts/build_install_rk.sh`.
- [ ] Run one Chinese patient utterance and one Thai dentist utterance.
- [ ] Verify the panel shows previsit complaint/history, source-tagged exact utterances, pending entities, and doctor-only empty states without invented conclusions.
- [ ] Pause capture and save a final RK screenshot.


# Local Visit Loop Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Extend the RK engineering validation into a local-LAN pre-visit, in-visit and post-visit loop with QR patient H5, dentist review and dentist-approved patient summary.

**Architecture:** A shared in-memory `VisitStore` owns visit, intake, conversation, drafts, approval and teach-back state. The existing Node process hosts the RK TCP service on 8765 and a dependency-light HTTP service on 8780. Static patient/admin/dentist pages consume JSON APIs; public patient access uses a random visit token while clinical approval remains on the local dentist page.

**Tech Stack:** Node.js 22 built-ins, `node:test`, `qrcode` 1.5.4, HTML/CSS/vanilla JavaScript, existing RK Java client.

**Safety:** Demo data only; no photos, autonomous diagnosis, treatment recommendation, raw-audio persistence or administrator approval of medical content.

---

### Task 1: Visit domain model

**Files:**
- Create: `engineering/server/src/visit-store.js`
- Test: `engineering/server/test/visit-store.test.js`

- [ ] Write failing tests for visit creation, structured intake, conversation append, independent doctor/patient drafts, dentist-only publish, immutable published version and teach-back recording.
- [ ] Run `node --test test/visit-store.test.js` and verify failure because the module is missing.
- [ ] Implement `VisitStore` with in-memory demo data and explicit state transitions.
- [ ] Run the test and verify all domain cases pass.

### Task 2: HTTP API and QR

**Files:**
- Create: `engineering/server/src/http-server.js`
- Test: `engineering/server/test/http-server.test.js`
- Modify: `engineering/server/package.json`

- [ ] Write failing integration tests for admin visit creation, patient token lookup, intake submission, dentist draft update, publish validation, patient visibility and SVG QR response.
- [ ] Install `qrcode@1.5.4` and run tests to verify failure because HTTP routes are missing.
- [ ] Implement JSON/body limits, role-specific response projections and QR URLs based on `PUBLIC_BASE_URL` or detected LAN IPv4.
- [ ] Run integration tests and verify all HTTP status/body contracts.

### Task 3: Patient H5

**Files:**
- Create: `engineering/server/public/patient.html`
- Create: `engineering/server/public/ui.css`
- Create: `engineering/server/public/patient.js`
- Test: `engineering/server/test/static-pages.test.js`

- [ ] Write failing static-page tests for language selector, required dental intake fields, AI/audio consent, no photo field, published-summary gate and teach-back controls.
- [ ] Implement responsive Chinese/English/Thai UI and form validation.
- [ ] Run static-page and HTTP tests.

### Task 4: Admin and dentist pages

**Files:**
- Create: `engineering/server/public/admin.html`
- Create: `engineering/server/public/admin.js`
- Create: `engineering/server/public/doctor.html`
- Create: `engineering/server/public/doctor.js`

- [ ] Extend failing static-page tests for visit creation/QR and dentist original-evidence, edit, reject, entity-confirm and publish controls.
- [ ] Implement the admin setup page and dentist review page.
- [ ] Verify admin cannot call publish and unapproved patient draft is absent from the public API.

### Task 5: RK conversation association

**Files:**
- Modify: `engineering/server/src/session.js`
- Modify: `engineering/server/src/server.js`
- Modify: `engineering/server/test/session.test.js`

- [ ] Write failing test proving final RK transcript/translation appends to the matching `visitId`.
- [ ] Add a final-result callback without logging medical content.
- [ ] Start TCP and HTTP servers from one process with a shared `VisitStore`.
- [ ] Run all server tests.

### Task 6: LAN verification

**Files:**
- Modify: `engineering/README.md`
- Modify: `engineering/evidence/README.md`

- [ ] Start services on `0.0.0.0:8780` and confirm local/LAN health endpoints.
- [ ] Create the demo visit, render QR, submit intake, inspect dentist summary, publish patient summary and submit teach-back.
- [ ] Verify the patient API never exposes doctor draft, internal entities or unpublished content.
- [ ] Record the LAN URL, completed checks and hardware blocks; keep speaker/TTS audible verification blocked until a speaker is attached.


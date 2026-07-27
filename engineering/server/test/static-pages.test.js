import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import test from 'node:test';

const publicDir = path.resolve('public');

async function source(name) {
  return readFile(path.join(publicDir, name), 'utf8');
}

test('patient H5 includes three languages structured dental intake consent and summary gate', async () => {
  const [html, script] = await Promise.all([source('patient.html'), source('patient.js')]);

  for (const field of [
    'goal', 'concerns', 'previousDental', 'medicalHistory', 'allergies', 'medications',
    'pregnancy', 'anesthesiaIssues', 'bleedingRisk', 'wantsCosts', 'wantsRecovery',
    'wantsAlternatives', 'consentAi', 'consentAudio', 'consentSummary',
  ]) {
    assert.match(html, new RegExp(`name="${field}"`));
  }
  assert.doesNotMatch(html, /photo|照片|ภาพถ่าย/i);
  assert.match(html, /id="language"/);
  assert.match(html, /id="intake-view"/);
  assert.match(html, /id="summary-view"/);
  assert.match(html, /id="teach-back"/);
  assert.match(script, /zh:\s*\{/);
  assert.match(script, /en:\s*\{/);
  assert.match(script, /th:\s*\{/);
  assert.match(script, /summaryVersion/);
  assert.match(script, /\/teach-back/);
});

test('admin page creates visit and displays patient QR and endpoint links', async () => {
  const [html, script] = await Promise.all([source('admin.html'), source('admin.js')]);

  assert.match(html, /id="create-visit"/);
  assert.match(html, /name="patientName"/);
  assert.match(html, /name="dentistName"/);
  assert.match(html, /id="patient-qr"/);
  assert.match(script, /\/api\/admin\/visits/);
  assert.match(script, /publicToken/);
  assert.match(script, /doctorToken/);
});

test('dentist page contains source evidence entity confirmation draft editing and publish controls', async () => {
  const [html, script] = await Promise.all([source('doctor.html'), source('doctor.js')]);

  assert.match(html, /id="intake-summary"/);
  assert.match(html, /id="conversation-evidence"/);
  assert.match(html, /id="critical-entities"/);
  assert.match(html, /id="doctor-draft"/);
  assert.match(html, /id="patient-draft"/);
  assert.match(html, /id="publish-summary"/);
  assert.match(script, /confirm-entities/);
  assert.match(script, /input\.checked\s*=\s*Boolean\(visit\.criticalEntitiesConfirmed\)/);
  assert.match(script, /patient-draft/);
  assert.match(script, /\/publish/);
  assert.doesNotMatch(script, /\/api\/admin\/.*publish/);
});

test('shared UI stylesheet supports phone width without horizontal overflow', async () => {
  const css = await source('ui.css');
  assert.match(css, /@media\s*\(max-width:\s*720px\)/);
  assert.match(css, /max-width:\s*100%/);
  assert.match(css, /overflow-wrap/);
});

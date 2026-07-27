import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import test from 'node:test';

const publicDir = path.resolve('public');
const source = (name) => readFile(path.join(publicDir, name), 'utf8');

test('admin page uses local access token and renders resumable five-stage visits', async () => {
  const [html, script] = await Promise.all([source('admin.html'), source('admin.js')]);
  assert.match(html, /name="adminToken"/);
  assert.doesNotMatch(html, /name="adminToken"[^>]*value="local-admin"/);
  assert.match(html, /配对码/);
  assert.match(html, /下一步/);
  assert.match(script, /Authorization/);
  assert.match(script, /stageLabels/);
  assert.match(script, /doctorToken/);
  assert.match(script, /pairingCode/);
});

test('patient page collects explicit versioned consent and polls only while waiting', async () => {
  const [html, script] = await Promise.all([source('patient.html'), source('patient.js')]);
  for (const name of ['consentAi', 'consentAudio', 'consentSummary']) {
    assert.match(html, new RegExp(`name="${name}"`));
  }
  assert.match(html, /id="verification-view"/);
  assert.match(html, /name="patientCode"/);
  assert.match(script, /patientSessionToken/);
  assert.match(script, /sessionStorage/);
  assert.match(script, /Authorization/);
  assert.match(script, /consent-v1/);
  assert.match(script, /setInterval/);
  assert.match(script, /clearInterval/);
  assert.match(script, /summaryLabels/);
});

test('doctor page requires token and separates record confirmation from multilingual publication', async () => {
  const [html, script] = await Promise.all([source('doctor.html'), source('doctor.js')]);
  assert.match(html, /id="confirm-record"/);
  assert.match(html, /name="previewConfirmed"/);
  assert.match(html, /data-summary-scope="source"/);
  assert.match(html, /data-summary-scope="patient"/);
  assert.match(script, /doctorToken/);
  assert.match(script, /Authorization/);
  assert.match(script, /confirm-record/);
  assert.match(script, /previewConfirmed/);
});

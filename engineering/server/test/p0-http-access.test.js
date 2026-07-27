import assert from 'node:assert/strict';
import test from 'node:test';

import { createVisitHttpServer } from '../src/http-server.js';
import { VisitStore } from '../src/visit-store.js';

async function fixture() {
  let index = 0;
  const store = new VisitStore({
    tokenFactory: () => `secret-${++index}`,
    codeFactory: () => '482931',
    now: () => '2026-07-27T08:00:00.000Z',
  });
  const server = createVisitHttpServer({
    store, host: '127.0.0.1', port: 0, logger: () => {},
    adminToken: 'local-admin-secret',
    publicBaseUrl: 'http://clinic.test',
  });
  const address = await server.start();
  return { store, server, baseUrl: `http://127.0.0.1:${address.port}` };
}

async function jsonRequest(url, { method = 'GET', token, body } = {}) {
  const headers = {};
  if (token) headers.authorization = `Bearer ${token}`;
  if (body) headers['content-type'] = 'application/json';
  const response = await fetch(url, {
    method, headers, body: body ? JSON.stringify(body) : undefined,
  });
  return { response, json: await response.json() };
}

const visitInput = {
  id: 'VISIT-001', patientName: 'Test Patient', dentistName: 'Dr. Anan',
  patientLanguage: 'en', doctorLanguage: 'th',
};

const intake = {
  goal: 'Understand tooth pain', concerns: 'Pain for three days',
  consent: {
    ai: 'accepted', audio: 'accepted', summary: 'accepted',
    language: 'en', textVersion: 'consent-v1',
  },
};

test('admin and doctor routes enforce their local bearer tokens', async (t) => {
  const { server, baseUrl } = await fixture();
  t.after(() => server.stop());

  const denied = await jsonRequest(`${baseUrl}/api/admin/visits`, {
    method: 'POST', body: visitInput,
  });
  assert.equal(denied.response.status, 403);

  const created = await jsonRequest(`${baseUrl}/api/admin/visits`, {
    method: 'POST', token: 'local-admin-secret', body: visitInput,
  });
  assert.equal(created.response.status, 201);
  assert.match(created.json.doctorUrl, /doctorToken=secret-2/);

  const doctorDenied = await jsonRequest(`${baseUrl}/api/doctor/visits/VISIT-001`);
  assert.equal(doctorDenied.response.status, 403);
  const doctorAllowed = await jsonRequest(`${baseUrl}/api/doctor/visits/VISIT-001`, {
    token: created.json.visit.doctorToken,
  });
  assert.equal(doctorAllowed.response.status, 200);
});

test('device pairing and identity endpoints enforce the consultation gate', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  const visit = store.createVisit(visitInput);
  store.submitIntake(visit.publicToken, intake);

  const paired = await jsonRequest(`${baseUrl}/api/device/pair`, {
    method: 'POST', body: { pairingCode: visit.pairingCode, deviceId: 'RK-ROOM-01' },
  });
  assert.equal(paired.response.status, 200);
  const token = paired.json.binding.deviceToken;

  const stateDenied = await jsonRequest(`${baseUrl}/api/device/visits/${visit.id}/previsit`);
  assert.equal(stateDenied.response.status, 403);
  const stateAllowed = await jsonRequest(`${baseUrl}/api/device/visits/${visit.id}/previsit`, { token });
  assert.equal(stateAllowed.response.status, 200);

  const blocked = await jsonRequest(`${baseUrl}/api/device/consultation/start`, {
    method: 'POST', token, body: {},
  });
  assert.equal(blocked.response.status, 409);

  const confirmed = await jsonRequest(`${baseUrl}/api/device/identity/confirm`, {
    method: 'POST', token, body: {},
  });
  assert.equal(confirmed.response.status, 200);
  const started = await jsonRequest(`${baseUrl}/api/device/consultation/start`, {
    method: 'POST', token, body: {},
  });
  assert.equal(started.json.workflow.stage, 'consultation');
  const ended = await jsonRequest(`${baseUrl}/api/device/consultation/end`, {
    method: 'POST', token, body: {},
  });
  assert.equal(ended.json.workflow.stage, 'doctor_confirmation');
});

test('patient QR token requires a second code before medical data is returned', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  const visit = store.createVisit(visitInput);

  const denied = await jsonRequest(`${baseUrl}/api/public/visits/${visit.publicToken}`);
  assert.equal(denied.response.status, 403);
  const wrong = await jsonRequest(`${baseUrl}/api/public/visits/${visit.publicToken}/verify`, {
    method: 'POST', body: { code: '000000' },
  });
  assert.equal(wrong.response.status, 403);
  const verified = await jsonRequest(`${baseUrl}/api/public/visits/${visit.publicToken}/verify`, {
    method: 'POST', body: { code: visit.patientCode },
  });
  assert.equal(verified.response.status, 200);
  assert.ok(verified.json.patientSessionToken);
  const allowed = await jsonRequest(`${baseUrl}/api/public/visits/${visit.publicToken}`, {
    token: verified.json.patientSessionToken,
  });
  assert.equal(allowed.response.status, 200);
  assert.equal(allowed.json.visit.id, visit.id);
});

test('strict HTTP workflow closes from doctor review to patient confirmation', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  const visit = store.createVisit(visitInput);
  store.submitIntake(visit.publicToken, intake);
  const binding = store.pairDevice(visit.pairingCode, 'RK-ROOM-01');
  store.confirmIdentity(binding.deviceToken);
  store.beginConsultation(binding.deviceToken);
  store.endConsultation(binding.deviceToken);
  const doctor = visit.doctorToken;

  const savedRecord = await jsonRequest(`${baseUrl}/api/doctor/visits/${visit.id}/doctor-draft`, {
    method: 'PUT', token: doctor, body: { examinationObservation: 'Exam completed.' },
  });
  assert.equal(savedRecord.response.status, 200);
  const confirmedRecord = await jsonRequest(`${baseUrl}/api/doctor/visits/${visit.id}/confirm-record`, {
    method: 'POST', token: doctor, body: {},
  });
  assert.equal(confirmedRecord.response.status, 200);
  const confirmedEntities = await jsonRequest(`${baseUrl}/api/doctor/visits/${visit.id}/confirm-entities`, {
    method: 'POST', token: doctor, body: { labels: [] },
  });
  assert.equal(confirmedEntities.response.status, 200);
  const content = {
    discussion: 'Discussed tooth pain.', plan: 'Complete an examination.', fees: 'Confirm with clinic.',
    instructions: 'Follow clinic instructions.', warningSigns: 'Contact clinic for swelling.',
    followUp: 'Return after examination.', teachBackQuestions: ['What is next?', 'When should you call?'],
  };
  const savedSummary = await jsonRequest(`${baseUrl}/api/doctor/visits/${visit.id}/patient-draft`, {
    method: 'PUT', token: doctor, body: { sourceContent: content, patientContent: content },
  });
  assert.equal(savedSummary.response.status, 200);
  const published = await jsonRequest(`${baseUrl}/api/doctor/visits/${visit.id}/publish`, {
    method: 'POST', token: doctor,
    body: { previewRevision: savedSummary.json.patientDraftRevision },
  });
  assert.equal(published.response.status, 201);

  const verified = await jsonRequest(`${baseUrl}/api/public/visits/${visit.publicToken}/verify`, {
    method: 'POST', body: { code: visit.patientCode },
  });
  const patientToken = verified.json.patientSessionToken;
  assert.equal(verified.json.visit.summary.plan, content.plan);
  const partial = await jsonRequest(`${baseUrl}/api/public/visits/${visit.publicToken}/teach-back`, {
    method: 'POST', token: patientToken,
    body: { answers: [{ questionIndex: 0, answer: 'Complete an examination.' }] },
  });
  assert.equal(partial.response.status, 400);
  const teachBack = await jsonRequest(`${baseUrl}/api/public/visits/${visit.publicToken}/teach-back`, {
    method: 'POST', token: patientToken,
    body: { answers: [
      { questionIndex: 0, answer: 'Complete an examination.' },
      { questionIndex: 1, answer: 'Call when swelling occurs.' },
    ] },
  });
  assert.equal(teachBack.response.status, 200);
  const finalView = await jsonRequest(`${baseUrl}/api/public/visits/${visit.publicToken}`, {
    token: patientToken,
  });
  assert.equal(finalView.json.visit.stageStatus, 'completed');
  assert.equal(finalView.json.visit.nextAction, 'none');
});

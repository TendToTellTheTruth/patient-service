import assert from 'node:assert/strict';
import test from 'node:test';

import { createVisitHttpServer } from '../src/http-server.js';
import { VisitStore } from '../src/visit-store.js';

async function fixture({ qrCode } = {}) {
  let tokenIndex = 0;
  const store = new VisitStore({
    now: () => '2026-07-23T06:00:00.000Z',
    tokenFactory: () => `public-${++tokenIndex}`,
  });
  const server = createVisitHttpServer({
    store,
    host: '127.0.0.1',
    port: 0,
    publicBaseUrl: 'http://192.168.100.40:8780',
    logger: () => {},
    qrCode,
  });
  const address = await server.start();
  return {
    store,
    server,
    baseUrl: `http://127.0.0.1:${address.port}`,
  };
}

async function jsonRequest(url, { method = 'GET', body } = {}) {
  const response = await fetch(url, {
    method,
    headers: body ? { 'content-type': 'application/json' } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  });
  const json = await response.json();
  return { response, json };
}

const intake = {
  goal: '了解右下后牙疼痛',
  concerns: '咬硬东西会疼，平时不疼',
  previousDental: '补牙',
  medicalHistory: '无',
  allergies: '青霉素过敏',
  medications: '无',
  pregnancy: '不适用',
  anesthesiaIssues: '否',
  bleedingRisk: '否',
  wantsCosts: true,
  wantsRecovery: true,
  wantsAlternatives: true,
  aiConsent: true,
  audioConsent: true,
};

function publishSummary(store) {
  store.submitIntake('public-1', intake);
  store.generateDrafts('RK-DEMO-001');
  store.confirmCriticalEntities('RK-DEMO-001', ['过敏：青霉素']);
  store.updatePatientDraft('RK-DEMO-001', {
    plan: '先检查，再由牙医确认治疗路径。',
    fees: '待门诊确认。',
  });
  store.publishPatientSummary('RK-DEMO-001', { actorRole: 'doctor' });
}

test('admin creates a visit with LAN patient doctor and QR URLs', async (t) => {
  const { server, baseUrl } = await fixture();
  t.after(() => server.stop());

  const { response, json } = await jsonRequest(`${baseUrl}/api/admin/visits`, {
    method: 'POST',
    body: {
      id: 'RK-DEMO-001',
      patientName: '演示患者',
      dentistName: 'Dr. Anan',
      patientLanguage: 'zh',
      doctorLanguage: 'th',
    },
  });

  assert.equal(response.status, 201);
  assert.equal(json.visit.publicToken, 'public-1');
  assert.equal(json.patientUrl, 'http://192.168.100.40:8780/patient.html?token=public-1');
  assert.equal(
    json.doctorUrl,
    'http://192.168.100.40:8780/doctor.html?visitId=RK-DEMO-001&doctorToken=public-2',
  );
  assert.match(json.qrUrl, /\/api\/admin\/visits\/RK-DEMO-001\/qr\.svg$/);
});

test('patient submits intake and public response excludes internal medical drafts', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  store.createVisit({
    id: 'RK-DEMO-001', patientName: '演示患者', dentistName: 'Dr. Anan',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });

  const submitted = await jsonRequest(`${baseUrl}/api/public/visits/public-1/intake`, {
    method: 'PUT',
    body: { ...intake, photoConsent: true },
  });
  const visible = await jsonRequest(`${baseUrl}/api/public/visits/public-1`);

  assert.equal(submitted.response.status, 200);
  assert.equal(visible.json.visit.intake.allergies, '青霉素过敏');
  assert.equal('photoConsent' in visible.json.visit.intake, false);
  assert.equal('doctorDraft' in visible.json.visit, false);
  assert.equal('criticalEntities' in visible.json.visit, false);
});

test('dentist generates edits confirms and publishes while admin publish route is absent', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  store.createVisit({
    id: 'RK-DEMO-001', patientName: '演示患者', dentistName: 'Dr. Anan',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });
  store.submitIntake('public-1', intake);

  const drafts = await jsonRequest(`${baseUrl}/api/doctor/visits/RK-DEMO-001/drafts`, {
    method: 'POST', body: {},
  });
  await jsonRequest(`${baseUrl}/api/doctor/visits/RK-DEMO-001/patient-draft`, {
    method: 'PUT',
    body: { plan: '先检查，再由牙医确认治疗路径。', fees: '检查费用待门诊确认。' },
  });
  await jsonRequest(`${baseUrl}/api/doctor/visits/RK-DEMO-001/confirm-entities`, {
    method: 'POST', body: { labels: drafts.json.criticalEntities },
  });
  const published = await jsonRequest(`${baseUrl}/api/doctor/visits/RK-DEMO-001/publish`, {
    method: 'POST', body: {},
  });
  const publicView = await jsonRequest(`${baseUrl}/api/public/visits/public-1`);
  const adminPublish = await jsonRequest(`${baseUrl}/api/admin/visits/RK-DEMO-001/publish`, {
    method: 'POST', body: {},
  });

  assert.equal(published.response.status, 201);
  assert.equal(publicView.json.visit.summary.plan, '先检查，再由牙医确认治疗路径。');
  assert.equal(adminPublish.response.status, 404);
});

test('serves an SVG QR containing the public patient URL', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  store.createVisit({
    id: 'RK-DEMO-001', patientName: '演示患者', dentistName: 'Dr. Anan',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });

  const response = await fetch(`${baseUrl}/api/admin/visits/RK-DEMO-001/qr.svg`);
  const svg = await response.text();

  assert.equal(response.status, 200);
  assert.match(response.headers.get('content-type'), /image\/svg\+xml/);
  assert.match(svg, /^<svg/);
});

test('records patient teach-back only after publish', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  store.createVisit({
    id: 'RK-DEMO-001', patientName: '演示患者', dentistName: 'Dr. Anan',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });

  const pending = await jsonRequest(`${baseUrl}/api/public/visits/public-1/teach-back`, {
    method: 'POST', body: { answers: [{ questionIndex: 0, answer: '联系门诊' }] },
  });

  assert.equal(pending.response.status, 409);
});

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
  assert.equal(
    body.previsit.qrPngUrl,
    '/api/device/visits/RK-DEMO-001/previsit-qr.png',
  );
  assert.equal('publicToken' in body.previsit, false);
  assert.equal('conversation' in body.previsit, false);
  assert.equal('doctorDraft' in body.previsit, false);
});

test('device QR PNG encodes the LAN patient URL', async (t) => {
  let encodedUrl;
  const qrCode = {
    async toBuffer(url) {
      encodedUrl = url;
      return Buffer.from('89504e470d0a1a0a', 'hex');
    },
    async toString() {
      throw new Error('unexpected SVG call');
    },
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
  assert.equal(
    encodedUrl,
    'http://192.168.100.40:8780/patient.html?token=public-1',
  );
});

test('unknown device visit returns 404 for state and QR', async (t) => {
  const { server, baseUrl } = await fixture();
  t.after(() => server.stop());

  const state = await fetch(`${baseUrl}/api/device/visits/missing/previsit`);
  const qr = await fetch(`${baseUrl}/api/device/visits/missing/previsit-qr.png`);

  assert.equal(state.status, 404);
  assert.equal(qr.status, 404);
});

test('device postvisit hides unpublished drafts and blocks its QR', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  store.createVisit({
    id: 'RK-DEMO-001', patientName: '演示患者', dentistName: 'Dr. Anan',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });
  store.submitIntake('public-1', intake);
  store.generateDrafts('RK-DEMO-001');

  const state = await jsonRequest(`${baseUrl}/api/device/visits/RK-DEMO-001/postvisit`);
  const qr = await fetch(`${baseUrl}/api/device/visits/RK-DEMO-001/postvisit-qr.png`);

  assert.equal(state.response.status, 200);
  assert.equal(state.json.postvisit.status, 'pending_approval');
  assert.equal(state.json.postvisit.summary, null);
  assert.equal('publicToken' in state.json.postvisit, false);
  assert.equal(qr.status, 409);
});

test('device postvisit returns approved summary and patient QR only after publish', async (t) => {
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
  publishSummary(store);

  const state = await jsonRequest(`${baseUrl}/api/device/visits/RK-DEMO-001/postvisit`);
  const qr = await fetch(`${baseUrl}/api/device/visits/RK-DEMO-001/postvisit-qr.png`);

  assert.equal(state.json.postvisit.status, 'published');
  assert.equal(state.json.postvisit.summaryVersion, 1);
  assert.equal(state.json.postvisit.summary.plan, '先检查，再由牙医确认治疗路径。');
  assert.match(state.json.postvisit.qrPngUrl, /postvisit-qr\.png$/);
  assert.equal(qr.status, 200);
  assert.equal(encodedUrl, 'http://192.168.100.40:8780/patient.html?token=public-1');
});

test('admin revocation hides published patient access and device QR', async (t) => {
  const { store, server, baseUrl } = await fixture();
  t.after(() => server.stop());
  store.createVisit({
    id: 'RK-DEMO-001', patientName: '演示患者', dentistName: 'Dr. Anan',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });
  publishSummary(store);

  const revoked = await jsonRequest(
    `${baseUrl}/api/admin/visits/RK-DEMO-001/revoke-patient-access`,
    { method: 'POST', body: {} },
  );
  const state = await jsonRequest(`${baseUrl}/api/device/visits/RK-DEMO-001/postvisit`);
  const publicView = await fetch(`${baseUrl}/api/public/visits/public-1`);
  const qr = await fetch(`${baseUrl}/api/device/visits/RK-DEMO-001/postvisit-qr.png`);

  assert.equal(revoked.response.status, 200);
  assert.equal(state.json.postvisit.status, 'revoked');
  assert.equal(state.json.postvisit.summary, null);
  assert.equal(publicView.status, 403);
  assert.equal(qr.status, 403);
});

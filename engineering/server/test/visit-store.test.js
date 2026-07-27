import assert from 'node:assert/strict';
import test from 'node:test';

import { VisitStore } from '../src/visit-store.js';

function storeFixture() {
  let tokenIndex = 0;
  const store = new VisitStore({
    now: () => '2026-07-23T06:00:00.000Z',
    tokenFactory: () => `token-${++tokenIndex}`,
  });
  const visit = store.createVisit({
    id: 'RK-DEMO-001',
    patientName: '演示患者',
    dentistName: 'Dr. Anan',
    patientLanguage: 'zh',
    doctorLanguage: 'th',
  });
  return { store, visit };
}

const intake = {
  goal: '了解右下后牙咬合痛的原因和下一步检查',
  concerns: '疼痛约两周，平时不疼',
  previousDental: '三年前补牙',
  medicalHistory: '无高血压、糖尿病',
  allergies: '青霉素过敏',
  medications: '无当前用药',
  pregnancy: '不适用',
  anesthesiaIssues: '否',
  bleedingRisk: '否',
  wantsCosts: true,
  wantsRecovery: true,
  wantsAlternatives: true,
  aiConsent: true,
  audioConsent: true,
};

test('creates a visit with a public token and safe initial projection', () => {
  const { store, visit } = storeFixture();

  assert.equal(visit.publicToken, 'token-1');
  assert.equal(visit.status, 'created');
  assert.deepEqual(store.getPublicVisit('token-1'), {
    id: 'RK-DEMO-001',
    patientName: '演示患者',
    dentistName: 'Dr. Anan',
    patientLanguage: 'zh',
    doctorLanguage: 'th',
    status: 'created',
    intake: null,
    summary: null,
    summaryVersion: 0,
    teachBackResponses: [],
    stage: 'created',
    stageStatus: 'ready',
    nextAction: 'complete_previsit',
  });
});

test('stores structured dental intake without a photo field', () => {
  const { store } = storeFixture();

  const updated = store.submitIntake('token-1', { ...intake, photoConsent: true });

  assert.equal(updated.status, 'intake_submitted');
  assert.equal(updated.intake.allergies, '青霉素过敏');
  assert.equal('photoConsent' in updated.intake, false);
});

test('generates separate doctor and patient drafts from intake and final conversation', () => {
  const { store } = storeFixture();
  store.submitIntake('token-1', intake);
  store.appendConversation('RK-DEMO-001', {
    sequence: 1,
    speaker: 'patient',
    sourceLanguage: 'zh',
    targetLanguage: 'th',
    transcript: '右下这颗牙咬硬东西会疼。',
    translation: 'ฟันล่างขวาซี่นี้เจ็บเวลาเคี้ยวของแข็ง',
    entities: [{ type: 'site', label: '部位：右下' }],
  });

  const drafts = store.generateDrafts('RK-DEMO-001');

  assert.match(drafts.doctorDraft.chiefComplaint, /右下后牙/);
  assert.match(drafts.doctorDraft.conversationEvidence, /咬硬东西/);
  assert.match(drafts.patientDraft.discussion, /右下后牙/);
  assert.equal(drafts.patientDraft.plan, '待牙医确认');
  assert.equal(drafts.patientDraft.teachBackQuestions.length, 3);
});

test('only a dentist can publish a complete patient draft after entity confirmation', () => {
  const { store } = storeFixture();
  store.submitIntake('token-1', intake);
  store.generateDrafts('RK-DEMO-001');

  assert.throws(
    () => store.publishPatientSummary('RK-DEMO-001', { actorRole: 'admin' }),
    /dentist approval/,
  );
  assert.throws(
    () => store.publishPatientSummary('RK-DEMO-001', { actorRole: 'doctor' }),
    /confirm critical entities/,
  );
  store.confirmCriticalEntities('RK-DEMO-001', ['过敏：青霉素']);
  assert.throws(
    () => store.publishPatientSummary('RK-DEMO-001', { actorRole: 'doctor' }),
    /complete patient summary/,
  );
  store.updatePatientDraft('RK-DEMO-001', {
    plan: '牙医已解释需要先完成口内检查和牙片检查，再确认治疗路径。',
    fees: '检查费用由门诊现场确认。',
  });

  const published = store.publishPatientSummary('RK-DEMO-001', { actorRole: 'doctor' });

  assert.equal(published.version, 1);
  assert.equal(store.getById('RK-DEMO-001').status, 'published');
});

test('published versions are immutable and public projection hides internal drafts', () => {
  const { store } = storeFixture();
  store.submitIntake('token-1', intake);
  store.generateDrafts('RK-DEMO-001');
  store.confirmCriticalEntities('RK-DEMO-001', ['过敏：青霉素']);
  store.updatePatientDraft('RK-DEMO-001', {
    plan: '先检查，再由牙医确认治疗路径。',
    fees: '待门诊确认。',
  });
  store.publishPatientSummary('RK-DEMO-001', { actorRole: 'doctor' });

  store.updatePatientDraft('RK-DEMO-001', { plan: '修改后的未发布内容' });
  const publicVisit = store.getPublicVisit('token-1');

  assert.equal(publicVisit.summary.plan, '先检查，再由牙医确认治疗路径。');
  assert.equal('doctorDraft' in publicVisit, false);
  assert.equal('criticalEntities' in publicVisit, false);
  assert.equal('conversation' in publicVisit, false);
});

test('records teach-back only after a patient summary is published', () => {
  const { store } = storeFixture();
  assert.throws(
    () => store.submitTeachBack('token-1', [{ questionIndex: 0, answer: '联系门诊' }]),
    /not published/,
  );
  store.submitIntake('token-1', intake);
  store.generateDrafts('RK-DEMO-001');
  store.confirmCriticalEntities('RK-DEMO-001', ['过敏：青霉素']);
  store.updatePatientDraft('RK-DEMO-001', {
    plan: '先检查，再由牙医确认治疗路径。',
    fees: '待门诊确认。',
  });
  store.publishPatientSummary('RK-DEMO-001', { actorRole: 'doctor' });

  const responses = store.submitTeachBack('token-1', [
    { questionIndex: 0, answer: '联系门诊或紧急服务' },
    { questionIndex: 1, answer: '先检查，再确认治疗路径' },
    { questionIndex: 2, answer: '费用仍待确认' },
  ]);

  assert.equal(responses.length, 3);
  assert.equal(responses[0].submittedAt, '2026-07-23T06:00:00.000Z');
});

test('device previsit projection is pending and excludes the public token', () => {
  const { store } = storeFixture();

  const device = store.getDevicePrevisit('RK-DEMO-001');

  assert.deepEqual(device, {
    visitId: 'RK-DEMO-001',
    patientDisplayName: '演示患者',
    patientLanguage: 'zh',
    status: 'pending',
    readiness: 'pending',
    consent: {
      ai: 'declined', audio: 'declined', summary: 'declined',
      language: 'zh', textVersion: 'legacy',
      recordedAt: '2026-07-23T06:00:00.000Z',
    },
    summary: null,
    intakeDetails: null,
    updatedAt: '2026-07-23T06:00:00.000Z',
    stage: 'created', stageStatus: 'ready', nextAction: 'complete_previsit',
  });
  assert.equal('publicToken' in device, false);
});

test('device previsit projection exposes a safe summary and complete read-only intake details', () => {
  const { store } = storeFixture();
  store.submitIntake('token-1', intake);

  const device = store.getDevicePrevisit('RK-DEMO-001');

  assert.equal(device.status, 'submitted');
  assert.deepEqual(device.consent, {
    ai: 'accepted', audio: 'accepted', summary: 'accepted',
    language: 'zh', textVersion: 'legacy-v1',
    recordedAt: '2026-07-23T06:00:00.000Z',
  });
  assert.deepEqual(Object.keys(device.summary).sort(), [
    'allergies', 'anesthesiaIssues', 'bleedingRisk',
    'concerns', 'goal', 'medications',
  ]);
  assert.deepEqual(Object.keys(device.intakeDetails).sort(), [
    'aiConsent', 'allergies', 'anesthesiaIssues', 'audioConsent',
    'bleedingRisk', 'concerns', 'goal', 'medicalHistory', 'medications',
    'pregnancy', 'previousDental', 'wantsAlternatives', 'wantsCosts',
    'wantsRecovery',
  ]);
  assert.equal(device.intakeDetails.medicalHistory, intake.medicalHistory);
  assert.equal(device.intakeDetails.previousDental, intake.previousDental);
  assert.equal(device.intakeDetails.wantsCosts, true);
  for (const key of ['publicToken', 'conversation', 'doctorDraft', 'patientDraft']) {
    assert.equal(key in device, false);
  }
});

test('device postvisit projection hides drafts until a patient summary is published', () => {
  const { store } = storeFixture();
  assert.deepEqual(store.getDevicePostvisit('RK-DEMO-001'), {
    visitId: 'RK-DEMO-001', status: 'not_ready', summaryVersion: 0,
    approvedAt: null, summary: null,
    stage: 'created', stageStatus: 'ready', nextAction: 'complete_previsit',
  });

  store.submitIntake('token-1', intake);
  store.generateDrafts('RK-DEMO-001');
  const pending = store.getDevicePostvisit('RK-DEMO-001');

  assert.equal(pending.status, 'pending_approval');
  assert.equal(pending.summary, null);
  assert.equal('patientDraft' in pending, false);
  assert.equal('doctorDraft' in pending, false);
});

test('device postvisit exposes only immutable published content and hides it after revoke', () => {
  const { store } = storeFixture();
  store.submitIntake('token-1', intake);
  store.generateDrafts('RK-DEMO-001');
  store.confirmCriticalEntities('RK-DEMO-001', ['过敏：青霉素']);
  store.updatePatientDraft('RK-DEMO-001', {
    plan: '先检查，再由牙医确认治疗路径。',
    fees: '待门诊确认。',
  });
  store.publishPatientSummary('RK-DEMO-001', { actorRole: 'doctor' });

  const published = store.getDevicePostvisit('RK-DEMO-001');
  assert.equal(published.status, 'published');
  assert.equal(published.summaryVersion, 1);
  assert.equal(published.approvedAt, '2026-07-23T06:00:00.000Z');
  assert.equal(published.summary.plan, '先检查，再由牙医确认治疗路径。');
  for (const key of ['publicToken', 'conversation', 'doctorDraft', 'patientDraft', 'publishedVersions']) {
    assert.equal(key in published, false);
  }

  store.revokePatientAccess('RK-DEMO-001', { actorRole: 'admin' });
  const revoked = store.getDevicePostvisit('RK-DEMO-001');
  assert.equal(revoked.status, 'revoked');
  assert.equal(revoked.summary, null);
  assert.throws(() => store.getPublicVisit('token-1'), /patient access is revoked/);
});

import assert from 'node:assert/strict';
import test from 'node:test';

import { VisitStore } from '../src/visit-store.js';

function fixture() {
  let index = 0;
  const store = new VisitStore({
    now: () => '2026-07-27T08:00:00.000Z',
    tokenFactory: () => `token-${++index}`,
    codeFactory: () => '482931',
  });
  const visit = store.createVisit({
    id: 'VISIT-001',
    patientName: 'Test Patient',
    dentistName: 'Dr. Anan',
    patientLanguage: 'en',
    doctorLanguage: 'th',
  });
  return { store, visit };
}

const intake = {
  goal: 'Understand the cause of tooth pain',
  concerns: 'Pain when chewing for three days',
  previousDental: 'Filling two years ago',
  medicalHistory: 'None',
  allergies: 'Penicillin',
  medications: 'None',
  pregnancy: 'Not applicable',
  anesthesiaIssues: 'No',
  bleedingRisk: 'No',
  wantsCosts: true,
  wantsRecovery: true,
  wantsAlternatives: true,
  consent: {
    ai: 'accepted',
    audio: 'accepted',
    summary: 'accepted',
    language: 'en',
    textVersion: 'consent-v1',
  },
};

test('projects the five-stage visit flow and one next action', () => {
  const { store, visit } = fixture();
  assert.deepEqual(store.getWorkflow(visit.id), {
    stage: 'created', stageStatus: 'ready', nextAction: 'complete_previsit',
  });

  store.submitIntake(visit.publicToken, intake);
  assert.deepEqual(store.getWorkflow(visit.id), {
    stage: 'previsit', stageStatus: 'pending_identity', nextAction: 'confirm_identity',
  });

  const binding = store.pairDevice(visit.pairingCode, 'RK-ROOM-01');
  store.confirmIdentity(binding.deviceToken);
  store.beginConsultation(binding.deviceToken);
  assert.deepEqual(store.getWorkflow(visit.id), {
    stage: 'consultation', stageStatus: 'in_progress', nextAction: 'end_consultation',
  });

  store.endConsultation(binding.deviceToken);
  assert.deepEqual(store.getWorkflow(visit.id), {
    stage: 'doctor_confirmation', stageStatus: 'pending_review', nextAction: 'review_drafts',
  });
});

test('records versioned explicit consent and routes a refusal to manual flow', () => {
  const { store, visit } = fixture();
  store.submitIntake(visit.publicToken, {
    ...intake,
    consent: { ...intake.consent, audio: 'declined' },
  });

  const previsit = store.getDevicePrevisit(visit.id);
  assert.equal(previsit.readiness, 'manual_flow');
  assert.deepEqual(previsit.consent, {
    ai: 'accepted', audio: 'declined', summary: 'accepted',
    language: 'en', textVersion: 'consent-v1',
    recordedAt: '2026-07-27T08:00:00.000Z',
  });
  assert.throws(() => store.pairDevice(visit.pairingCode, 'RK-ROOM-01'), /manual flow/);
});

test('pairing is single-use and identity confirmation gates consultation', () => {
  const { store, visit } = fixture();
  store.submitIntake(visit.publicToken, intake);

  const binding = store.pairDevice(visit.pairingCode, 'RK-ROOM-01');
  assert.equal(binding.visitId, visit.id);
  assert.equal(store.pairDevice(visit.pairingCode, 'RK-ROOM-01').deviceToken, binding.deviceToken);
  assert.throws(() => store.pairDevice(visit.pairingCode, 'RK-ROOM-02'), /already used/);
  assert.throws(() => store.beginConsultation(binding.deviceToken), /identity confirmation/);
  store.confirmIdentity(binding.deviceToken);
  assert.doesNotThrow(() => store.beginConsultation(binding.deviceToken));
});

test('an already-bound device can recover its binding after the pairing code expires', () => {
  let current = '2026-07-27T08:00:00.000Z';
  const store = new VisitStore({
    now: () => current,
    tokenFactory: (() => { let index = 0; return () => `token-${++index}`; })(),
    codeFactory: (purpose) => purpose === 'pairing' ? '111111' : '999999',
    pairingTtlMs: 60_000,
  });
  const visit = store.createVisit({
    id: 'A', patientName: 'A', dentistName: 'D', patientLanguage: 'en', doctorLanguage: 'th',
  });
  store.submitIntake(visit.publicToken, intake);
  const binding = store.pairDevice(visit.pairingCode, 'RK-ROOM-01');

  current = '2026-07-27T08:02:00.000Z';
  assert.equal(store.pairDevice(visit.pairingCode, 'RK-ROOM-01').deviceToken, binding.deviceToken);
  assert.throws(() => store.pairDevice(visit.pairingCode, 'RK-ROOM-02'), /already used/);
});

test('pairing codes expire and cannot collide across active visits', () => {
  let current = '2026-07-27T08:00:00.000Z';
  const pairingCodes = ['111111', '111111', '222222'];
  let tokenIndex = 0;
  const store = new VisitStore({
    now: () => current,
    tokenFactory: () => `token-${++tokenIndex}`,
    codeFactory: (purpose) => purpose === 'pairing' ? pairingCodes.shift() : '999999',
    pairingTtlMs: 60_000,
  });
  const first = store.createVisit({ id: 'A', patientName: 'A', dentistName: 'D', patientLanguage: 'en', doctorLanguage: 'th' });
  const second = store.createVisit({ id: 'B', patientName: 'B', dentistName: 'D', patientLanguage: 'en', doctorLanguage: 'th' });
  assert.equal(first.pairingCode, '111111');
  assert.equal(second.pairingCode, '222222');
  current = '2026-07-27T08:02:00.000Z';
  assert.throws(() => store.pairDevice(first.pairingCode, 'RK-1'), /expired/);
});

test('stores final utterances idempotently by session and sequence', () => {
  const { store, visit } = fixture();
  const line = {
    sessionId: 'session-a', sequence: 1, speaker: 'patient',
    sourceLanguage: 'en', targetLanguage: 'th',
    transcript: 'My tooth hurts.', translation: 'ฉันปวดฟัน', entities: [],
  };

  store.appendConversation(visit.id, line);
  store.appendConversation(visit.id, line);
  store.appendConversation(visit.id, { ...line, sessionId: 'session-b' });

  assert.equal(store.getById(visit.id).conversation.length, 2);
});

test('requires ended consultation, doctor record, entities and preview before publish', () => {
  const { store, visit } = fixture();
  store.submitIntake(visit.publicToken, intake);
  const binding = store.pairDevice(visit.pairingCode, 'RK-ROOM-01');
  store.confirmIdentity(binding.deviceToken);
  store.beginConsultation(binding.deviceToken);
  store.endConsultation(binding.deviceToken);
  store.confirmCriticalEntities(visit.id, ['过敏：Penicillin']);
  store.updateDoctorDraft(visit.id, { examinationObservation: 'Exam completed.' });
  store.confirmDoctorDraft(visit.id, visit.doctorToken);
  const draft = store.updatePatientDraft(visit.id, {
    sourceContent: {
      discussion: 'Discussed tooth pain.', plan: 'Complete an X-ray.', fees: 'To confirm.',
      instructions: 'Follow clinic instructions.', warningSigns: 'Contact the clinic if swelling occurs.',
      followUp: 'Return after the X-ray.', teachBackQuestions: ['What is next?', 'When should you call?'],
    },
    patientContent: {
      discussion: 'Discussed tooth pain.', plan: 'Complete an X-ray.', fees: 'To confirm.',
      instructions: 'Follow clinic instructions.', warningSigns: 'Contact the clinic if swelling occurs.',
      followUp: 'Return after the X-ray.', teachBackQuestions: ['What is next?', 'When should you call?'],
    },
  });

  assert.throws(
    () => store.publishPatientSummary(visit.id, { doctorToken: visit.doctorToken }),
    /preview confirmation/,
  );
  const published = store.publishPatientSummary(visit.id, {
    doctorToken: visit.doctorToken, previewRevision: draft.revision,
  });
  assert.equal(published.patientLanguage, 'en');
  assert.equal(store.getPublicVisit(visit.publicToken).summary.plan, 'Complete an X-ray.');
  assert.deepEqual(store.getWorkflow(visit.id), {
    stage: 'patient_view', stageStatus: 'pending_confirmation', nextAction: 'complete_teach_back',
  });
});

test('preview confirmation is rejected after the patient draft changes', () => {
  const { store, visit } = fixture();
  store.submitIntake(visit.publicToken, intake);
  const binding = store.pairDevice(visit.pairingCode, 'RK-ROOM-01');
  store.confirmIdentity(binding.deviceToken); store.beginConsultation(binding.deviceToken);
  store.endConsultation(binding.deviceToken);
  store.confirmCriticalEntities(visit.id, ['过敏：Penicillin']);
  store.confirmDoctorDraft(visit.id, visit.doctorToken);
  const complete = {
    discussion: 'D', plan: 'P', fees: 'F', instructions: 'I', warningSigns: 'W',
    followUp: 'R', teachBackQuestions: ['Q1', 'Q2'],
  };
  const reviewed = store.updatePatientDraft(visit.id, { sourceContent: complete, patientContent: complete });
  store.updatePatientDraft(visit.id, { patientContent: { ...complete, plan: 'Changed after preview' } });
  assert.throws(() => store.publishPatientSummary(visit.id, {
    doctorToken: visit.doctorToken, previewRevision: reviewed.revision,
  }), /preview confirmation/);
});

test('declining summary delivery keeps approved content out of the patient projection', () => {
  const { store, visit } = fixture();
  store.submitIntake(visit.publicToken, {
    ...intake, consent: { ...intake.consent, summary: 'declined' },
  });
  store.generateDrafts(visit.id);
  store.confirmCriticalEntities(visit.id, ['过敏：Penicillin']);
  store.updatePatientDraft(visit.id, {
    plan: 'Complete an examination.', fees: 'Confirm with the clinic.',
  });
  store.publishPatientSummary(visit.id, { actorRole: 'doctor' });

  const publicVisit = store.getPublicVisit(visit.publicToken);
  assert.equal(publicVisit.summary, null);
  assert.equal(publicVisit.summaryVersion, 0);
  assert.deepEqual(store.getWorkflow(visit.id), {
    stage: 'doctor_confirmation', stageStatus: 'completed_not_sent', nextAction: 'none',
  });
});

test('withdrawing AI and audio consent blocks further automated processing', () => {
  const { store, visit } = fixture();
  store.submitIntake(visit.publicToken, intake);
  const binding = store.pairDevice(visit.pairingCode, 'RK-ROOM-01');
  store.confirmIdentity(binding.deviceToken);
  store.beginConsultation(binding.deviceToken);

  store.withdrawConsent(visit.publicToken, ['ai', 'audio']);

  assert.deepEqual(store.getWorkflow(visit.id), {
    stage: 'previsit', stageStatus: 'manual_flow', nextAction: 'use_manual_service',
  });
  assert.throws(() => store.appendConversation(visit.id, {
    sessionId: 'session-a', sequence: 1, speaker: 'patient',
    sourceLanguage: 'en', targetLanguage: 'th', transcript: 'Pain', translation: 'ปวด',
  }), /consent is not active/);
});

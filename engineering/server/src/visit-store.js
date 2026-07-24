import { randomBytes, randomUUID } from 'node:crypto';

const LANGUAGES = new Set(['zh', 'en', 'th']);
const INTAKE_FIELDS = [
  'goal',
  'concerns',
  'previousDental',
  'medicalHistory',
  'allergies',
  'medications',
  'pregnancy',
  'anesthesiaIssues',
  'bleedingRisk',
  'wantsCosts',
  'wantsRecovery',
  'wantsAlternatives',
  'aiConsent',
  'audioConsent',
];
const PATIENT_DRAFT_FIELDS = new Set([
  'discussion',
  'plan',
  'fees',
  'instructions',
  'warningSigns',
  'followUp',
  'teachBackQuestions',
]);

function clone(value) {
  return value == null ? value : structuredClone(value);
}

function requireText(value, field) {
  if (!value || !String(value).trim()) throw new Error(`${field} is required`);
  return String(value).trim();
}

function isPositiveClinicalValue(value) {
  const normalized = String(value ?? '').trim().toLowerCase();
  return normalized !== ''
    && !normalized.startsWith('无')
    && !normalized.startsWith('没有')
    && normalized !== 'none'
    && normalized !== 'no';
}

function allergyLabel(value) {
  return `过敏：${String(value).trim().replace(/过敏$/, '')}`;
}

export class VisitStore {
  #visits = new Map();
  #tokens = new Map();
  #now;
  #tokenFactory;

  constructor({
    now = () => new Date().toISOString(),
    tokenFactory = () => randomBytes(18).toString('base64url'),
  } = {}) {
    this.#now = now;
    this.#tokenFactory = tokenFactory;
  }

  createVisit({
    id = randomUUID(),
    patientName,
    dentistName,
    patientLanguage,
    doctorLanguage,
  }) {
    if (this.#visits.has(id)) throw new Error(`visit already exists: ${id}`);
    requireText(patientName, 'patientName');
    requireText(dentistName, 'dentistName');
    if (!LANGUAGES.has(patientLanguage) || !LANGUAGES.has(doctorLanguage)) {
      throw new Error('unsupported visit language');
    }
    if (patientLanguage === doctorLanguage) throw new Error('visit languages must differ');
    const publicToken = this.#tokenFactory();
    if (this.#tokens.has(publicToken)) throw new Error('duplicate public token');
    const visit = {
      id,
      publicToken,
      patientName: String(patientName).trim(),
      dentistName: String(dentistName).trim(),
      patientLanguage,
      doctorLanguage,
      status: 'created',
      createdAt: this.#now(),
      intake: null,
      conversation: [],
      doctorDraft: null,
      patientDraft: null,
      criticalEntities: [],
      criticalEntitiesConfirmed: false,
      publishedVersions: [],
      patientAccessRevokedAt: null,
      teachBackResponses: [],
    };
    this.#visits.set(id, visit);
    this.#tokens.set(publicToken, id);
    return clone(visit);
  }

  getById(id) {
    return clone(this.#requireVisit(id));
  }

  listVisits() {
    return [...this.#visits.values()].map((visit) => ({
      id: visit.id,
      publicToken: visit.publicToken,
      patientName: visit.patientName,
      dentistName: visit.dentistName,
      patientLanguage: visit.patientLanguage,
      doctorLanguage: visit.doctorLanguage,
      status: visit.status,
      createdAt: visit.createdAt,
      summaryVersion: visit.publishedVersions.length,
    }));
  }

  submitIntake(token, input) {
    const visit = this.#requirePublicVisit(token);
    const intake = {};
    for (const field of INTAKE_FIELDS) {
      if (field in input) intake[field] = clone(input[field]);
      else if (field.startsWith('wants') || field.endsWith('Consent')) intake[field] = false;
      else intake[field] = '';
    }
    intake.goal = requireText(intake.goal, 'goal');
    intake.concerns = requireText(intake.concerns, 'concerns');
    visit.intake = intake;
    visit.status = 'intake_submitted';
    visit.intakeSubmittedAt = this.#now();
    return clone(visit);
  }

  appendConversation(id, result) {
    const visit = this.#requireVisit(id);
    const line = {
      sequence: Number(result.sequence),
      speaker: result.speaker,
      sourceLanguage: result.sourceLanguage,
      targetLanguage: result.targetLanguage,
      transcript: requireText(result.transcript, 'transcript'),
      translation: requireText(result.translation, 'translation'),
      entities: clone(result.entities ?? []),
      createdAt: this.#now(),
    };
    if (!['doctor', 'patient'].includes(line.speaker)) throw new Error('invalid conversation speaker');
    visit.conversation.push(line);
    if (visit.status !== 'published') visit.status = 'in_consultation';
    return clone(line);
  }

  generateDrafts(id) {
    const visit = this.#requireVisit(id);
    const intake = visit.intake ?? {};
    const evidence = visit.conversation
      .map((line) => `${line.speaker === 'doctor' ? '牙医' : '患者'}：${line.transcript}`)
      .join('\n');
    const discussionParts = [intake.goal, intake.concerns].filter(Boolean);
    visit.doctorDraft = {
      chiefComplaint: discussionParts.join('；') || '待牙医补充',
      relevantHistory: intake.medicalHistory || '待牙医补充',
      allergies: intake.allergies || '患者未填写',
      medications: intake.medications || '患者未填写',
      previousDental: intake.previousDental || '患者未填写',
      conversationEvidence: evidence || '尚无最终对话记录',
      examinationObservation: '待牙医补充',
      explainedOptions: '待牙医补充',
      pendingItems: '治疗路径、费用和复诊安排待牙医确认',
    };
    visit.patientDraft = {
      discussion: discussionParts.join('；') || '待牙医确认本次讨论内容',
      plan: '待牙医确认',
      fees: '待牙医确认',
      instructions: '请遵循牙医最终确认的检查和治疗前后注意事项。',
      warningSigns: '如出现疼痛明显加重、面部肿胀、发热或吞咽困难，请及时联系门诊或紧急医疗服务。',
      followUp: '复诊时间和准备事项待牙医确认。',
      teachBackQuestions: [
        '如果疼痛明显加重或面部肿胀，您应该怎么做？',
        '牙医确认治疗路径前，还需要完成什么？',
        '本次费用是否已经全部确认？',
      ],
    };
    const entityLabels = new Set();
    if (isPositiveClinicalValue(intake.allergies)) entityLabels.add(allergyLabel(intake.allergies));
    if (isPositiveClinicalValue(intake.medications)) entityLabels.add(`用药：${intake.medications}`);
    for (const line of visit.conversation) {
      for (const entity of line.entities ?? []) {
        if (entity.label) entityLabels.add(entity.label);
      }
    }
    visit.criticalEntities = [...entityLabels];
    visit.criticalEntitiesConfirmed = false;
    visit.status = 'review';
    return {
      doctorDraft: clone(visit.doctorDraft),
      patientDraft: clone(visit.patientDraft),
      criticalEntities: clone(visit.criticalEntities),
    };
  }

  updateDoctorDraft(id, patch) {
    const visit = this.#requireVisit(id);
    if (!visit.doctorDraft) throw new Error('generate drafts first');
    for (const [key, value] of Object.entries(patch)) {
      if (!(key in visit.doctorDraft)) throw new Error(`unsupported doctor draft field: ${key}`);
      visit.doctorDraft[key] = clone(value);
    }
    return clone(visit.doctorDraft);
  }

  updatePatientDraft(id, patch) {
    const visit = this.#requireVisit(id);
    if (!visit.patientDraft) throw new Error('generate drafts first');
    for (const [key, value] of Object.entries(patch)) {
      if (!PATIENT_DRAFT_FIELDS.has(key)) throw new Error(`unsupported patient draft field: ${key}`);
      visit.patientDraft[key] = clone(value);
    }
    return clone(visit.patientDraft);
  }

  confirmCriticalEntities(id, confirmedLabels) {
    const visit = this.#requireVisit(id);
    const expected = new Set(visit.criticalEntities);
    const confirmed = new Set(confirmedLabels ?? []);
    for (const label of expected) {
      if (!confirmed.has(label)) throw new Error(`critical entity is not confirmed: ${label}`);
    }
    visit.criticalEntitiesConfirmed = true;
    visit.criticalEntitiesConfirmedAt = this.#now();
    return clone(visit.criticalEntities);
  }

  publishPatientSummary(id, { actorRole }) {
    const visit = this.#requireVisit(id);
    if (actorRole !== 'doctor') throw new Error('dentist approval is required');
    if (!visit.criticalEntitiesConfirmed) throw new Error('confirm critical entities before publish');
    const draft = visit.patientDraft;
    if (!draft
      || !draft.discussion?.trim()
      || !draft.plan?.trim()
      || draft.plan === '待牙医确认'
      || !draft.instructions?.trim()
      || !draft.warningSigns?.trim()
      || !Array.isArray(draft.teachBackQuestions)
      || draft.teachBackQuestions.length < 2) {
      throw new Error('complete patient summary before publish');
    }
    const version = {
      version: visit.publishedVersions.length + 1,
      approvedByRole: actorRole,
      approvedAt: this.#now(),
      content: clone(draft),
    };
    visit.publishedVersions.push(version);
    visit.status = 'published';
    return clone(version);
  }

  submitTeachBack(token, answers) {
    const visit = this.#requirePublicVisit(token);
    if (visit.publishedVersions.length === 0) throw new Error('patient summary is not published');
    if (!Array.isArray(answers) || answers.length === 0) throw new Error('teach-back answers are required');
    const submittedAt = this.#now();
    const normalized = answers.map((answer) => ({
      questionIndex: Number(answer.questionIndex),
      answer: requireText(answer.answer, 'answer'),
      submittedAt,
    }));
    visit.teachBackResponses.push(...normalized);
    return clone(visit.teachBackResponses);
  }

  getPublicVisit(token) {
    const visit = this.#requirePublicVisit(token);
    const published = visit.publishedVersions.at(-1);
    return {
      id: visit.id,
      patientName: visit.patientName,
      dentistName: visit.dentistName,
      patientLanguage: visit.patientLanguage,
      doctorLanguage: visit.doctorLanguage,
      status: visit.status,
      intake: clone(visit.intake),
      summary: published ? clone(published.content) : null,
      summaryVersion: published?.version ?? 0,
      teachBackResponses: clone(visit.teachBackResponses),
    };
  }

  revokePatientAccess(id, { actorRole }) {
    const visit = this.#requireVisit(id);
    if (!['admin', 'doctor'].includes(actorRole)) {
      throw new Error('clinic authorization is required');
    }
    if (visit.publishedVersions.length === 0) {
      throw new Error('patient summary is not published');
    }
    visit.patientAccessRevokedAt = this.#now();
    return { revokedAt: visit.patientAccessRevokedAt };
  }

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
      intakeDetails: intake ? Object.fromEntries(
        INTAKE_FIELDS.map((field) => [field, clone(intake[field])]),
      ) : null,
      updatedAt: visit.intakeSubmittedAt ?? visit.createdAt,
    };
  }

  getDevicePostvisit(id) {
    const visit = this.#requireVisit(id);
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
      summaryVersion: status === 'published' ? published.version : 0,
      approvedAt: status === 'published' ? published.approvedAt : null,
      summary: status === 'published' ? clone(published.content) : null,
    };
  }

  #requireVisit(id) {
    const visit = this.#visits.get(id);
    if (!visit) throw new Error(`visit not found: ${id}`);
    return visit;
  }

  #requirePublicVisit(token) {
    const id = this.#tokens.get(token);
    if (!id) throw new Error('public visit not found');
    const visit = this.#requireVisit(id);
    if (visit.patientAccessRevokedAt) throw new Error('patient access is revoked');
    return visit;
  }
}

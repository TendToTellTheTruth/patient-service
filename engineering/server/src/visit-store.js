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
  'sourceContent',
  'patientContent',
]);
const CONSENT_DECISIONS = new Set(['accepted', 'declined']);
const SUMMARY_FIELDS = [
  'discussion', 'plan', 'fees', 'instructions',
  'warningSigns', 'followUp', 'teachBackQuestions',
];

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
  #patientSessions = new Map();
  #now;
  #tokenFactory;
  #codeFactory;
  #pairingTtlMs;

  constructor({
    now = () => new Date().toISOString(),
    tokenFactory = () => randomBytes(18).toString('base64url'),
    codeFactory = () => String(Math.floor(100000 + Math.random() * 900000)),
    pairingTtlMs = 15 * 60 * 1000,
  } = {}) {
    this.#now = now;
    this.#tokenFactory = tokenFactory;
    this.#codeFactory = codeFactory;
    this.#pairingTtlMs = pairingTtlMs;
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
    const doctorToken = this.#tokenFactory();
    const pairingCode = this.#newPairingCode();
    const patientCode = this.#codeFactory('patient');
    const createdAt = this.#now();
    const visit = {
      id,
      publicToken,
      doctorToken,
      pairingCode,
      pairingExpiresAt: new Date(Date.parse(createdAt) + this.#pairingTtlMs).toISOString(),
      patientCode,
      patientName: String(patientName).trim(),
      dentistName: String(dentistName).trim(),
      patientLanguage,
      doctorLanguage,
      status: 'created',
      createdAt,
      intake: null,
      consent: null,
      deviceBinding: null,
      identityConfirmedAt: null,
      consultationStartedAt: null,
      consultationEndedAt: null,
      conversation: [],
      doctorDraft: null,
      patientDraft: null,
      patientDraftRevision: 0,
      criticalEntities: [],
      criticalEntitiesConfirmed: false,
      doctorDraftConfirmedAt: null,
      publishedVersions: [],
      patientAccessRevokedAt: null,
      teachBackResponses: [],
    };
    this.#visits.set(id, visit);
    this.#tokens.set(publicToken, id);
    return clone(visit);
  }

  getById(id) {
    const visit = this.#requireVisit(id);
    return { ...clone(visit), ...this.#workflow(visit) };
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
      pairingCode: visit.pairingCode,
      patientCode: visit.patientCode,
      doctorToken: visit.doctorToken,
      ...this.#workflow(visit),
    }));
  }

  getWorkflow(id) {
    return this.#workflow(this.#requireVisit(id));
  }

  submitIntake(token, input) {
    const visit = this.#requirePublicVisit(token);
    const consent = input.consent
      ? this.#normalizeConsent(input.consent, visit.patientLanguage)
      : this.#legacyConsent(input, visit.patientLanguage);
    const intake = {};
    for (const field of INTAKE_FIELDS) {
      if (field in input) intake[field] = clone(input[field]);
      else if (field.startsWith('wants') || field.endsWith('Consent')) intake[field] = false;
      else intake[field] = '';
    }
    intake.goal = requireText(intake.goal, 'goal');
    intake.concerns = requireText(intake.concerns, 'concerns');
    intake.aiConsent = consent.ai === 'accepted';
    intake.audioConsent = consent.audio === 'accepted';
    visit.intake = intake;
    visit.consent = consent;
    visit.status = 'intake_submitted';
    visit.intakeSubmittedAt = this.#now();
    return clone(visit);
  }

  appendConversation(id, result) {
    const visit = this.#requireVisit(id);
    if (visit.consent
      && (visit.consent.ai !== 'accepted' || visit.consent.audio !== 'accepted')) {
      throw new Error('consent is not active');
    }
    const sessionId = String(result.sessionId ?? '').trim();
    if (sessionId) {
      const existing = visit.conversation.find((item) => (
        item.sessionId === sessionId && item.sequence === Number(result.sequence)
      ));
      if (existing) return clone(existing);
    }
    const line = {
      sessionId: sessionId || null,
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
    visit.consultationStartedAt ??= this.#now();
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
    visit.patientDraftRevision += 1;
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
    visit.doctorDraftConfirmedAt = null;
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
    visit.doctorDraftConfirmedAt = null;
    return clone(visit.doctorDraft);
  }

  updatePatientDraft(id, patch) {
    const visit = this.#requireVisit(id);
    if (!visit.patientDraft) throw new Error('generate drafts first');
    for (const [key, value] of Object.entries(patch)) {
      if (!PATIENT_DRAFT_FIELDS.has(key)) throw new Error(`unsupported patient draft field: ${key}`);
      visit.patientDraft[key] = clone(value);
    }
    visit.patientDraftRevision += 1;
    return { ...clone(visit.patientDraft), revision: visit.patientDraftRevision };
  }

  confirmDoctorDraft(id, doctorToken) {
    const visit = this.#requireDoctor(id, doctorToken);
    if (!visit.doctorDraft) throw new Error('generate drafts first');
    if (!visit.consultationEndedAt) throw new Error('end consultation before doctor confirmation');
    visit.doctorDraftConfirmedAt = this.#now();
    return { confirmedAt: visit.doctorDraftConfirmedAt };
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

  publishPatientSummary(id, { actorRole, doctorToken, previewRevision }) {
    const visit = this.#requireVisit(id);
    const strictReview = Boolean(doctorToken);
    if (strictReview) this.#requireDoctor(id, doctorToken);
    else if (actorRole !== 'doctor') throw new Error('dentist approval is required');
    if (strictReview && !visit.consultationEndedAt) {
      throw new Error('end consultation before publish');
    }
    if (strictReview && !visit.doctorDraftConfirmedAt) {
      throw new Error('confirm doctor record before publish');
    }
    if (strictReview && Number(previewRevision) !== visit.patientDraftRevision) {
      throw new Error('preview confirmation is required for the current draft');
    }
    if (!visit.criticalEntitiesConfirmed) throw new Error('confirm critical entities before publish');
    const draft = visit.patientDraft;
    const sourceContent = draft?.sourceContent ?? draft;
    const patientContent = draft?.patientContent ?? draft;
    if (!this.#completeSummary(sourceContent) || !this.#completeSummary(patientContent)) {
      throw new Error('complete patient summary before publish');
    }
    const version = {
      version: visit.publishedVersions.length + 1,
      approvedByRole: 'doctor',
      approvedAt: this.#now(),
      doctorLanguage: visit.doctorLanguage,
      patientLanguage: visit.patientLanguage,
      sourceContent: clone(sourceContent),
      patientContent: clone(patientContent),
      content: clone(patientContent),
      previewRevision: strictReview ? visit.patientDraftRevision : null,
    };
    visit.publishedVersions.push(version);
    visit.status = 'published';
    return clone(version);
  }

  submitTeachBack(token, answers) {
    const visit = this.#requirePublicVisit(token);
    const published = visit.publishedVersions.at(-1);
    if (!published) throw new Error('patient summary is not published');
    const questions = published.content.teachBackQuestions;
    if (!Array.isArray(answers) || answers.length !== questions.length) {
      throw new Error('all teach-back answers are required');
    }
    const indices = new Set(answers.map((answer) => Number(answer.questionIndex)));
    if (indices.size !== questions.length
      || [...indices].some((index) => index < 0 || index >= questions.length)) {
      throw new Error('teach-back question indices are invalid');
    }
    const submittedAt = this.#now();
    const normalized = answers.map((answer) => ({
      questionIndex: Number(answer.questionIndex),
      answer: requireText(answer.answer, 'answer'),
      submittedAt,
      summaryVersion: published.version,
    }));
    visit.teachBackResponses.push(...normalized);
    return clone(visit.teachBackResponses);
  }

  getPublicVisit(token) {
    const visit = this.#requirePublicVisit(token);
    const published = visit.consent?.summary === 'declined'
      ? null : visit.publishedVersions.at(-1);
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
      ...this.#workflow(visit),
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
      readiness: !intake
        ? 'pending'
        : visit.consent?.ai === 'accepted' && visit.consent?.audio === 'accepted'
          ? visit.identityConfirmedAt ? 'ready' : 'pending_identity'
          : 'manual_flow',
      consent: clone(visit.consent ?? {
        ai: 'declined', audio: 'declined', summary: 'declined',
        language: visit.patientLanguage, textVersion: 'legacy', recordedAt: visit.createdAt,
      }),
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
      ...this.#workflow(visit),
    };
  }

  getDevicePostvisit(id) {
    const visit = this.#requireVisit(id);
    const published = visit.consent?.summary === 'declined'
      ? null : visit.publishedVersions.at(-1);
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
      ...this.#workflow(visit),
    };
  }

  pairDevice(pairingCode, deviceId) {
    const code = requireText(pairingCode, 'pairingCode');
    const normalizedDeviceId = requireText(deviceId, 'deviceId');
    const visit = [...this.#visits.values()].find((item) => item.pairingCode === code);
    if (!visit) throw new Error('pairing code not found');
    if (visit.deviceBinding) {
      if (visit.deviceBinding.deviceId !== normalizedDeviceId) {
        throw new Error('pairing code already used');
      }
      return this.#deviceBindingProjection(visit);
    }
    if (Date.parse(this.#now()) > Date.parse(visit.pairingExpiresAt)) {
      throw new Error('pairing code is expired');
    }
    if (visit.intake
      && (visit.consent?.ai !== 'accepted' || visit.consent?.audio !== 'accepted')) {
      throw new Error('patient selected manual flow');
    }
    const deviceToken = this.#tokenFactory();
    visit.deviceBinding = {
      deviceId: normalizedDeviceId,
      deviceToken,
      pairedAt: this.#now(),
    };
    return this.#deviceBindingProjection(visit);
  }

  confirmIdentity(deviceToken) {
    const visit = this.#requireDevice(deviceToken);
    visit.identityConfirmedAt = this.#now();
    return { visitId: visit.id, confirmedAt: visit.identityConfirmedAt };
  }

  beginConsultation(deviceToken) {
    const visit = this.#requireDevice(deviceToken);
    if (!visit.identityConfirmedAt) throw new Error('identity confirmation is required');
    if (visit.consent?.ai !== 'accepted' || visit.consent?.audio !== 'accepted') {
      throw new Error('patient selected manual flow');
    }
    if (visit.consultationEndedAt) throw new Error('consultation already ended');
    visit.consultationStartedAt ??= this.#now();
    visit.status = 'in_consultation';
    return this.#workflow(visit);
  }

  endConsultation(deviceToken) {
    const visit = this.#requireDevice(deviceToken);
    if (!visit.consultationStartedAt) throw new Error('consultation is not started');
    visit.consultationEndedAt = this.#now();
    this.generateDrafts(visit.id);
    return this.#workflow(visit);
  }

  authorizeDoctor(id, doctorToken) {
    this.#requireDoctor(id, doctorToken);
    return true;
  }

  verifyPatient(publicToken, code) {
    const visit = this.#requirePublicVisit(publicToken);
    if (!code || String(code).trim() !== visit.patientCode) {
      throw new Error('patient authorization is required');
    }
    const patientSessionToken = this.#tokenFactory();
    this.#patientSessions.set(patientSessionToken, publicToken);
    return { patientSessionToken, visit: this.getPublicVisit(publicToken) };
  }

  authorizePatientSession(publicToken, sessionToken) {
    if (!sessionToken || this.#patientSessions.get(sessionToken) !== publicToken) {
      throw new Error('patient authorization is required');
    }
    return true;
  }

  withdrawConsent(publicToken, types) {
    const visit = this.#requirePublicVisit(publicToken);
    if (!visit.consent) throw new Error('consent is not recorded');
    const requested = new Set(types ?? []);
    for (const type of requested) {
      if (!['ai', 'audio', 'summary'].includes(type)) throw new Error(`unsupported consent type: ${type}`);
      visit.consent[type] = 'declined';
    }
    visit.consent.withdrawnAt = this.#now();
    visit.status = 'consent_withdrawn';
    return clone(visit.consent);
  }

  authorizeDeviceSession(id, deviceToken, patientLanguage, doctorLanguage) {
    const visit = this.#requireDevice(deviceToken);
    if (visit.id !== id) throw new Error('device authorization is required');
    if (!visit.identityConfirmedAt || !visit.consultationStartedAt) {
      throw new Error('identity confirmation is required');
    }
    if (visit.consultationEndedAt) throw new Error('consultation already ended');
    if (visit.consent?.ai !== 'accepted' || visit.consent?.audio !== 'accepted') {
      throw new Error('consent is not active');
    }
    if ((patientLanguage && patientLanguage !== visit.patientLanguage)
      || (doctorLanguage && doctorLanguage !== visit.doctorLanguage)) {
      throw new Error('session languages do not match visit binding');
    }
    return true;
  }

  authorizeDeviceAccess(id, deviceToken) {
    const visit = this.#requireDevice(deviceToken);
    if (visit.id !== id) throw new Error('device authorization is required');
    return true;
  }

  #requireVisit(id) {
    const visit = this.#visits.get(id);
    if (!visit) throw new Error(`visit not found: ${id}`);
    return visit;
  }

  #newPairingCode() {
    for (let attempt = 0; attempt < 20; attempt += 1) {
      const code = requireText(this.#codeFactory('pairing'), 'pairingCode');
      const collision = [...this.#visits.values()].some((visit) => visit.pairingCode === code);
      if (!collision) return code;
    }
    throw new Error('unable to allocate unique pairing code');
  }

  #deviceBindingProjection(visit) {
    return {
      visitId: visit.id,
      deviceToken: visit.deviceBinding.deviceToken,
      patientDisplayName: visit.patientName,
      dentistName: visit.dentistName,
      patientLanguage: visit.patientLanguage,
      doctorLanguage: visit.doctorLanguage,
    };
  }

  #requirePublicVisit(token) {
    const id = this.#tokens.get(token);
    if (!id) throw new Error('public visit not found');
    const visit = this.#requireVisit(id);
    if (visit.patientAccessRevokedAt) throw new Error('patient access is revoked');
    return visit;
  }

  #requireDoctor(id, token) {
    const visit = this.#requireVisit(id);
    if (!token || token !== visit.doctorToken) throw new Error('doctor authorization is required');
    return visit;
  }

  #requireDevice(token) {
    const visit = [...this.#visits.values()].find(
      (item) => item.deviceBinding?.deviceToken === token,
    );
    if (!visit) throw new Error('device authorization is required');
    return visit;
  }

  #normalizeConsent(input, expectedLanguage) {
    for (const key of ['ai', 'audio', 'summary']) {
      if (!CONSENT_DECISIONS.has(input[key])) throw new Error(`explicit ${key} consent is required`);
    }
    if (input.language !== expectedLanguage) throw new Error('consent language must match patient language');
    return {
      ai: input.ai,
      audio: input.audio,
      summary: input.summary,
      language: input.language,
      textVersion: requireText(input.textVersion, 'consent.textVersion'),
      recordedAt: this.#now(),
    };
  }

  #legacyConsent(input, language) {
    return {
      ai: input.aiConsent ? 'accepted' : 'declined',
      audio: input.audioConsent ? 'accepted' : 'declined',
      summary: 'accepted',
      language,
      textVersion: 'legacy-v1',
      recordedAt: this.#now(),
    };
  }

  #completeSummary(content) {
    if (!content) return false;
    return SUMMARY_FIELDS.every((field) => {
      if (field === 'teachBackQuestions') {
        return Array.isArray(content[field]) && content[field].length >= 2
          && content[field].every((item) => String(item).trim());
      }
      const value = String(content[field] ?? '').trim();
      return value && (field !== 'plan' || value !== '待牙医确认');
    });
  }

  #workflow(visit) {
    if (visit.intake
      && (visit.consent?.ai !== 'accepted' || visit.consent?.audio !== 'accepted')) {
      return { stage: 'previsit', stageStatus: 'manual_flow', nextAction: 'use_manual_service' };
    }
    if (visit.publishedVersions.length > 0) {
      if (visit.consent?.summary === 'declined') {
        return {
          stage: 'doctor_confirmation', stageStatus: 'completed_not_sent', nextAction: 'none',
        };
      }
      const published = visit.publishedVersions.at(-1);
      const completedIndices = new Set(visit.teachBackResponses
        .filter((response) => response.summaryVersion === published.version)
        .map((response) => response.questionIndex));
      const complete = completedIndices.size === published.content.teachBackQuestions.length;
      return {
        stage: 'patient_view',
        stageStatus: complete ? 'completed' : 'pending_confirmation',
        nextAction: complete ? 'none' : 'complete_teach_back',
      };
    }
    if (visit.consultationEndedAt || visit.patientDraft) {
      return {
        stage: 'doctor_confirmation',
        stageStatus: visit.doctorDraftConfirmedAt ? 'pending_publish' : 'pending_review',
        nextAction: visit.doctorDraftConfirmedAt ? 'publish_summary' : 'review_drafts',
      };
    }
    if (visit.consultationStartedAt || visit.conversation.length > 0) {
      return { stage: 'consultation', stageStatus: 'in_progress', nextAction: 'end_consultation' };
    }
    if (visit.intake) {
      const manual = visit.consent?.ai !== 'accepted' || visit.consent?.audio !== 'accepted';
      return manual
        ? { stage: 'previsit', stageStatus: 'manual_flow', nextAction: 'use_manual_service' }
        : { stage: 'previsit', stageStatus: 'pending_identity', nextAction: 'confirm_identity' };
    }
    return { stage: 'created', stageStatus: 'ready', nextAction: 'complete_previsit' };
  }
}

import assert from 'node:assert/strict';
import test from 'node:test';

import { DentalAgentSession } from '../src/session.js';
import { EnergyVad } from '../src/vad.js';
import { FRAME_TYPE } from '../src/protocol.js';

function frame(amplitude, samples = 320) {
  const pcm = Buffer.alloc(samples * 2);
  for (let i = 0; i < samples; i += 1) pcm.writeInt16LE(amplitude, i * 2);
  return pcm;
}

function fixture({ onFinalResult, onSessionEnded, onSessionStarted, authorizeProcessing } = {}) {
  const sent = [];
  const provider = {
    async finalize(input) {
      return {
        ...input,
        transcript: '右下这颗牙咬硬的东西会疼。',
        translation: 'ฟันล่างขวาซี่นี้เจ็บเวลาเคี้ยวของแข็ง',
        entities: [{ type: 'site', label: '部位：右下' }],
        simulated: true,
      };
    },
  };
  const tts = async () => ({
    sampleRate: 16000,
    channels: 1,
    pcm: Buffer.from([1, 0, 2, 0]),
  });
  const session = new DentalAgentSession({
    provider,
    tts,
    vad: new EnergyVad({ startFrames: 1, endFrames: 1, threshold: 700 }),
    sendJson(value) {
      sent.push({ kind: 'json', value });
    },
    sendBinary(type, payload) {
      sent.push({ kind: 'binary', type, payload });
    },
    onFinalResult,
    onSessionEnded,
    onSessionStarted,
    authorizeProcessing,
  });
  return { session, sent };
}

test('final result is associated with visitId before entering the visit record', async () => {
  const recorded = [];
  const { session } = fixture({
    onFinalResult(result) {
      recorded.push(result);
    },
  });
  await startPatientSession(session);

  await session.handlePcm(frame(1200));
  await session.handlePcm(frame(0));

  assert.equal(recorded.length, 1);
  assert.equal(recorded[0].visitId, 'demo-001');
  assert.equal(recorded[0].sessionId, 'session-demo-001');
  assert.equal(recorded[0].speaker, 'patient');
  assert.equal(recorded[0].transcript, '右下这颗牙咬硬的东西会疼。');
});

test('session start is rejected before the device authorization gate passes', async () => {
  const { session, sent } = fixture({
    async onSessionStarted() { throw new Error('device authorization is required'); },
  });
  await assert.rejects(session.handleJson({
    event: 'session.start', visitId: 'demo-001', deviceToken: 'wrong',
    patientLanguage: 'zh', doctorLanguage: 'th',
  }), /device authorization/);
  assert.equal(sent.length, 0);
});

test('active PCM is rejected immediately after processing authorization is withdrawn', async () => {
  let active = true;
  const { session, sent } = fixture({
    async onSessionStarted() {},
    async authorizeProcessing() {
      if (!active) throw new Error('consent is not active');
    },
  });
  await startPatientSession(session);
  sent.length = 0;
  active = false;
  await assert.rejects(session.handlePcm(frame(1200)), /consent is not active/);
  assert.equal(sent.length, 0);
});

test('speaker language direction must match the languages fixed at session start', async () => {
  const { session } = fixture();
  await session.handleJson({
    event: 'session.start', visitId: 'demo-001', sessionId: 'session-demo-001',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });
  await assert.rejects(session.handleJson({
    event: 'speaker.select', speaker: 'patient',
    sourceLanguage: 'en', targetLanguage: 'th',
  }), /session language direction/);
});

async function startPatientSession(session) {
  await session.handleJson({
    event: 'session.start',
    visitId: 'demo-001',
    sessionId: 'session-demo-001',
    patientLanguage: 'zh',
    doctorLanguage: 'th',
  });
  await session.handleJson({
    event: 'speaker.select',
    speaker: 'patient',
    sourceLanguage: 'zh',
    targetLanguage: 'th',
  });
}

test('session.start returns session.ready without medical content', async () => {
  const { session, sent } = fixture();

  await session.handleJson({
    event: 'session.start',
    visitId: 'demo-001',
    sessionId: 'session-demo-001',
    patientLanguage: 'zh',
    doctorLanguage: 'th',
  });

  assert.deepEqual(sent[0], {
    kind: 'json',
    value: {
      event: 'session.ready',
      visitId: 'demo-001',
      sessionId: 'session-demo-001',
      simulatedProvider: true,
    },
  });
});

test('PCM completion emits transcript translation entities and TTS in order', async () => {
  const { session, sent } = fixture();
  await startPatientSession(session);
  sent.length = 0;

  await session.handlePcm(frame(1200));
  await session.handlePcm(frame(0));

  assert.deepEqual(
    sent.map((item) => item.kind === 'json' ? item.value.event : `binary:${item.type}`),
    [
      'audio.level',
      'speech.start',
      'transcript.partial',
      'audio.level',
      'utterance.end',
      'transcript.final',
      'translation.final',
      'entity.detected',
      'tts.start',
      `binary:${FRAME_TYPE.TTS_PCM}`,
      'tts.end',
    ],
  );
  assert.equal(sent[5].value.simulated, true);
  assert.equal(sent[6].value.text, 'ฟันล่างขวาซี่นี้เจ็บเวลาเคี้ยวของแข็ง');
  assert.deepEqual(sent[7].value.entities, [{ type: 'site', label: '部位：右下' }]);
  assert.deepEqual(sent[9].payload, Buffer.from([1, 0, 2, 0]));
});

test('utterance.cancel resets VAD and does not finalize the cancelled speech', async () => {
  const { session, sent } = fixture();
  await startPatientSession(session);
  sent.length = 0;

  await session.handlePcm(frame(1200));
  await session.handleJson({ event: 'utterance.cancel' });
  await session.handlePcm(frame(0));

  assert.equal(sent.some((item) => item.value?.event === 'transcript.final'), false);
  assert.equal(sent.some((item) => item.value?.event === 'utterance.cancelled'), true);
});

test('rejects PCM until a session and speaker are selected', async () => {
  const { session } = fixture();

  await assert.rejects(session.handlePcm(frame(1200)), /session is not ready/);
});

test('session.end prevents later PCM processing', async () => {
  const { session, sent } = fixture();
  await startPatientSession(session);

  await session.handleJson({ event: 'session.end' });

  assert.equal(sent.at(-1).value.event, 'session.ended');
  await assert.rejects(session.handlePcm(frame(1200)), /session is not ready/);
});

test('session.end invokes the visit callback before emitting session.ended', async () => {
  const ended = [];
  const { session, sent } = fixture({
    async onSessionEnded({ visitId, sessionId }) {
      ended.push(`${visitId}:${sessionId}`);
      assert.equal(sent.some((item) => item.value?.event === 'session.ended'), false);
    },
  });
  await startPatientSession(session);

  await session.handleJson({ event: 'session.end' });

  assert.deepEqual(ended, ['demo-001:session-demo-001']);
  assert.equal(sent.at(-1).value.event, 'session.ended');
});

import { randomUUID } from 'node:crypto';

import { EnergyVad } from './vad.js';

const LANGUAGES = new Set(['zh', 'en', 'th']);

function requireLanguage(language, field) {
  if (!LANGUAGES.has(language)) throw new Error(`unsupported ${field}: ${language}`);
}

export class DentalAgentSession {
  #provider;
  #tts;
  #vad;
  #sendJson;
  #sendBinary;
  #onFinalResult;
  #onSessionEnded;
  #onSessionStarted;
  #authorizeProcessing;
  #visitId;
  #sessionId;
  #deviceToken;
  #patientLanguage;
  #doctorLanguage;
  #speakerConfig;
  #ready = false;

  constructor({
    provider,
    tts,
    vad = new EnergyVad(),
    sendJson,
    sendBinary,
    onFinalResult = async () => {},
    onSessionEnded = async () => {},
    onSessionStarted = async () => {},
    authorizeProcessing = async () => {},
  }) {
    this.#provider = provider;
    this.#tts = tts;
    this.#vad = vad;
    this.#sendJson = sendJson;
    this.#sendBinary = sendBinary;
    this.#onFinalResult = onFinalResult;
    this.#onSessionEnded = onSessionEnded;
    this.#onSessionStarted = onSessionStarted;
    this.#authorizeProcessing = authorizeProcessing;
  }

  async handleJson(message) {
    switch (message.event) {
      case 'session.start':
        await this.#start(message);
        return;
      case 'speaker.select':
        this.#selectSpeaker(message);
        return;
      case 'utterance.cancel':
        this.#vad.reset();
        this.#sendJson({ event: 'utterance.cancelled' });
        return;
      case 'session.pause':
        this.#speakerConfig = undefined;
        this.#vad.reset();
        this.#sendJson({ event: 'session.paused' });
        return;
      case 'session.end':
        this.#ready = false;
        this.#speakerConfig = undefined;
        this.#vad.reset();
        await this.#onSessionEnded({ visitId: this.#visitId, sessionId: this.#sessionId });
        this.#sendJson({
          event: 'session.ended', visitId: this.#visitId, sessionId: this.#sessionId,
        });
        return;
      default:
        throw new Error(`unsupported event: ${message.event}`);
    }
  }

  async handlePcm(pcm) {
    if (!this.#ready || !this.#speakerConfig) {
      throw new Error('session is not ready for PCM');
    }
    await this.#authorizeProcessing({
      visitId: this.#visitId,
      deviceToken: this.#deviceToken,
      patientLanguage: this.#patientLanguage,
      doctorLanguage: this.#doctorLanguage,
    });
    const vadEvent = this.#vad.push(pcm);
    this.#sendJson({ event: 'audio.level', rms: vadEvent.rms });

    if (vadEvent.type === 'speech.start') {
      this.#sendJson({ event: 'speech.start', sequence: vadEvent.sequence });
      this.#sendJson({
        event: 'transcript.partial',
        sequence: vadEvent.sequence,
        text: '正在接收语音…',
        simulated: true,
      });
      return;
    }
    if (vadEvent.type !== 'utterance.end') return;

    this.#sendJson({ event: 'utterance.end', sequence: vadEvent.sequence });
    const result = await this.#provider.finalize({
      ...this.#speakerConfig,
      sequence: vadEvent.sequence,
    });
    this.#sendJson({
      event: 'transcript.final',
      sequence: result.sequence,
      speaker: result.speaker,
      language: result.sourceLanguage,
      text: result.transcript,
      simulated: result.simulated,
    });
    this.#sendJson({
      event: 'translation.final',
      sequence: result.sequence,
      language: result.targetLanguage,
      text: result.translation,
      simulated: result.simulated,
    });
    this.#sendJson({
      event: 'entity.detected',
      sequence: result.sequence,
      entities: result.entities,
    });
    await this.#onFinalResult({
      visitId: this.#visitId, sessionId: this.#sessionId, ...result,
    });

    const audio = await this.#tts({
      text: result.translation,
      language: result.targetLanguage,
    });
    this.#sendJson({
      event: 'tts.start',
      sequence: result.sequence,
      sampleRate: audio.sampleRate,
      channels: audio.channels,
      byteLength: audio.pcm.length,
    });
    this.#sendBinary(3, audio.pcm);
    this.#sendJson({ event: 'tts.end', sequence: result.sequence });
  }

  async #start(message) {
    if (!message.visitId || !String(message.visitId).trim()) {
      throw new Error('visitId is required');
    }
    requireLanguage(message.patientLanguage, 'patientLanguage');
    requireLanguage(message.doctorLanguage, 'doctorLanguage');
    if (message.patientLanguage === message.doctorLanguage) {
      throw new Error('patient and doctor languages must differ');
    }
    await this.#onSessionStarted({
      visitId: String(message.visitId),
      deviceToken: String(message.deviceToken ?? ''),
      patientLanguage: message.patientLanguage,
      doctorLanguage: message.doctorLanguage,
    });
    this.#visitId = String(message.visitId);
    this.#deviceToken = String(message.deviceToken ?? '');
    this.#patientLanguage = message.patientLanguage;
    this.#doctorLanguage = message.doctorLanguage;
    this.#sessionId = String(message.sessionId ?? randomUUID());
    this.#speakerConfig = undefined;
    this.#vad.reset();
    this.#ready = true;
    this.#sendJson({
      event: 'session.ready',
      visitId: this.#visitId,
      sessionId: this.#sessionId,
      simulatedProvider: true,
    });
  }

  #selectSpeaker(message) {
    if (!this.#ready) throw new Error('session is not ready');
    if (message.speaker !== 'doctor' && message.speaker !== 'patient') {
      throw new Error(`unsupported speaker: ${message.speaker}`);
    }
    requireLanguage(message.sourceLanguage, 'sourceLanguage');
    requireLanguage(message.targetLanguage, 'targetLanguage');
    if (message.sourceLanguage === message.targetLanguage) {
      throw new Error('source and target languages must differ');
    }
    const expectedSource = message.speaker === 'patient'
      ? this.#patientLanguage : this.#doctorLanguage;
    const expectedTarget = message.speaker === 'patient'
      ? this.#doctorLanguage : this.#patientLanguage;
    if (message.sourceLanguage !== expectedSource || message.targetLanguage !== expectedTarget) {
      throw new Error('speaker language direction does not match session language direction');
    }
    this.#vad.reset();
    this.#speakerConfig = {
      speaker: message.speaker,
      sourceLanguage: message.sourceLanguage,
      targetLanguage: message.targetLanguage,
    };
    this.#sendJson({ event: 'speaker.selected', ...this.#speakerConfig });
  }
}

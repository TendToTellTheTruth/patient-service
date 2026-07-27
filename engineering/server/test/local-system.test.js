import assert from 'node:assert/strict';
import net from 'node:net';
import test from 'node:test';

import { createLocalDentalAgentSystem } from '../src/local-system.js';
import {
  FRAME_TYPE,
  FrameDecoder,
  encodeBinaryFrame,
  encodeJsonFrame,
} from '../src/protocol.js';

test('local system generates an opaque admin token when none is configured', () => {
  const system = createLocalDentalAgentSystem({ logger: () => {} });
  assert.notEqual(system.adminToken, 'local-admin');
  assert.match(system.adminToken, /^[A-Za-z0-9_-]{32,}$/);
});

function pcmFrame(amplitude, samples = 320) {
  const pcm = Buffer.alloc(samples * 2);
  for (let i = 0; i < samples; i += 1) pcm.writeInt16LE(amplitude, i * 2);
  return encodeBinaryFrame(FRAME_TYPE.AUDIO_PCM, pcm);
}

function runRkUtterance(port) {
  return new Promise((resolve, reject) => {
    const socket = net.createConnection({ host: '127.0.0.1', port });
    const decoder = new FrameDecoder();
    socket.once('error', reject);
    socket.on('data', (chunk) => {
      for (const frame of decoder.push(chunk)) {
        if (frame.json?.event === 'tts.end') {
          socket.end();
          resolve();
        }
      }
    });
    socket.once('connect', () => {
      const frames = [
        encodeJsonFrame({
          event: 'session.start', visitId: 'RK-DEMO-001',
          patientLanguage: 'zh', doctorLanguage: 'th',
        }),
        encodeJsonFrame({
          event: 'speaker.select', speaker: 'patient',
          sourceLanguage: 'zh', targetLanguage: 'th',
        }),
        ...Array.from({ length: 3 }, () => pcmFrame(1200)),
        ...Array.from({ length: 40 }, () => pcmFrame(0)),
      ];
      socket.write(Buffer.concat(frames));
    });
  });
}

test('RK final utterance is visible in the matching dentist visit over HTTP', async (t) => {
  const system = createLocalDentalAgentSystem({
    streamHost: '127.0.0.1', streamPort: 0,
    httpHost: '127.0.0.1', httpPort: 0,
    publicBaseUrl: 'http://192.168.100.40:8780',
    logger: () => {},
    adminToken: null,
    tts: async () => ({
      sampleRate: 16000, channels: 1, pcm: Buffer.from([1, 0, 2, 0]),
    }),
  });
  await system.start();
  t.after(() => system.stop());
  system.store.createVisit({
    id: 'RK-DEMO-001', patientName: '演示患者', dentistName: 'Dr. Anan',
    patientLanguage: 'zh', doctorLanguage: 'th',
  });

  await runRkUtterance(system.streamServer.address().port);
  const response = await fetch(
    `http://127.0.0.1:${system.httpServer.address().port}/api/doctor/visits/RK-DEMO-001`,
  );
  const body = await response.json();

  assert.equal(response.status, 200);
  assert.equal(body.visit.conversation.length, 1);
  assert.equal(body.visit.conversation[0].speaker, 'patient');
  assert.match(body.visit.conversation[0].transcript, /右下/);
});

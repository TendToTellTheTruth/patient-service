import assert from 'node:assert/strict';
import test from 'node:test';

import { EnergyVad, pcmRms } from '../src/vad.js';

function frame(amplitude, samples = 320) {
  const pcm = Buffer.alloc(samples * 2);
  for (let i = 0; i < samples; i += 1) pcm.writeInt16LE(amplitude, i * 2);
  return pcm;
}

test('calculates RMS from signed 16-bit little-endian PCM', () => {
  assert.equal(pcmRms(frame(1200)), 1200);
  assert.equal(pcmRms(frame(-900)), 900);
});

test('silence does not start speech', () => {
  const vad = new EnergyVad({ startFrames: 3, endFrames: 40, threshold: 700 });
  const events = Array.from({ length: 100 }, () => vad.push(frame(0)));

  assert.equal(events.some((event) => event.type === 'speech.start'), false);
  assert.equal(vad.isSpeaking, false);
});

test('three consecutive loud frames start speech', () => {
  const vad = new EnergyVad({ startFrames: 3, endFrames: 40, threshold: 700 });

  assert.equal(vad.push(frame(1200)).type, 'audio.level');
  assert.equal(vad.push(frame(1200)).type, 'audio.level');
  const event = vad.push(frame(1200));

  assert.deepEqual(event, { type: 'speech.start', sequence: 1, rms: 1200 });
  assert.equal(vad.isSpeaking, true);
});

test('ends one utterance after 800ms trailing silence', () => {
  const vad = new EnergyVad({ startFrames: 3, endFrames: 40, threshold: 700 });
  for (let i = 0; i < 3; i += 1) vad.push(frame(1200));
  let endEvent;
  for (let i = 0; i < 40; i += 1) {
    const event = vad.push(frame(0));
    if (event.type === 'utterance.end') endEvent = event;
  }

  assert.deepEqual(endEvent, { type: 'utterance.end', sequence: 1, rms: 0 });
  assert.equal(vad.isSpeaking, false);
  assert.equal(vad.push(frame(0)).type, 'audio.level');
});

test('sequence increments for the next utterance', () => {
  const vad = new EnergyVad({ startFrames: 1, endFrames: 1, threshold: 700 });

  assert.equal(vad.push(frame(1200)).sequence, 1);
  assert.equal(vad.push(frame(0)).sequence, 1);
  assert.equal(vad.push(frame(1200)).sequence, 2);
});

test('reset cancels active speech without incrementing sequence', () => {
  const vad = new EnergyVad({ startFrames: 1, endFrames: 1, threshold: 700 });
  assert.equal(vad.push(frame(1200)).sequence, 1);

  vad.reset();

  assert.equal(vad.isSpeaking, false);
  assert.equal(vad.push(frame(1200)).sequence, 1);
});

test('rejects odd-length PCM', () => {
  assert.throws(() => pcmRms(Buffer.from([1])), /whole 16-bit samples/);
});

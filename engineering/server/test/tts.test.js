import assert from 'node:assert/strict';
import test from 'node:test';

import {
  extractPcmFromWav,
  synthesizeTts,
  voiceForLanguage,
} from '../src/tts.js';

function pcmWav({ sampleRate = 16000, channels = 1, pcm = Buffer.from([1, 0, 2, 0]) } = {}) {
  const wav = Buffer.alloc(44 + pcm.length);
  wav.write('RIFF', 0, 'ascii');
  wav.writeUInt32LE(wav.length - 8, 4);
  wav.write('WAVE', 8, 'ascii');
  wav.write('fmt ', 12, 'ascii');
  wav.writeUInt32LE(16, 16);
  wav.writeUInt16LE(1, 20);
  wav.writeUInt16LE(channels, 22);
  wav.writeUInt32LE(sampleRate, 24);
  wav.writeUInt32LE(sampleRate * channels * 2, 28);
  wav.writeUInt16LE(channels * 2, 32);
  wav.writeUInt16LE(16, 34);
  wav.write('data', 36, 'ascii');
  wav.writeUInt32LE(pcm.length, 40);
  pcm.copy(wav, 44);
  return wav;
}

test('maps Chinese English and Thai to installed macOS voices', () => {
  assert.equal(voiceForLanguage('zh'), 'Tingting');
  assert.equal(voiceForLanguage('en'), 'Samantha');
  assert.equal(voiceForLanguage('th'), 'Kanya');
  assert.throws(() => voiceForLanguage('fr'), /unsupported TTS language/);
});

test('extracts PCM metadata and bytes from a WAV buffer', () => {
  const expected = Buffer.from([1, 0, 2, 0]);

  const result = extractPcmFromWav(pcmWav({ pcm: expected }));

  assert.equal(result.sampleRate, 16000);
  assert.equal(result.channels, 1);
  assert.equal(result.bitsPerSample, 16);
  assert.deepEqual(result.pcm, expected);
});

test('synthesizes using the target-language voice and injected runner', async () => {
  let request;
  const result = await synthesizeTts({
    text: '症状大约从两周前开始，对吗？',
    language: 'zh',
    runner: async (value) => {
      request = value;
      return pcmWav();
    },
  });

  assert.deepEqual(request, {
    voice: 'Tingting',
    text: '症状大约从两周前开始，对吗？',
    sampleRate: 16000,
  });
  assert.equal(result.sampleRate, 16000);
  assert.equal(result.channels, 1);
  assert.deepEqual(result.pcm, Buffer.from([1, 0, 2, 0]));
});

test('rejects non-PCM or non-16-bit WAV data', () => {
  const wav = pcmWav();
  wav.writeUInt16LE(3, 20);
  assert.throws(() => extractPcmFromWav(wav), /PCM WAV/);
});

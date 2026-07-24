import assert from 'node:assert/strict';
import test from 'node:test';

import { MockProvider } from '../src/mock-provider.js';

test('returns a simulated Chinese patient utterance with Thai translation and entities', async () => {
  const provider = new MockProvider();

  const result = await provider.finalize({
    speaker: 'patient',
    sourceLanguage: 'zh',
    targetLanguage: 'th',
    sequence: 1,
  });

  assert.equal(result.simulated, true);
  assert.match(result.transcript, /右下/);
  assert.match(result.translation, /ฟันล่างขวา/);
  assert.deepEqual(result.entities, [
    { type: 'site', label: '部位：右下' },
    { type: 'negation', label: '否定：平时不疼' },
  ]);
});

test('returns a Thai dentist utterance in the selected patient language', async () => {
  const provider = new MockProvider();

  const english = await provider.finalize({
    speaker: 'doctor',
    sourceLanguage: 'th',
    targetLanguage: 'en',
    sequence: 1,
  });
  const chinese = await provider.finalize({
    speaker: 'doctor',
    sourceLanguage: 'th',
    targetLanguage: 'zh',
    sequence: 2,
  });

  assert.match(english.transcript, /อาการ/);
  assert.match(english.translation, /two weeks/i);
  assert.match(chinese.translation, /两周/);
  assert.equal(english.simulated, true);
});

test('rejects an unsupported language direction', async () => {
  const provider = new MockProvider();

  await assert.rejects(
    provider.finalize({
      speaker: 'patient',
      sourceLanguage: 'fr',
      targetLanguage: 'th',
      sequence: 1,
    }),
    /unsupported language/,
  );
});

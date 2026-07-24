import assert from 'node:assert/strict';
import test from 'node:test';

import { eventLogLine } from '../src/logging.js';

test('suppresses high-frequency audio level events', () => {
  assert.equal(eventLogLine('out', { event: 'audio.level', rms: 4 }), null);
});

test('keeps state events with non-sensitive sequence metadata', () => {
  assert.equal(
    eventLogLine('out', { event: 'utterance.end', sequence: 3 }),
    'out event=utterance.end sequence=3',
  );
});

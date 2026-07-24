import assert from 'node:assert/strict';
import test from 'node:test';

import {
  FRAME_TYPE,
  FrameDecoder,
  encodeBinaryFrame,
  encodeJsonFrame,
} from '../src/protocol.js';

test('reassembles a fragmented JSON frame', () => {
  const frame = encodeJsonFrame({ event: 'session.start', visitId: 'demo-001' });
  const decoder = new FrameDecoder();

  assert.equal(decoder.push(frame.subarray(0, 3)).length, 0);
  const decoded = decoder.push(frame.subarray(3));

  assert.equal(decoded.length, 1);
  assert.equal(decoded[0].type, FRAME_TYPE.JSON);
  assert.deepEqual(decoded[0].json, {
    event: 'session.start',
    visitId: 'demo-001',
  });
});

test('decodes coalesced JSON and PCM frames in order', () => {
  const json = encodeJsonFrame({ event: 'utterance.cancel', sequence: 7 });
  const pcm = Buffer.from([1, 2, 3, 4]);
  const binary = encodeBinaryFrame(FRAME_TYPE.AUDIO_PCM, pcm);
  const decoder = new FrameDecoder();

  const decoded = decoder.push(Buffer.concat([json, binary]));

  assert.equal(decoded.length, 2);
  assert.deepEqual(decoded[0].json, { event: 'utterance.cancel', sequence: 7 });
  assert.equal(decoded[1].type, FRAME_TYPE.AUDIO_PCM);
  assert.deepEqual(decoded[1].payload, pcm);
});

test('retains an incomplete second frame for the next push', () => {
  const first = encodeJsonFrame({ event: 'one' });
  const second = encodeJsonFrame({ event: 'two' });
  const split = second.length - 2;
  const decoder = new FrameDecoder();

  const initial = decoder.push(Buffer.concat([first, second.subarray(0, split)]));
  const final = decoder.push(second.subarray(split));

  assert.equal(initial.length, 1);
  assert.equal(initial[0].json.event, 'one');
  assert.equal(final.length, 1);
  assert.equal(final[0].json.event, 'two');
});

test('rejects a frame larger than two MiB', () => {
  const header = Buffer.alloc(5);
  header.writeUInt32BE(2 * 1024 * 1024 + 1, 0);
  header.writeUInt8(FRAME_TYPE.AUDIO_PCM, 4);
  const decoder = new FrameDecoder();

  assert.throws(() => decoder.push(header), /exceeds limit/);
});

test('rejects an empty frame', () => {
  const header = Buffer.alloc(4);
  header.writeUInt32BE(0, 0);
  const decoder = new FrameDecoder();

  assert.throws(() => decoder.push(header), /invalid frame length/);
});

test('rejects binary encoding with an unknown frame type', () => {
  assert.throws(() => encodeBinaryFrame(99, Buffer.alloc(2)), /unsupported frame type/);
});

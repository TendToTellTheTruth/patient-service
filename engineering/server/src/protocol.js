const HEADER_BYTES = 4;
const MAX_FRAME_BYTES = 2 * 1024 * 1024;

export const FRAME_TYPE = Object.freeze({
  JSON: 1,
  AUDIO_PCM: 2,
  TTS_PCM: 3,
});

const SUPPORTED_TYPES = new Set(Object.values(FRAME_TYPE));

function encodeFrame(type, payload) {
  if (!SUPPORTED_TYPES.has(type)) {
    throw new Error(`unsupported frame type: ${type}`);
  }
  const body = Buffer.isBuffer(payload) ? payload : Buffer.from(payload);
  const payloadLength = body.length + 1;
  if (payloadLength > MAX_FRAME_BYTES) {
    throw new Error(`frame exceeds limit: ${payloadLength}`);
  }
  const frame = Buffer.allocUnsafe(HEADER_BYTES + payloadLength);
  frame.writeUInt32BE(payloadLength, 0);
  frame.writeUInt8(type, HEADER_BYTES);
  body.copy(frame, HEADER_BYTES + 1);
  return frame;
}

export function encodeJsonFrame(value) {
  return encodeFrame(FRAME_TYPE.JSON, Buffer.from(JSON.stringify(value), 'utf8'));
}

export function encodeBinaryFrame(type, payload) {
  if (type === FRAME_TYPE.JSON) {
    throw new Error('use encodeJsonFrame for JSON payloads');
  }
  return encodeFrame(type, payload);
}

export class FrameDecoder {
  #buffer = Buffer.alloc(0);

  push(chunk) {
    if (!chunk || chunk.length === 0) return [];
    this.#buffer = Buffer.concat([this.#buffer, Buffer.from(chunk)]);
    const decoded = [];

    while (this.#buffer.length >= HEADER_BYTES) {
      const payloadLength = this.#buffer.readUInt32BE(0);
      if (payloadLength < 1) {
        this.#buffer = Buffer.alloc(0);
        throw new Error(`invalid frame length: ${payloadLength}`);
      }
      if (payloadLength > MAX_FRAME_BYTES) {
        this.#buffer = Buffer.alloc(0);
        throw new Error(`frame exceeds limit: ${payloadLength}`);
      }
      const frameLength = HEADER_BYTES + payloadLength;
      if (this.#buffer.length < frameLength) break;

      const type = this.#buffer.readUInt8(HEADER_BYTES);
      if (!SUPPORTED_TYPES.has(type)) {
        this.#buffer = Buffer.alloc(0);
        throw new Error(`unsupported frame type: ${type}`);
      }
      const payload = Buffer.from(this.#buffer.subarray(HEADER_BYTES + 1, frameLength));
      this.#buffer = this.#buffer.subarray(frameLength);

      if (type === FRAME_TYPE.JSON) {
        decoded.push({ type, payload, json: JSON.parse(payload.toString('utf8')) });
      } else {
        decoded.push({ type, payload });
      }
    }
    return decoded;
  }
}

export const protocolLimits = Object.freeze({
  maxFrameBytes: MAX_FRAME_BYTES,
});

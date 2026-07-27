import net from 'node:net';

import {
  FRAME_TYPE,
  FrameDecoder,
  encodeBinaryFrame,
  encodeJsonFrame,
} from './protocol.js';
import { MockProvider } from './mock-provider.js';
import { DentalAgentSession } from './session.js';
import { synthesizeTts } from './tts.js';
import { eventLogLine } from './logging.js';

function safeLog(logger, direction, value) {
  const line = eventLogLine(direction, value);
  if (line) logger(line);
}

export function createDentalAgentServer({
  host = '127.0.0.1',
  port = 8765,
  logger = console.log,
  providerFactory = () => new MockProvider(),
  tts = synthesizeTts,
  onFinalResult = async () => {},
  onSessionEnded = async () => {},
  onSessionStarted = async () => {},
  authorizeProcessing = async () => {},
} = {}) {
  const server = net.createServer((socket) => {
    logger(`client connected address=${socket.remoteAddress ?? 'unknown'}`);
    const decoder = new FrameDecoder();
    const sendJson = (value) => {
      safeLog(logger, 'out', value);
      socket.write(encodeJsonFrame(value));
    };
    const session = new DentalAgentSession({
      provider: providerFactory(),
      tts,
      sendJson,
      sendBinary(type, payload) {
        logger(`out binary type=${type} bytes=${payload.length}`);
        socket.write(encodeBinaryFrame(type, payload));
      },
      onFinalResult,
      onSessionEnded,
      onSessionStarted,
      authorizeProcessing,
    });
    let queue = Promise.resolve();

    socket.on('data', (chunk) => {
      queue = queue.then(async () => {
        for (const frame of decoder.push(chunk)) {
          if (frame.type === FRAME_TYPE.JSON) {
            safeLog(logger, 'in', frame.json);
            await session.handleJson(frame.json);
          } else if (frame.type === FRAME_TYPE.AUDIO_PCM) {
            await session.handlePcm(frame.payload);
          } else {
            throw new Error(`unexpected inbound frame type: ${frame.type}`);
          }
        }
      }).catch((error) => {
        logger(`session error=${error.message}`);
        if (!socket.destroyed) sendJson({ event: 'error', message: error.message });
      });
    });
    socket.on('close', () => logger('client disconnected'));
    socket.on('error', (error) => logger(`socket error=${error.message}`));
  });
  server.start = () => new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(port, host, () => {
      server.off('error', reject);
      logger(`dental agent local server listening host=${host} port=${server.address().port}`);
      resolve(server.address());
    });
  });
  server.stop = () => new Promise((resolve, reject) => {
    server.close((error) => error ? reject(error) : resolve());
  });
  return server;
}

import { createVisitHttpServer } from './http-server.js';
import { createDentalAgentServer } from './stream-server.js';
import { VisitStore } from './visit-store.js';

export function createLocalDentalAgentSystem({
  store = new VisitStore(),
  streamHost = '127.0.0.1',
  streamPort = 8765,
  httpHost = '0.0.0.0',
  httpPort = 8780,
  publicBaseUrl,
  logger = console.log,
  providerFactory,
  tts,
} = {}) {
  const streamServer = createDentalAgentServer({
    host: streamHost,
    port: streamPort,
    logger,
    providerFactory,
    tts,
    onFinalResult: async (result) => {
      store.appendConversation(result.visitId, result);
      logger(`visit record appended visitId=${result.visitId} sequence=${result.sequence}`);
    },
    onSessionEnded: async ({ visitId }) => {
      store.generateDrafts(visitId);
      logger(`visit drafts generated visitId=${visitId}`);
    },
  });
  const httpServer = createVisitHttpServer({
    store,
    host: httpHost,
    port: httpPort,
    publicBaseUrl,
    logger,
  });

  return {
    store,
    streamServer,
    httpServer,
    async start() {
      await httpServer.start();
      try {
        await streamServer.start();
      } catch (error) {
        await httpServer.stop();
        throw error;
      }
      return this;
    },
    async stop() {
      const stops = [];
      if (streamServer.listening) stops.push(streamServer.stop());
      if (httpServer.listening) stops.push(httpServer.stop());
      await Promise.all(stops);
    },
  };
}

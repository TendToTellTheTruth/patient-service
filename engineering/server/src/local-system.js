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
  adminToken = process.env.LOCAL_ADMIN_TOKEN || randomBytes(24).toString('base64url'),
} = {}) {
  const streamServer = createDentalAgentServer({
    host: streamHost,
    port: streamPort,
    logger,
    providerFactory,
    tts,
    onSessionStarted: async ({
      visitId, deviceToken, patientLanguage, doctorLanguage,
    }) => {
      if (adminToken) store.authorizeDeviceSession(
        visitId, deviceToken, patientLanguage, doctorLanguage,
      );
    },
    authorizeProcessing: async ({
      visitId, deviceToken, patientLanguage, doctorLanguage,
    }) => {
      if (adminToken) store.authorizeDeviceSession(
        visitId, deviceToken, patientLanguage, doctorLanguage,
      );
    },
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
    adminToken,
  });

  return {
    store,
    streamServer,
    httpServer,
    adminToken,
    async start() {
      logger(`local admin token=${adminToken}`);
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
import { randomBytes } from 'node:crypto';

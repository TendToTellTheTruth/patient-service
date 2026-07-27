import http from 'node:http';
import { readFile } from 'node:fs/promises';
import { networkInterfaces } from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import QRCode from 'qrcode';

const DEFAULT_PUBLIC_DIR = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  '../public',
);
const MAX_JSON_BYTES = 1024 * 1024;

export function detectLanIpv4() {
  for (const addresses of Object.values(networkInterfaces())) {
    for (const address of addresses ?? []) {
      if (address.family === 'IPv4' && !address.internal) return address.address;
    }
  }
  return '127.0.0.1';
}

function json(response, status, value) {
  const body = Buffer.from(JSON.stringify(value), 'utf8');
  response.writeHead(status, {
    'content-type': 'application/json; charset=utf-8',
    'content-length': body.length,
    'cache-control': 'no-store',
  });
  response.end(body);
}

function binary(response, status, contentType, body) {
  response.writeHead(status, {
    'content-type': contentType,
    'content-length': body.length,
    'cache-control': 'no-store',
  });
  response.end(body);
}

async function readJson(request) {
  const chunks = [];
  let total = 0;
  for await (const chunk of request) {
    total += chunk.length;
    if (total > MAX_JSON_BYTES) throw new Error('request body exceeds limit');
    chunks.push(chunk);
  }
  if (total === 0) return {};
  const contentType = request.headers['content-type'] ?? '';
  if (!contentType.includes('application/json')) throw new Error('application/json is required');
  return JSON.parse(Buffer.concat(chunks).toString('utf8'));
}

function errorStatus(error) {
  const message = error.message ?? '';
  if (message.includes('not found')) return 404;
  if (message.includes('not published')
    || message.includes('before publish')
    || message.includes('generate drafts first')
    || message.includes('complete patient summary')) return 409;
  if (message.includes('dentist approval')) return 403;
  if (message.includes('authorization')) return 403;
  if (message.includes('patient access is revoked')) return 403;
  if (message.includes('identity confirmation')
    || message.includes('consultation is not started')
    || message.includes('consultation already ended')) return 409;
  return 400;
}

function bearerToken(request) {
  const value = request.headers.authorization ?? '';
  return value.startsWith('Bearer ') ? value.slice(7) : '';
}

function requireAdmin(request, adminToken) {
  if (adminToken && bearerToken(request) !== adminToken) {
    throw new Error('admin authorization is required');
  }
}

function routeMatch(pathname, pattern) {
  const match = pathname.match(pattern);
  return match ? match.slice(1).map(decodeURIComponent) : null;
}

function visitUrls(publicBaseUrl, visit) {
  return {
    patientUrl: `${publicBaseUrl}/patient.html?token=${encodeURIComponent(visit.publicToken)}`,
    doctorUrl: `${publicBaseUrl}/doctor.html?visitId=${encodeURIComponent(visit.id)}&doctorToken=${encodeURIComponent(visit.doctorToken)}`,
    qrUrl: `${publicBaseUrl}/api/admin/visits/${encodeURIComponent(visit.id)}/qr.svg`,
  };
}

async function staticResponse(publicDirectory, pathname, response) {
  const name = pathname === '/' ? 'admin.html' : pathname.slice(1);
  const allowed = new Set([
    'admin.html', 'admin.js', 'doctor.html', 'doctor.js',
    'patient.html', 'patient.js', 'ui.css',
  ]);
  if (!allowed.has(name)) return false;
  try {
    const body = await readFile(path.join(publicDirectory, name));
    const extension = path.extname(name);
    const contentType = extension === '.html'
      ? 'text/html; charset=utf-8'
      : extension === '.css'
        ? 'text/css; charset=utf-8'
        : 'text/javascript; charset=utf-8';
    response.writeHead(200, {
      'content-type': contentType,
      'content-length': body.length,
      'cache-control': 'no-store',
    });
    response.end(body);
  } catch (error) {
    if (error.code === 'ENOENT') return false;
    throw error;
  }
  return true;
}

export function createVisitHttpServer({
  store,
  host = '0.0.0.0',
  port = 8780,
  publicBaseUrl = process.env.PUBLIC_BASE_URL ?? `http://${detectLanIpv4()}:${port}`,
  publicDirectory = DEFAULT_PUBLIC_DIR,
  logger = console.log,
  qrCode = QRCode,
  adminToken = null,
} = {}) {
  if (!store) throw new Error('VisitStore is required');
  if (adminToken === '') throw new Error('adminToken must not be empty');
  const server = http.createServer(async (request, response) => {
    const method = request.method ?? 'GET';
    const url = new URL(request.url ?? '/', `http://${request.headers.host ?? 'localhost'}`);
    const pathname = url.pathname;
    logger(`http method=${method} path=${pathname}`);
    try {
      if (method === 'GET' && pathname === '/api/health') {
        json(response, 200, { ok: true, publicBaseUrl });
        return;
      }

      if (method === 'GET' && pathname === '/api/admin/session') {
        json(response, 200, { localValidation: true });
        return;
      }

      if (method === 'GET' && pathname === '/api/admin/visits') {
        requireAdmin(request, adminToken);
        json(response, 200, { visits: store.listVisits() });
        return;
      }

      if (method === 'POST' && pathname === '/api/admin/visits') {
        requireAdmin(request, adminToken);
        const visit = store.createVisit(await readJson(request));
        json(response, 201, { visit, ...visitUrls(publicBaseUrl, visit) });
        return;
      }

      if (method === 'POST' && pathname === '/api/device/pair') {
        const body = await readJson(request);
        json(response, 200, { binding: store.pairDevice(body.pairingCode, body.deviceId) });
        return;
      }

      if (method === 'POST' && pathname === '/api/device/identity/confirm') {
        json(response, 200, store.confirmIdentity(bearerToken(request)));
        return;
      }

      if (method === 'POST' && pathname === '/api/device/consultation/start') {
        json(response, 200, { workflow: store.beginConsultation(bearerToken(request)) });
        return;
      }

      if (method === 'POST' && pathname === '/api/device/consultation/end') {
        json(response, 200, { workflow: store.endConsultation(bearerToken(request)) });
        return;
      }

      let params = routeMatch(pathname, /^\/api\/device\/visits\/([^/]+)\/previsit$/);
      if (method === 'GET' && params) {
        if (adminToken) store.authorizeDeviceAccess(params[0], bearerToken(request));
        const previsit = store.getDevicePrevisit(params[0]);
        previsit.qrPngUrl = `/api/device/visits/${encodeURIComponent(params[0])}/previsit-qr.png`;
        json(response, 200, { previsit });
        return;
      }

      params = routeMatch(pathname, /^\/api\/device\/visits\/([^/]+)\/previsit-qr\.png$/);
      if (method === 'GET' && params) {
        if (adminToken) store.authorizeDeviceAccess(params[0], bearerToken(request));
        const visit = store.getById(params[0]);
        const { patientUrl } = visitUrls(publicBaseUrl, visit);
        const png = await qrCode.toBuffer(patientUrl, {
          type: 'png',
          errorCorrectionLevel: 'M',
          margin: 2,
          width: 480,
        });
        binary(response, 200, 'image/png', png);
        return;
      }

      params = routeMatch(pathname, /^\/api\/device\/visits\/([^/]+)\/postvisit$/);
      if (method === 'GET' && params) {
        if (adminToken) store.authorizeDeviceAccess(params[0], bearerToken(request));
        const postvisit = store.getDevicePostvisit(params[0]);
        if (postvisit.status === 'published') {
          postvisit.qrPngUrl = `/api/device/visits/${encodeURIComponent(params[0])}/postvisit-qr.png`;
        }
        json(response, 200, { postvisit });
        return;
      }

      params = routeMatch(pathname, /^\/api\/device\/visits\/([^/]+)\/postvisit-qr\.png$/);
      if (method === 'GET' && params) {
        if (adminToken) store.authorizeDeviceAccess(params[0], bearerToken(request));
        const postvisit = store.getDevicePostvisit(params[0]);
        if (postvisit.status === 'revoked') throw new Error('patient access is revoked');
        if (postvisit.status !== 'published') throw new Error('patient summary is not published');
        const visit = store.getById(params[0]);
        const { patientUrl } = visitUrls(publicBaseUrl, visit);
        const png = await qrCode.toBuffer(patientUrl, {
          type: 'png', errorCorrectionLevel: 'M', margin: 2, width: 480,
        });
        binary(response, 200, 'image/png', png);
        return;
      }

      params = routeMatch(pathname, /^\/api\/admin\/visits\/([^/]+)\/revoke-patient-access$/);
      if (method === 'POST' && params) {
        requireAdmin(request, adminToken);
        json(response, 200, store.revokePatientAccess(params[0], { actorRole: 'admin' }));
        return;
      }

      params = routeMatch(pathname, /^\/api\/admin\/visits\/([^/]+)\/qr\.svg$/);
      if (method === 'GET' && params) {
        requireAdmin(request, adminToken);
        const visit = store.getById(params[0]);
        const { patientUrl } = visitUrls(publicBaseUrl, visit);
        const svg = await qrCode.toString(patientUrl, {
          type: 'svg',
          errorCorrectionLevel: 'M',
          margin: 1,
          width: 320,
        });
        response.writeHead(200, {
          'content-type': 'image/svg+xml; charset=utf-8',
          'cache-control': 'no-store',
        });
        response.end(svg);
        return;
      }

      params = routeMatch(pathname, /^\/api\/doctor\/visits\/([^/]+)$/);
      if (method === 'GET' && params) {
        if (adminToken) store.authorizeDoctor(params[0], bearerToken(request));
        json(response, 200, { visit: store.getById(params[0]) });
        return;
      }

      params = routeMatch(pathname, /^\/api\/doctor\/visits\/([^/]+)\/drafts$/);
      if (method === 'POST' && params) {
        if (adminToken) store.authorizeDoctor(params[0], bearerToken(request));
        if (adminToken && !store.getById(params[0]).consultationEndedAt) {
          throw new Error('end consultation before generating drafts');
        }
        json(response, 200, store.generateDrafts(params[0]));
        return;
      }

      params = routeMatch(pathname, /^\/api\/doctor\/visits\/([^/]+)\/doctor-draft$/);
      if (method === 'PUT' && params) {
        if (adminToken) store.authorizeDoctor(params[0], bearerToken(request));
        json(response, 200, { doctorDraft: store.updateDoctorDraft(params[0], await readJson(request)) });
        return;
      }

      params = routeMatch(pathname, /^\/api\/doctor\/visits\/([^/]+)\/patient-draft$/);
      if (method === 'PUT' && params) {
        if (adminToken) store.authorizeDoctor(params[0], bearerToken(request));
        const patientDraft = store.updatePatientDraft(params[0], await readJson(request));
        json(response, 200, {
          patientDraft,
          patientDraftRevision: patientDraft.revision,
        });
        return;
      }

      params = routeMatch(pathname, /^\/api\/doctor\/visits\/([^/]+)\/confirm-entities$/);
      if (method === 'POST' && params) {
        if (adminToken) store.authorizeDoctor(params[0], bearerToken(request));
        const body = await readJson(request);
        json(response, 200, { criticalEntities: store.confirmCriticalEntities(params[0], body.labels) });
        return;
      }

      params = routeMatch(pathname, /^\/api\/doctor\/visits\/([^/]+)\/confirm-record$/);
      if (method === 'POST' && params) {
        json(response, 200, store.confirmDoctorDraft(params[0], bearerToken(request)));
        return;
      }

      params = routeMatch(pathname, /^\/api\/doctor\/visits\/([^/]+)\/publish$/);
      if (method === 'POST' && params) {
        const body = await readJson(request);
        const version = adminToken
          ? store.publishPatientSummary(params[0], {
            doctorToken: bearerToken(request),
            previewRevision: body.previewRevision,
          })
          : store.publishPatientSummary(params[0], { actorRole: 'doctor' });
        json(response, 201, { version });
        return;
      }

      params = routeMatch(pathname, /^\/api\/public\/visits\/([^/]+)\/verify$/);
      if (method === 'POST' && params) {
        const body = await readJson(request);
        json(response, 200, store.verifyPatient(params[0], body.code));
        return;
      }

      params = routeMatch(pathname, /^\/api\/public\/visits\/([^/]+)$/);
      if (method === 'GET' && params) {
        if (adminToken) store.authorizePatientSession(params[0], bearerToken(request));
        json(response, 200, { visit: store.getPublicVisit(params[0]) });
        return;
      }

      params = routeMatch(pathname, /^\/api\/public\/visits\/([^/]+)\/intake$/);
      if (method === 'PUT' && params) {
        if (adminToken) store.authorizePatientSession(params[0], bearerToken(request));
        store.submitIntake(params[0], await readJson(request));
        json(response, 200, { visit: store.getPublicVisit(params[0]) });
        return;
      }

      params = routeMatch(pathname, /^\/api\/public\/visits\/([^/]+)\/teach-back$/);
      if (method === 'POST' && params) {
        if (adminToken) store.authorizePatientSession(params[0], bearerToken(request));
        const body = await readJson(request);
        json(response, 200, { responses: store.submitTeachBack(params[0], body.answers) });
        return;
      }

      params = routeMatch(pathname, /^\/api\/public\/visits\/([^/]+)\/consent\/withdraw$/);
      if (method === 'POST' && params) {
        if (adminToken) store.authorizePatientSession(params[0], bearerToken(request));
        const body = await readJson(request);
        json(response, 200, { consent: store.withdrawConsent(params[0], body.types) });
        return;
      }

      if (method === 'GET' && await staticResponse(publicDirectory, pathname, response)) return;
      json(response, 404, { error: 'not found' });
    } catch (error) {
      logger(`http error path=${pathname} type=${error.constructor.name}`);
      if (!response.headersSent) json(response, errorStatus(error), { error: error.message });
      else response.destroy();
    }
  });

  server.start = () => new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(port, host, () => {
      server.off('error', reject);
      logger(`visit http server listening host=${host} port=${server.address().port} public=${publicBaseUrl}`);
      resolve(server.address());
    });
  });
  server.stop = () => new Promise((resolve, reject) => {
    server.close((error) => error ? reject(error) : resolve());
  });
  server.publicBaseUrl = publicBaseUrl;
  return server;
}

import { createServer } from 'node:http';
import { existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import { createEvidenceStore, validClosure } from './evidence.mjs';
import { googleRoutes, validRouteRequest } from './routes.mjs';
import { assignmentEvents, createPushDispatch, firebaseSender } from './push.mjs';

const technicianId = /^tech-([1-9]|1[0-2])$/;
const operationTypes = new Set(['START', 'COMPLETE', 'REASSIGN', 'ACCEPT']);
const statuses = new Set(['SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED']);

export function createDemoServer({ stateFile, sendPush, route } = {}) {
  let data = stateFile && existsSync(stateFile)
    ? JSON.parse(readFileSync(stateFile, 'utf8'))
    : { interventions: {}, receipts: {} };

  const listeners = new Set();
  const evidence = createEvidenceStore(stateFile && stateFile + '.evidence');

  const save = (next) => {
    if (stateFile) {
      writeFileSync(stateFile + '.tmp', JSON.stringify(next), { mode: 0o600 });
      renameSync(stateFile + '.tmp', stateFile);
    }
    data = next;
  };
  const dispatch = createPushDispatch(sendPush, () => data, save);
  const triggerPush = () => { dispatch().catch(() => console.error('FieldOps push dispatch could not persist its result')); };
  const server = createServer(async (request, response) => {
    const json = (code, body) => {
      response.writeHead(code, { 'content-type': 'application/json; charset=utf-8' });
      response.end(JSON.stringify(body));
    };
    if (request.method === 'PUT' && request.url.startsWith('/evidence/')) {
      try {
        const code = await evidence.upload(request.url.slice('/evidence/'.length), request);
        if (code === 204) {
          response.writeHead(204);
          return response.end();
        }
        return json(code, { error: 'evidence_rejected' });
      } catch {
        return json(500, { error: 'evidence_storage_failure' });
      }
    }
    if (request.method === 'POST' && request.url === '/route') {
      if (!route) return json(503, { error: 'routes_unconfigured' });
      try {
        const input = await readJson(request);
        if (!validRouteRequest(input)) return json(400, { error: 'invalid_route' });
        const result = await route(input);
        return result ? json(200, result) : json(503, { error: 'route_unavailable' });
      } catch (error) {
        return json(error instanceof SyntaxError ? 400 : 502, { error: 'route_failed' });
      }
    }
    if (request.method === 'POST' && request.url === '/devices') {
      try {
        const registration = await readJson(request);
        if (!registration || !/^[a-f0-9-]{36}$/.test(registration.id) ||
            (registration.token !== null && (
              typeof registration.token !== 'string' || registration.token.length < 16 ||
              registration.token.length > 4096 || !technicianId.test(registration.technicianId)
            ))) return json(400, { error: 'invalid_registration' });
        const devices = { ...data.devices };
        if (registration.token === null) delete devices[registration.id];
        else {
          for (const [id, device] of Object.entries(devices)) {
            if (device.token === registration.token) delete devices[id];
          }
          devices[registration.id] = { token: registration.token, technicianId: registration.technicianId };
        }
        save({ ...data, devices });
        triggerPush();
        response.writeHead(204);
        return response.end();
      } catch (error) {
        return json(error instanceof SyntaxError ? 400 : 500, { error: 'registration_failed' });
      }
    }
    if (request.method === 'GET' && request.url === '/events') {
      response.writeHead(200, { 'content-type': 'text/event-stream', 'cache-control': 'no-cache' });
      listeners.add(response);
      response.write('data: ready\n\n');
      const heartbeat = setInterval(() => response.write(': heartbeat\n\n'), 8_000).unref();
      response.once('close', () => {
        clearInterval(heartbeat);
        listeners.delete(response);
      });
      return;
    }
    if (request.method === 'GET' && request.url === '/interventions') {
      return json(200, Object.values(data.interventions));
    }
    if (request.method !== 'POST' || request.url !== '/operations') {
      return json(404, { error: 'not_found' });
    }

    try {
      const operation = await readJson(request);
      if (!operation) return json(413, { error: 'payload_too_large' });
      if (
        !/^job-([1-9]|[12][0-9]|3[0-6])$/.test(operation.id) ||
        !/^[0-9a-f-]{36}$/.test(operation.operationId) ||
        !statuses.has(operation.status) ||
        !statuses.has(operation.previousStatus) ||
        !Number.isSafeInteger(operation.baseRevision) ||
        operation.baseRevision < 0 ||
        !Number.isSafeInteger(operation.updatedAt)
      ) {
        return json(400, { error: 'invalid_operation' });
      }
      const receipt = data.receipts[operation.operationId];
      if (receipt) return json(200, receipt);
      const jobNumber = Number(operation.id.slice(4));
      // Jobs 1-24 belong to the first crew (four each), jobs 25-36 to the second crew (two each).
      const initialTechnician = 'tech-' + (jobNumber <= 24 ? Math.ceil(jobNumber / 4) : 7 + Math.floor((jobNumber - 25) / 2));
      const existing = data.interventions[operation.id];
      const current = existing ?? {
        id: operation.id,
        status: operation.previousStatus,
        revision: 0,
        updatedAt: 0,
        technicianId: initialTechnician,
      };
      const currentTechnician = current.technicianId ?? initialTechnician;
      const snapshot = current.technicianId ? current : { ...current, technicianId: currentTechnician };
      if (current.revision !== operation.baseRevision) return json(409, snapshot);
      if (operation.type !== undefined &&
          (!operationTypes.has(operation.type) || !technicianId.test(operation.previousTechnicianId))) {
        return json(400, { error: 'invalid_operation_actor' });
      }
      if (operation.previousTechnicianId && currentTechnician !== operation.previousTechnicianId) {
        return json(409, snapshot);
      }
      const reassign = operation.type === 'REASSIGN';
      const accept = operation.type === 'ACCEPT';
      if (
        (operation.type === 'START' && (current.status !== 'SCHEDULED' || operation.status !== 'IN_PROGRESS')) ||
        (operation.type === 'COMPLETE' && (current.status !== 'IN_PROGRESS' || operation.status !== 'COMPLETED')) ||
        ((reassign || accept) && (current.status !== 'SCHEDULED' || operation.status !== 'SCHEDULED'))
      ) return json(409, snapshot);
      if (reassign && (!technicianId.test(operation.technicianId) || currentTechnician === operation.technicianId)) {
        return json(400, { error: 'invalid_assignment' });
      }

      if (!validClosure(operation, evidence)) return json(422, { error: 'invalid_closure' });

      const accepted = {
        id: operation.id,
        status: operation.status,
        revision: current.revision + 1,
        updatedAt: Date.now(),
        technicianId: reassign ? operation.technicianId : currentTechnician,
        ...(accept ? { acceptedAt: current.acceptedAt ?? Date.now() } :
          !reassign && current.acceptedAt ? { acceptedAt: current.acceptedAt } : {}),
        ...(operation.evidence === undefined ? {} : { evidence: operation.evidence, checklist: operation.checklist }),
      };
      const next = {
        ...data,
        interventions: { ...data.interventions, [operation.id]: accepted },
        receipts: { ...data.receipts, [operation.operationId]: accepted },
      };
      if (reassign) {
        const events = Object.values(data.pushEvents ?? {}).filter((event) => event.expiresAt > Date.now());
        events.push(...assignmentEvents(operation, currentTechnician));
        next.pushEvents = Object.fromEntries(events.map((event) => [event.id, event]));
      }
      save(next);
      if (reassign) triggerPush();
      for (const listener of listeners) {
        if (listener.writableNeedDrain) listener.end();
        else listener.write('data: changed\n\n');
      }
      return json(200, accepted);
    } catch (error) {
      if (error instanceof SyntaxError) return json(400, { error: 'invalid_json' });
      return json(500, { error: 'storage_failure' });
    }
  });
  if (sendPush) {
    const retries = setInterval(triggerPush, 30_000).unref();
    server.once('close', () => clearInterval(retries));
    triggerPush();
  }
  return server;
}

async function readJson(request) {
  const chunks = [];
  let bytes = 0;
  for await (const chunk of request) {
    bytes += chunk.length;
    if (bytes > 8192) return null;
    chunks.push(chunk);
  }
  return JSON.parse(Buffer.concat(chunks).toString());
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  const port = Number(process.env.FIELDOPS_PORT ?? 8787);
  const stateFile = process.env.FIELDOPS_STATE_FILE ?? 'backend/.fieldops-state.json';
  const sendPush = await firebaseSender(process.env.FIELDOPS_FIREBASE_PROJECT);
  const route = googleRoutes(process.env.FIELDOPS_ROUTES_API_KEY);
  createDemoServer({ stateFile, sendPush, route }).listen(port, '127.0.0.1', () => {
    console.log('FieldOps demo server is listening on port ' + port);
  });
}
